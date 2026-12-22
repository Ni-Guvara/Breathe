package app.opal.feature.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.opal.core.model.ProtectionStatus
import app.opal.core.model.protectionStatus
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.OpalPermissions

/** A service may disconnect while the screen stays open, or be toggled in system settings. */
@Composable
fun rememberProtectionStatus(appCount: Int): ProtectionStatus {
    val context = LocalContext.current
    val connected by OpalAccessibilityService.connected.collectAsState()
    var authorized by remember(context, connected) {
        mutableStateOf(OpalPermissions.accessibilityEnabled(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        authorized = OpalPermissions.accessibilityEnabled(context)
    }
    return protectionStatus(authorized, connected, appCount)
}
