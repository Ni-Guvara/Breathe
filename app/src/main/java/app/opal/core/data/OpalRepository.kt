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
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.QuietPeriod
import app.opal.core.model.QuietRepeat
import app.opal.core.model.quietUntil
import app.opal.core.model.ScheduleWindow
import app.opal.core.model.UserSettings
import app.opal.core.model.WECHAT_PACKAGE
import app.opal.core.model.canRedirect
import app.opal.core.model.restoreApps
import app.opal.core.policy.PolicySnapshot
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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val Context.opalDataStore: DataStore<Preferences> by preferencesDataStore(name = "opal_state")
private const val MAX_ATTEMPTS = 20_000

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
    val reInterventionAt: Map<String, Long> = emptyMap(),
    val quietPeriods: List<QuietPeriod> = emptyList()
) {
    fun usedToday(pkg: String, date: LocalDate = LocalDate.now()): Int =
        dailyUsage["$pkg@$date"] ?: 0
}

/** All inputs for a single decision come from the same immutable snapshot. */
internal fun OpalState.policyFor(pkg: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): PolicySnapshot {
    val app = apps.firstOrNull { it.packageName == pkg }
    return PolicySnapshot(
        apps = if (app == null) emptyMap() else mapOf(pkg to app),
        schedules = schedules,
        quietPeriods = quietPeriods,
        dailyUsed = if (app?.dailyLimit == null) emptyMap()
            else mapOf(pkg to usedToday(pkg, Instant.ofEpochMilli(now).atZone(zone).toLocalDate())),
        lastValidOpenAt = lastOpenAt,
        now = now,
        settings = settings,
        zone = zone
    )
}

internal fun OpalState.withAttempt(attempt: OpenAttempt): OpalState {
    val first = (attempts.size - MAX_ATTEMPTS + 1).coerceAtLeast(0)
    val updated = ArrayList<OpenAttempt>(attempts.size - first + 1)
    updated.addAll(if (first == 0) attempts else attempts.subList(first, attempts.size))
    updated.add(attempt)
    return copy(attempts = java.util.Collections.unmodifiableList(updated))
}

internal fun OpalState.withConfirmedPause(attempt: OpenAttempt): OpalState {
    // Repeated focus callbacks usually refer to the newest entry. Older IDs still
    // need deduplication after another session was recorded or the app restarted.
    if (attempts.lastOrNull()?.id == attempt.id) return this
    for (i in 0 until attempts.lastIndex) if (attempts[i].id == attempt.id) return this
    return withAttempt(attempt)
}

internal fun List<OpenAttempt>.withPauseOutcome(id: Long?, outcome: OpenOutcome): List<OpenAttempt> {
    if (id == null || outcome == OpenOutcome.PAUSE_SHOWN) return this
    fun pending(record: OpenAttempt) = record.id == id && record.outcome == OpenOutcome.PAUSE_SHOWN
    if (indexOfLast { pending(it) } < 0) return this
    val history = this
    return buildList(size) {
        for (record in history) add(if (pending(record)) record.copy(outcome = outcome) else record)
    }
}

// Forget live timers, but keep past decisions and session history.
internal fun OpalState.withoutApp(pkg: String): OpalState = copy(
    apps = apps.filterNot { it.packageName == pkg },
    lastOpenAt = lastOpenAt - pkg,
    reInterventionAt = reInterventionAt - pkg
)

internal fun OpalState.withFriction(mode: FrictionMode): OpalState = copy(
    settings = settings.copy(defaultFriction = mode),
    apps = apps.map { it.copy(friction = mode, interventionMs = mode.waitSeconds * 1000) }
)

