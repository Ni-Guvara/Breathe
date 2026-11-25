package app.opal.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Re-read the reporting date and zone when the user returns to the app. */
@Composable
fun rememberUsageDate(): Pair<LocalDate, ZoneId> {
    fun current(): Pair<LocalDate, ZoneId> {
        val zone = ZoneId.systemDefault()
        return LocalDate.now(zone) to zone
    }
    var date by remember { mutableStateOf(current()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { date = current() }
    LaunchedEffect(date) {
        val (day, zone) = date
        val midnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        delay((midnight - System.currentTimeMillis()).coerceAtLeast(1L))
        date = current()
    }
    return date
}
