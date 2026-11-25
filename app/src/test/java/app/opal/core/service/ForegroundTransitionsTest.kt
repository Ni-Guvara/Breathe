package app.opal.core.service

import org.junit.Assert.*
import org.junit.Test

class ForegroundTransitionsTest {
    private val ignored = setOf("ime", "systemui")
    private val tracker = ForegroundTransitions()
    private fun enter(pkg: String?, focus: String? = pkg, content: Boolean = false,
                      interactive: Boolean = true) =
        tracker.accept(pkg, focus, content, ignored, interactive)

    @Test fun sameAppActivityChangesDoNotReenter() {
        assertTrue(enter("managed"))
        assertFalse(enter("managed"))
    }
    @Test fun keyboardAndSystemUiDoNotEndSession() {
        enter("managed")
        assertFalse(enter("ime"))
        assertFalse(enter("systemui"))
        assertEquals("managed", tracker.current)
        assertFalse(enter("managed"))
    }
    @Test fun quickHomeAndReopenIsNotDropped() {
        assertTrue(enter("managed"))
        assertTrue(enter("home"))
        assertTrue(enter("managed"))
    }
    @Test fun lateBackgroundAndPipEventsCannotReplaceFocus() {
        enter("home")
        assertFalse(enter("managed", "home"))
        assertEquals("home", tracker.current)
    }
    @Test fun contentFallbackRequiresConfirmedFocus() {
        assertFalse(enter("managed", null, true))
        assertTrue(enter("managed", "managed", true))
        assertFalse(enter("managed", "managed", true))
    }
    @Test fun coldStateEventCanWorkWithoutWindowTree() {
        assertTrue(enter("managed", null))
    }
    @Test fun lockAndEmptyEventsAreIgnored() {
        assertFalse(enter("managed", interactive = false))
        assertFalse(enter(null))
        assertFalse(enter(""))
        assertNull(tracker.current)
    }
    @Test fun ownInterventionThenAllowCanTrackTargetAgain() {
        enter("managed")
        assertTrue(enter("opal"))
        assertTrue(enter("managed"))
    }
}
