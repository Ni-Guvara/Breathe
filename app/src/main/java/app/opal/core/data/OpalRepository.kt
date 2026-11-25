package app.opal.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.opal.core.model.BlockKind
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenAttempt
import app.opal.core.model.OpenOutcome
import app.opal.core.model.ScheduleWindow
import app.opal.core.model.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

private val Context.opalDataStore: DataStore<Preferences> by preferencesDataStore(name = "opal_state")

/** Whole persisted app state. History is capped — see MAX_ATTEMPTS. */
data class OpalState(
    val apps: List<ManagedApp> = emptyList(),
    val schedules: List<ScheduleWindow> = emptyList(),
    val attempts: List<OpenAttempt> = emptyList(),
    val settings: UserSettings = UserSettings(),

    val streakDays: Int = 0,
    /** "pkg@2026-11-21" -> number of allowances consumed that day. */
    val dailyUsage: Map<String, Int> = emptyMap(),
    val lastOpenAt: Map<String, Long> = emptyMap(),
    /** pkg -> epoch ms when the next “再干预” pause is due. Survives app switches. */
    val reInterventionAt: Map<String, Long> = emptyMap()
) {
    fun usedToday(pkg: String, date: LocalDate = LocalDate.now()): Int =
        dailyUsage["$pkg@$date"] ?: 0

    fun lastOpen(pkg: String): Long? = lastOpenAt[pkg]
}

/**
 * Single source of truth, persisted as one JSON blob in DataStore.
 *
 * Deliberately not Room yet: the MVP has <10 managed apps and capped history, and this keeps
 * the skeleton free of KSP. Swap in Room behind the same API once history queries grow (PRD §7).
 */
class OpalRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val key = stringPreferencesKey("state_json")

    private val _state = MutableStateFlow(OpalState())
    val state: StateFlow<OpalState> = _state.asStateFlow()

    private val stateLock = Any()
    private val pendingChanges = mutableListOf<(OpalState) -> OpalState>()
    private val writes = Channel<OpalState>(Channel.UNLIMITED)
    private val loaded = CompletableDeferred<Unit>()
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    init {
        scope.launch {
            // No disk IO on the Application/service main thread. Decisions wait for readiness.
            val restored = runCatching {
                appContext.opalDataStore.data.first()[key]?.let(::decode) ?: OpalState()
            }.getOrElse {
                android.util.Log.e("OpalRepository", "Could not restore protection configuration", it)
                _loadFailed.value = true
                loaded.completeExceptionally(it)
                return@launch
            }
            synchronized(stateLock) {
                _state.value = pendingChanges.fold(restored) { state, change -> change(state) }
                if (pendingChanges.isNotEmpty()) writes.trySend(_state.value)
                pendingChanges.clear()
                _ready.value = true
            }
            loaded.complete(Unit)
            // A single writer preserves mutation order; older snapshots cannot overwrite newer ones.
            for (next in writes) {
                runCatching { appContext.opalDataStore.edit { prefs -> prefs[key] = encode(next) } }
                    .onFailure { android.util.Log.e("OpalRepository", "Could not persist configuration", it) }
            }
        }
    }

    suspend fun awaitReady() { loaded.await() }

    private fun changeState(transform: (OpalState) -> OpalState) {
        synchronized(stateLock) {
            if (!_ready.value) {
                pendingChanges += transform
                return
            }
            val next = transform(_state.value)
            _state.value = next
            writes.trySend(next)
        }
    }

    fun appFor(pkg: String): ManagedApp? = _state.value.apps.firstOrNull { it.packageName == pkg }

    /** Snapshot for the pure policy engine. */
    fun snapshot(now: Long): app.opal.core.policy.PolicySnapshot {
        val s = _state.value
        return app.opal.core.policy.PolicySnapshot(
            apps = s.apps.associateBy { it.packageName },
            schedules = s.schedules,
            dailyUsed = s.apps.associate { it.packageName to s.usedToday(it.packageName) },
            lastValidOpenAt = s.lastOpenAt,
            now = now,
            settings = s.settings
        )
    }

    suspend fun upsertApps(apps: List<ManagedApp>) {
        update { current ->
            val byPkg = current.apps.associateBy { it.packageName }.toMutableMap()
            apps.forEach { byPkg[it.packageName] = it }
            current.copy(apps = byPkg.values.toList())
        }
    }

    suspend fun removeApp(pkg: String) {
        update { it.copy(apps = it.apps.filterNot { a -> a.packageName == pkg }) }
    }

    suspend fun updateApp(pkg: String, transform: (ManagedApp) -> ManagedApp) {
        update { current ->
            current.copy(apps = current.apps.map { if (it.packageName == pkg) transform(it) else it })
        }
    }

    suspend fun setSchedules(schedules: List<ScheduleWindow>) {
        update { it.copy(schedules = schedules) }
    }

    /** Called when the user actually spends one allowance ("继续打开"). */
    fun reInterventionDeadline(pkg: String): Long? = _state.value.reInterventionAt[pkg]

    /**
     * Forgets the “just entered” marker. Called when the user goes back to the launcher, so the
     * *next* open of that app is a fresh start and gets paused again.
     */
    fun clearLastOpen(pkg: String) {
        changeState { it.copy(lastOpenAt = it.lastOpenAt - pkg) }
    }

    /** Persisted so switching apps does not lose the selected usage window. */
    fun markReIntervention(pkg: String, at: Long) {
        changeState { it.copy(reInterventionAt = it.reInterventionAt + (pkg to at)) }
    }

    fun clearReIntervention(pkg: String) {
        changeState { it.copy(reInterventionAt = it.reInterventionAt - pkg) }
    }

    fun markOpenNow(pkg: String, at: Long = System.currentTimeMillis()) {
        changeState { it.copy(lastOpenAt = it.lastOpenAt + (pkg to at)) }
    }

    suspend fun consumeAllowance(pkg: String) {
        val key = "$pkg@${LocalDate.now()}"
        update { current ->
            current.copy(
                dailyUsage = current.dailyUsage.toMutableMap().apply {
                    this[key] = (this[key] ?: 0) + 1
                }
            )
        }
    }

    /**
     * Records “a pause screen was shown” synchronously, so the pause screen itself —
     * and the home list right after — read the same number.
     */
    fun recordPauseNow(pkg: String, kind: app.opal.core.model.BlockKind) {
        val attempt = OpenAttempt(
            packageName = pkg,
            startedAt = System.currentTimeMillis(),
            outcome = app.opal.core.model.OpenOutcome.DISMISSED,
            blockKind = kind
        )
        changeState { it.copy(attempts = (it.attempts + attempt).takeLast(MAX_ATTEMPTS)) }
    }

    suspend fun recordAttempt(attempt: OpenAttempt) {
        update { current ->
            val trimmed = (current.attempts + attempt).takeLast(MAX_ATTEMPTS)
            val lastOpen = if (attempt.outcome == OpenOutcome.VALID) {
                current.lastOpenAt + (attempt.packageName to attempt.startedAt)
            } else {
                current.lastOpenAt
            }
            current.copy(attempts = trimmed, lastOpenAt = lastOpen)
        }
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        update { it.copy(settings = transform(it.settings)) }
    }

    // ---- derived values for UI ----

    /** All time spent inside managed apps today (valid + short sessions). */
    fun todayScreenMs(): Long {
        val start = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        return _state.value.attempts
            .filter { it.startedAt >= start }
            .sumOf { it.durationMs }
    }

    fun todayValidMs(): Long {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return _state.value.attempts
            .filter { it.outcome == OpenOutcome.VALID && it.startedAt >= start }
            .sumOf { it.durationMs }
    }

    fun todayInterventions(): Int {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return _state.value.attempts.count { it.startedAt >= start && it.blockKind != null }
    }

    fun todayImpulses(): Int {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return _state.value.attempts.count { it.startedAt >= start && it.outcome == OpenOutcome.IMPULSE }
    }

    // ---- analytics ---------------------------------------------------------------

    /** Daily rows for the last [days] days, one per app that was opened at least once. */
    fun dailyStats(days: Int = 7, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<app.opal.core.model.DailyStat> {
        val today = java.time.LocalDate.now(zone)
        val from = today.minusDays((days - 1).toLong())
        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val attempts = _state.value.attempts.filter { it.startedAt >= fromMs }

        return attempts
            .groupBy { attempt ->
                val date = java.time.Instant.ofEpochMilli(attempt.startedAt).atZone(zone).toLocalDate()
                date to attempt.packageName
            }
            .map { (key, list) ->
                val (date, pkg) = key
                val hours = MutableList(24) { 0 }
                var firstMinute = -1
                list.forEach { attempt ->
                    val local = java.time.Instant.ofEpochMilli(attempt.startedAt).atZone(zone)
                    hours[local.hour] += 1
                    val minuteOfDay = local.hour * 60 + local.minute
                    if (firstMinute < 0 || minuteOfDay < firstMinute) firstMinute = minuteOfDay
                }
                app.opal.core.model.DailyStat(
                    date = date,
                    pkg = pkg,
                    opens = list.size,
                    minutes = list.sumOf { it.durationMs } / 60_000L,
                    impulseOpens = list.count { it.outcome == app.opal.core.model.OpenOutcome.IMPULSE },
                    dismissedAtPause = list.count { it.outcome == app.opal.core.model.OpenOutcome.DISMISSED },
                    reIntervened = list.count { it.blockKind == app.opal.core.model.BlockKind.RE_INTERVENTION_SHIELD },
                    firstOpenMinute = firstMinute,
                    hourHistogram = hours
                )
            }
            .sortedWith(compareBy({ it.date }, { it.pkg }))
    }

    fun statsForPackage(pkg: String, days: Int = 7): List<app.opal.core.model.DailyStat> =
        dailyStats(days).filter { it.pkg == pkg }

    // ---- analytics -----------------------------------------------------------------------

    /** Everything the stats screen and the AI layer need for one period (7 / 30 / 365 days). */
    fun analytics(
        days: Int,
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): app.opal.core.model.AnalyticsSnapshot {
        val stats = dailyStats(days, zone)
        val today = java.time.LocalDate.now(zone)
        val from = today.minusDays((days - 1).toLong())
        val byDate = stats.groupBy { it.date }

        val daily = (0 until days).map { offset ->
            val date = from.plusDays(offset.toLong())
            val rows = byDate[date].orEmpty()
            app.opal.core.model.DayPoint(
                date = date,
                screenMs = rows.sumOf { it.minutes } * 60_000L,
                opens = rows.sumOf { it.opens },
                pauses = rows.sumOf { it.dismissedAtPause }
            )
        }

        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val validAttempts = _state.value.attempts.filter {
            it.startedAt >= fromMs && it.outcome == app.opal.core.model.OpenOutcome.VALID
        }
        val dwellByPkg = validAttempts.groupBy { it.packageName }.mapValues { (_, list) ->
            if (list.isEmpty()) 0L else list.sumOf { it.durationMs } / list.size
        }

        val apps = stats.groupBy { it.pkg }.map { (pkg, rows) ->
            app.opal.core.model.AppSummary(
                pkg = pkg,
                opens = rows.sumOf { it.opens },
                screenMs = rows.sumOf { it.minutes } * 60_000L,
                pauses = rows.sumOf { it.dismissedAtPause },
                impulses = rows.sumOf { it.impulseOpens },
                avgDwellMs = dwellByPkg[pkg] ?: 0L
            )
        }.sortedByDescending { it.screenMs }

        // “saved” is an estimate: every pause the user declined * that app's average session,
        // floored at 30s so brand-new installs still show a meaningful number.
        val savedMs = apps.sumOf { it.pauses * maxOf(it.avgDwellMs, 30_000L) }
        val totals = app.opal.core.model.AnalyticsTotals(
            days = days,
            savedMs = savedMs,
            screenMs = apps.sumOf { it.screenMs },
            opens = apps.sumOf { it.opens },
            pauses = apps.sumOf { it.pauses },
            impulses = apps.sumOf { it.impulses }
        )
        return app.opal.core.model.AnalyticsSnapshot(
            totals = totals,
            daily = daily,
            hours = app.opal.core.model.BehaviorMetrics.sumHours(stats),
            apps = apps
        )
    }

    /**
     * Compact JSON for the future AI layer: aggregates only, no raw timestamps, no app content.
     * This is exactly the payload shape the DeepSeek call will use.
     */
    fun analyticsJson(days: Int): String {
        val snapshot = analytics(days)
        val totals = snapshot.totals
        return org.json.JSONObject().apply {
            put("periodDays", totals.days)
            put("totals", org.json.JSONObject().apply {
                put("savedMinutes", totals.savedMs / 60_000)
                put("screenMinutes", totals.screenMs / 60_000)
                put("opens", totals.opens)
                put("pauses", totals.pauses)
                put("impulseOpens", totals.impulses)
                put("impulseRate", snapshot.impulseRate.toDouble())
                put("avgDwellSeconds", snapshot.avgDwellMs / 1000)
                put("concentration", snapshot.concentration.toDouble())
                put("peakHours", org.json.JSONArray().apply {
                    snapshot.hours.indices.sortedByDescending { snapshot.hours[it] }
                        .take(3).forEach { put(it) }
                })
            })
            put("daily", org.json.JSONArray().apply {
                snapshot.daily.forEach { d ->
                    put(org.json.JSONObject().apply {
                        put("date", d.date.toString())
                        put("screenMinutes", d.screenMs / 60_000)
                        put("opens", d.opens)
                        put("pauses", d.pauses)
                    })
                }
            })
            put("hours", org.json.JSONArray().apply { snapshot.hours.forEach { put(it) } })
            put("apps", org.json.JSONArray().apply {
                snapshot.apps.take(10).forEach { app ->
                    put(org.json.JSONObject().apply {
                        put("pkg", app.pkg)
                        put("opens", app.opens)
                        put("screenMinutes", app.screenMs / 60_000)
                        put("pauses", app.pauses)
                        put("impulseRate", app.impulseRate.toDouble())
                        put("avgDwellSeconds", app.avgDwellMs / 1000)
                    })
                }
            })
        }.toString()
    }

    /** Opens of one package in the last 24 hours — what the pause screen shows instead of a timer. */
    /** Pause screens shown for this app today — the number the home list shows. */
    fun pausesToday(packageName: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Int {
        val start = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        return _state.value.attempts.count {
            it.packageName == packageName && it.startedAt >= start && it.blockKind != null
        }
    }

    fun opensLast24h(packageName: String): Int {
        val since = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        return _state.value.attempts.count {
            it.packageName == packageName &&
                it.startedAt >= since &&
                it.outcome != app.opal.core.model.OpenOutcome.DISMISSED
        }
    }

    private suspend fun update(transform: (OpalState) -> OpalState) {
        awaitReady()
        changeState(transform)
    }

    // ---- serialisation ----

    private fun encode(s: OpalState): String = JSONObject().apply {
        put("apps", JSONArray().apply { s.apps.forEach { put(appToJson(it)) } })
        put("schedules", JSONArray().apply { s.schedules.forEach { put(scheduleToJson(it)) } })
        put("attempts", JSONArray().apply { s.attempts.forEach { put(attemptToJson(it)) } })
        put("settings", settingsToJson(s.settings))

        put("streak", s.streakDays)
        put("usage", JSONObject().apply { s.dailyUsage.forEach { (k, v) -> put(k, v) } })
        put("lastOpen", JSONObject().apply { s.lastOpenAt.forEach { (k, v) -> put(k, v) } })
        put("reAt", JSONObject().apply { s.reInterventionAt.forEach { (k, v) -> put(k, v) } })
    }.toString()

    private fun decode(raw: String): OpalState {
        val o = JSONObject(raw)
        return OpalState(
            apps = o.optJSONArray("apps").mapObjects(::appFromJson),
            schedules = o.optJSONArray("schedules").mapObjects(::scheduleFromJson),
            attempts = o.optJSONArray("attempts").mapObjects(::attemptFromJson),
            settings = o.optJSONObject("settings")?.let(::settingsFromJson) ?: UserSettings(),
    
            streakDays = o.optInt("streak", 0),
            dailyUsage = o.optJSONObject("usage").toIntMap(),
            lastOpenAt = o.optJSONObject("lastOpen").toLongMap(),
            reInterventionAt = o.optJSONObject("reAt").toLongMap()
        )
    }

    private fun appToJson(a: ManagedApp) = JSONObject().apply {
        put("pkg", a.packageName)
        put("label", a.label)
        put("enabled", a.enabled)
        put("limit", a.dailyLimit ?: -1)
        put("cooldown", a.cooldownSeconds)
        put("grace", a.graceSeconds)
        put("ms", a.interventionMs ?: -1)
        put("friction", a.friction.name)
        put("reason", a.reason ?: "")
    }

    private fun appFromJson(o: JSONObject) = ManagedApp(
        packageName = o.getString("pkg"),
        label = o.optString("label"),
        enabled = o.optBoolean("enabled", true),
        dailyLimit = o.optInt("limit", -1).takeIf { it >= 0 },
        cooldownSeconds = o.optInt("cooldown", 300),
        graceSeconds = o.optInt("grace", 60),
        interventionMs = o.optInt("ms", -1).takeIf { it >= 0 },
        friction = runCatching { FrictionMode.valueOf(o.optString("friction")) }
            .getOrDefault(FrictionMode.WAIT_10S),
        reason = o.optString("reason").takeIf { it.isNotBlank() }
    )

    private fun scheduleToJson(w: ScheduleWindow) = JSONObject().apply {
        put("id", w.id)
        put("pkg", w.packageName ?: "")
        put("days", w.daysMask)
        put("start", w.startMinute)
        put("end", w.endMinute)
        put("enabled", w.enabled)
    }

    private fun scheduleFromJson(o: JSONObject) = ScheduleWindow(
        id = o.optLong("id"),
        packageName = o.optString("pkg").takeIf { it.isNotBlank() },
        daysMask = o.optInt("days", 0b1111111),
        startMinute = o.optInt("start"),
        endMinute = o.optInt("end"),
        enabled = o.optBoolean("enabled", true)
    )

    private fun attemptToJson(a: OpenAttempt) = JSONObject().apply {
        put("id", a.id)
        put("pkg", a.packageName)
        put("start", a.startedAt)
        put("end", a.endedAt ?: -1)
        put("dur", a.durationMs)
        put("outcome", a.outcome.name)
        put("kind", a.blockKind?.name ?: "")
        put("home", a.endedByHome)
    }

    private fun attemptFromJson(o: JSONObject) = OpenAttempt(
        id = o.optLong("id"),
        packageName = o.getString("pkg"),
        startedAt = o.optLong("start"),
        endedAt = o.optLong("end", -1).takeIf { it >= 0 },
        durationMs = o.optLong("dur"),
        outcome = runCatching { OpenOutcome.valueOf(o.optString("outcome")) }
            .getOrDefault(OpenOutcome.IMPULSE),
        blockKind = o.optString("kind").takeIf { it.isNotBlank() }
            ?.let { k -> runCatching { BlockKind.valueOf(k) }.getOrNull() },
        endedByHome = o.optBoolean("home")
    )

    private fun settingsToJson(s: UserSettings) = JSONObject().apply {
        put("ms", s.interventionMs)
        put("friction", s.defaultFriction.name)
        put("cooldown", s.cooldownSeconds)
        put("grace", s.graceSeconds)
        put("threshold", s.validOpenThresholdMs)
        put("aiKey", s.aiApiKey)
        put("aiModel", s.aiModel)
        put("local", s.onDeviceOnly)
        put("setupAt", s.setupCompletedAt)
    }

    private fun settingsFromJson(o: JSONObject) = UserSettings(
        interventionMs = o.optInt("ms", 1000),
        defaultFriction = runCatching { FrictionMode.valueOf(o.optString("friction")) }
            .getOrDefault(FrictionMode.WAIT_10S),
        cooldownSeconds = o.optInt("cooldown", 300),
        graceSeconds = o.optInt("grace", 60),
        validOpenThresholdMs = o.optLong("threshold", 5000),
        aiApiKey = o.optString("aiKey", ""),
        aiModel = o.optString("aiModel", "deepseek-chat"),
        onDeviceOnly = o.optBoolean("local", true),
        setupCompletedAt = o.optLong("setupAt", 0L)
    )

    private fun <T> JSONArray?.mapObjects(f: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return (0 until length()).map { f(getJSONObject(it)) }
    }

    private fun JSONObject?.toIntMap(): Map<String, Int> {
        if (this == null) return emptyMap()
        return keys().asSequence().associateWith { optInt(it) }
    }

    private fun JSONObject?.toLongMap(): Map<String, Long> {
        if (this == null) return emptyMap()
        return keys().asSequence().associateWith { optLong(it) }
    }

    companion object {
        private const val MAX_ATTEMPTS = 20_000
    }
}
