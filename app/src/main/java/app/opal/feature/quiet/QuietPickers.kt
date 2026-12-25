package app.opal.feature.quiet

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalSmallButton
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuietTimePicker(
    title: String,
    minute: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = minute / 60, initialMinute = minute % 60, is24Hour = true
    )
    PickerDialog(title, onDismiss, { onConfirm(state.hour * 60 + state.minute) }) {
        TimePicker(state = state, layoutType = TimePickerLayoutType.Vertical)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuietDatePicker(
    date: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    // Material encodes a calendar date at UTC midnight. Converting through the device
    // time zone would shift the chosen day on phones west of UTC.
    val state = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * MILLIS_PER_DAY)
    PickerDialog("开始日期", onDismiss, {
        state.selectedDateMillis?.let { onConfirm(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) }
    }) {
        DatePicker(state = state, title = null, headline = null, showModeToggle = false)
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

@Composable
private fun PickerDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    picker: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(8.dp).widthIn(max = 380.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = OpalColors.Panel
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        title, color = OpalColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().padding(20.dp).semantics { heading() }
                    )
                    // Keep picker labels in the app's language without changing the system locale.
                    val context = LocalContext.current
                    val config = LocalConfiguration.current
                    val chinese = remember(context, config) {
                        context.createConfigurationContext(Configuration(config).apply {
                            setLocale(Locale.SIMPLIFIED_CHINESE)
                        })
                    }
                    CompositionLocalProvider(
                        LocalContext provides chinese,
                        LocalConfiguration provides chinese.resources.configuration,
                        content = picker
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OpalSmallButton("取消", onDismiss, Modifier.weight(1f), fontSize = 16.sp)
                    OpalSmallButton("确定", onConfirm, Modifier.weight(1f), accent = true, fontSize = 16.sp)
                }
            }
        }
    }
}