/** Validate the final graph, including all new apps, before publishing a single state change. */
internal fun OpalState.withManagedApps(changes: List<ManagedApp>): OpalState {
    val merged = apps.associateBy { it.packageName }.toMutableMap()
    for (item in changes) {
        merged[item.packageName] = item.copy(
            prelude = item.prelude.normalized(), channelsOnly = item.protectsChannelsOnly
        )
    }
    val updated = merged.values.toList()
    for (app in updated) {
        if (app.prelude.mode == PreludeMode.REDIRECT) {
            require(canRedirect(app.packageName, app.prelude.target, updated)) { "目标无效或形成循环" }
        }
    }
    val wasScoped = apps.firstOrNull { it.packageName == WECHAT_PACKAGE }?.protectsChannelsOnly == true
    val scoped = merged[WECHAT_PACKAGE]?.protectsChannelsOnly == true
    return if (wasScoped == scoped) copy(apps = updated) else copy(
        apps = updated,
        lastOpenAt = lastOpenAt - WECHAT_PACKAGE,
        reInterventionAt = reInterventionAt - WECHAT_PACKAGE
    )
}

internal fun OpalState.withPrelude(pkg: String, prelude: Prelude, channelsOnly: Boolean? = null): OpalState {
    val current = requireNotNull(apps.firstOrNull { it.packageName == pkg }) { "该应用已移除" }
    return withManagedApps(listOf(current.copy(
        prelude = prelude, channelsOnly = channelsOnly ?: current.channelsOnly
    )))
}

/**
 * Single source of truth, persisted as one JSON blob in DataStore.
 *
 * Deliberately not Room yet: the MVP has <10 managed apps and capped history, and this keeps
 * the skeleton free of KSP. Swap in Room behind the same API once history queries grow (PRD §7).
 */
class OpalRepository(context: Context) {

