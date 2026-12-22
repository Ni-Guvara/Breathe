package app.opal.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtectionStatusTest {
    @Test fun revokedPermissionTakesPriorityOverAStaleConnection() {
        for (connected in listOf(false, true)) {
            for (count in listOf(0, 1)) {
                assertEquals(ProtectionStatus.NEED_PERMISSION, protectionStatus(false, connected, count))
            }
        }
    }

    @Test fun aSystemGrantAloneDoesNotMeanTheServiceIsRunning() {
        assertEquals(ProtectionStatus.DISCONNECTED, protectionStatus(true, false, 0))
        assertEquals(ProtectionStatus.DISCONNECTED, protectionStatus(true, false, 1))
    }

    @Test fun aConnectedServiceNeedsAtLeastOneEnabledApp() {
        assertEquals(ProtectionStatus.NO_APPS, protectionStatus(true, true, 0))
        assertEquals(ProtectionStatus.ACTIVE, protectionStatus(true, true, 1))
        assertEquals(ProtectionStatus.ACTIVE, protectionStatus(true, true, 10))
    }
}