    private val appContext = context.applicationContext
    private val catalog = AppCatalog(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val key = stringPreferencesKey("state_json")

    private val _state = MutableStateFlow(OpalState())
    val state: StateFlow<OpalState> = _state.asStateFlow()

    private val stateLock = Any()
    private val pendingChanges = mutableListOf<(OpalState) -> OpalState>()
    private val writes = Channel<Unit>(Channel.CONFLATED)
    private val receipts = mutableListOf<CompletableDeferred<Unit>>()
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
                if (pendingChanges.isNotEmpty()) writes.trySend(Unit)
                pendingChanges.clear()
                _ready.value = true
            }
            loaded.complete(Unit)
            // A single writer preserves mutation order; older snapshots cannot overwrite newer ones.
            for (signal in writes) {
                // Keep acknowledgements for every explicit save, even when snapshots coalesce.
                val (next, waiting) = synchronized(stateLock) {
                    val pending = receipts.toList()
                    receipts.clear()
                    _state.value to pending
                }
                runCatching { appContext.opalDataStore.edit { prefs -> prefs[key] = encode(next) } }
                    .onSuccess { waiting.forEach { it.complete(Unit) } }
                    .onFailure { error ->
                        android.util.Log.e("OpalRepository", "Could not persist configuration", error)
                        waiting.forEach { it.completeExceptionally(error) }
                    }
            }
        }
    }

    private suspend fun saveRules(transform: (OpalState) -> OpalState) {
        awaitReady()
        val receipt = CompletableDeferred<Unit>()
        val (before, after) = synchronized(stateLock) {
            val old = _state.value
            val new = transform(old)
            _state.value = new
            receipts += receipt
            writes.trySend(Unit)
            old to new
        }
        try {
            receipt.await()
        } catch (error: java.io.IOException) {
            // Preserve later edits and unrelated usage events if this write was unsuccessful.
            changeState { current ->
                current.copy(
                    apps = if (current.apps === after.apps) before.apps else current.apps,
                    lastOpenAt = if (current.lastOpenAt === after.lastOpenAt) before.lastOpenAt else current.lastOpenAt,
                    reInterventionAt = if (current.reInterventionAt === after.reInterventionAt)
                        before.reInterventionAt else current.reInterventionAt,
                    quietPeriods = if (current.quietPeriods === after.quietPeriods)
                        before.quietPeriods else current.quietPeriods
                )
            }
            throw error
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
            if (next == _state.value) return
            _state.value = next
            writes.trySend(Unit)
        }
    }

    fun appFor(pkg: String): ManagedApp? = _state.value.apps.firstOrNull { it.packageName == pkg }

    fun snapshot(pkg: String, now: Long): PolicySnapshot = _state.value.policyFor(pkg, now)

    fun quietUntil(now: Long = System.currentTimeMillis()): Long? {
        val periods = _state.value.quietPeriods
        return if (periods.isEmpty()) null else periods.quietUntil(now)
    }

    suspend fun setQuietPeriod(period: QuietPeriod) {
        saveRules { current ->
            val others = current.quietPeriods
            val periods = if (others.any { it.id == period.id }) {
                others.map { if (it.id == period.id) period else it }
            } else others + period
            current.copy(quietPeriods = periods)
        }
    }

    suspend fun removeQuietPeriod(id: String) {
        saveRules { current ->
            current.copy(quietPeriods = current.quietPeriods.filterNot { it.id == id })
        }
    }

    suspend fun upsertApps(apps: List<ManagedApp>) {
        val changes = apps.toList()
        validateDestinations(changes.map { it.prelude })
        saveRules { it.withManagedApps(changes) }
    }

    suspend fun setPrelude(pkg: String, prelude: Prelude, channelsOnly: Boolean? = null) {
        validateDestinations(listOf(prelude))
        saveRules { it.withPrelude(pkg, prelude, channelsOnly) }
    }

    // PackageManager calls run outside the state lock. The click rechecks availability.
    private suspend fun validateDestinations(preludes: List<Prelude>) {
        val targets = preludes.filter { it.mode == PreludeMode.REDIRECT }.map { it.target }.distinct()
        if (targets.isEmpty()) return
        withContext(Dispatchers.IO) {
            require(targets.all(catalog::canLaunch)) { "目标应用不可用" }
        }
    }

    suspend fun removeApp(pkg: String) {
        update { it.withoutApp(pkg) }
    }

    /** The service and the settings UI must see the same mode in one state change. */
    suspend fun applyFrictionToAll(mode: FrictionMode) {
        update { it.withFriction(mode) }
    }

    /** Called when the user actually spends one allowance ("继续打开"). */
    fun reInterventionDeadline(pkg: String): Long? = _state.value.reInterventionAt[pkg]

    /** Only a single visit to Channels can use its timer. */
    fun endChannelsVisit() {
        changeState { state ->
            if (state.apps.none { it.protectsChannelsOnly }) state else state.copy(
                lastOpenAt = state.lastOpenAt - WECHAT_PACKAGE,
                reInterventionAt = state.reInterventionAt - WECHAT_PACKAGE
            )
        }
    }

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

    fun continueFromPause(pkg: String, pauseId: Long?, now: Long, deadline: Long) {
        val usageKey = "$pkg@${LocalDate.now()}"
        changeState { current ->
            current.copy(
                attempts = current.attempts.withPauseOutcome(pauseId, OpenOutcome.CONTINUED),
                lastOpenAt = current.lastOpenAt + (pkg to now),
                reInterventionAt = current.reInterventionAt + (pkg to deadline),
                dailyUsage = current.dailyUsage + (usageKey to (current.dailyUsage.getOrDefault(usageKey, 0) + 1))
            )
        }
    }

    fun recordPauseNow(id: Long, pkg: String, kind: BlockKind) {
        val attempt = OpenAttempt(id = id, packageName = pkg, startedAt = System.currentTimeMillis(),
            outcome = OpenOutcome.PAUSE_SHOWN, blockKind = kind)
        changeState { it.withConfirmedPause(attempt) }
    }

    fun dismissPause(id: Long?) {
        if (id == null) return
        changeState {
            val history = it.attempts.withPauseOutcome(id, OpenOutcome.DISMISSED)
            if (history === it.attempts) it else it.copy(attempts = history)
        }
    }

    fun recordAttempt(attempt: OpenAttempt) {
        changeState { it.withAttempt(attempt) }
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        update { it.copy(settings = transform(it.settings)) }
    }

    // ---- derived values for UI ----

    fun analytics(days: Int): app.opal.core.model.AnalyticsSnapshot =
        app.opal.core.model.aggregateUsage(state.value.attempts, days)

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
                put("savedMinutes", totals.savedMs / 60_000.0)
                put("screenMinutes", totals.screenMs / 60_000.0)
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
                        put("screenMinutes", d.screenMs / 60_000.0)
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
                        put("screenMinutes", app.screenMs / 60_000.0)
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
                it.blockKind == null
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
        put("quietPeriods", JSONArray().apply {
            s.quietPeriods.forEach { period ->
                put(JSONObject().apply {
                    put("id", period.id)
                    put("start", period.startMinute)
                    put("end", period.endMinute)
                    put("repeat", period.repeat.name)
                    put("date", period.onceDate?.toString())
                    put("enabled", period.enabled)
                })
            }
        })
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
            apps = restoreApps(o.optJSONArray("apps").mapObjects(::appFromJson)),
            schedules = o.optJSONArray("schedules").mapObjects(::scheduleFromJson),
            quietPeriods = restoreQuietPeriods(o.optJSONArray("quietPeriods")),
            attempts = o.optJSONArray("attempts").mapObjects(::attemptFromJson),
            settings = o.optJSONObject("settings")?.let(::settingsFromJson) ?: UserSettings(),
    
            streakDays = o.optInt("streak", 0),
            dailyUsage = o.optJSONObject("usage").toIntMap(),
            lastOpenAt = o.optJSONObject("lastOpen").toLongMap(),
            reInterventionAt = o.optJSONObject("reAt").toLongMap()
        )
    }

    // An incomplete or unknown rule must never disable protection or block restoring other data.
    private fun restoreQuietPeriods(array: JSONArray?): List<QuietPeriod> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            runCatching {
                QuietPeriod(
                    id = item.getString("id"),
                    startMinute = item.getInt("start"),
                    endMinute = item.getInt("end"),
                    repeat = QuietRepeat.valueOf(item.getString("repeat")),
                    onceDate = item.optString("date").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) },
                    enabled = item.getBoolean("enabled")
                )
            }.getOrNull()
        }.distinctBy { it.id }
    }

    private fun appToJson(a: ManagedApp) = JSONObject().apply {
        put("pkg", a.packageName)
        put("label", a.label)
        if (a.protectsChannelsOnly) put("channelsOnly", true)
        put("enabled", a.enabled)
        put("limit", a.dailyLimit ?: -1)
        put("cooldown", a.cooldownSeconds)
        put("grace", a.graceSeconds)
        put("ms", a.interventionMs ?: -1)
        put("friction", a.friction.name)
        put("reason", a.reason ?: "")
        if (a.prelude.mode != PreludeMode.NONE) {
            put("prelude", JSONObject().apply {
                put("mode", a.prelude.mode.name)
                when (a.prelude.mode) {
                    PreludeMode.REDIRECT -> put("target", a.prelude.target)
                    PreludeMode.MESSAGE -> put("message", a.prelude.message)
                    PreludeMode.NONE -> Unit
                }
            })
        }
    }

    private fun appFromJson(o: JSONObject) = ManagedApp(
        packageName = o.getString("pkg"),
        label = o.optString("label"),
        channelsOnly = o.optString("pkg") == WECHAT_PACKAGE && o.optBoolean("channelsOnly", false),
        enabled = o.optBoolean("enabled", true),
        dailyLimit = o.optInt("limit", -1).takeIf { it >= 0 },
        cooldownSeconds = o.optInt("cooldown", 300),
        graceSeconds = o.optInt("grace", 60),
        interventionMs = o.optInt("ms", -1).takeIf { it >= 0 },
        friction = runCatching { FrictionMode.valueOf(o.optString("friction")) }
            .getOrDefault(FrictionMode.WAIT_10S),
        reason = o.optString("reason").takeIf { it.isNotBlank() },
        prelude = o.optJSONObject("prelude")?.let { p ->
            Prelude(
                mode = PreludeMode.entries.firstOrNull { it.name == p.opt("mode") } ?: PreludeMode.NONE,
                target = p.opt("target") as? String ?: "",
                message = p.opt("message") as? String ?: ""
            )
        } ?: Prelude()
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
}
