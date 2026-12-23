package app.opal.core.service

import app.opal.core.service.RedirectWatch.Action.*
import org.junit.Assert.assertEquals
import org.junit.Test

class RedirectWatchTest {
    private val watch = RedirectWatch("id", "short.video", "reader", issuedAt = 1_000L)
    private val owner = "app.opal.onesec"

    @Test fun systemPromptIsNotSuccessAndCanTakeTime() {
        assertEquals(WAIT, watch.observe(1_040L, "com.miui.securitycenter", owner))
        assertEquals(WAIT, watch.observe(17_000L, "com.miui.securitycenter", owner))
        assertEquals(CONFIRM, watch.observe(18_000L, "reader", owner))
    }

    @Test fun appEventsUnderTheConfirmationAreNotForegroundSwitches() {
        assertEquals(DROP, watch.observe(1_700L, null, owner, "short.video", 950L))
        assertEquals(DROP, watch.observe(1_800L, null, owner, "short.video"))
    }

    @Test fun loadingOrUnfocusedTargetDoesNotProveLaunch() {
        assertEquals(WAIT, watch.observe(1_015L, owner, owner, "reader"))
        assertEquals(DROP, watch.observe(1_090L, null, owner, "reader"))
        assertEquals(CONFIRM, watch.observe(2_100L, "reader", owner))
    }

    @Test fun returningFromACancelledPromptReEnablesRetry() {
        assertEquals(WAIT, watch.observe(1_200L, "system.dialog", owner))
        assertEquals(CANCEL, watch.observe(3_300L, owner, owner))
    }

    @Test fun aRealSourceReentryStillNeedsProtection() {
        assertEquals(CANCEL, watch.observe(1_400L, "short.video", owner))
    }

    @Test fun targetSplashBehindDialogMustNotTriggerAnotherGuard() {
        assertEquals(DROP, watch.observe(1_100L, null, owner, "reader"))
        assertEquals(WAIT, watch.observe(1_300L, "system.dialog", owner, "reader"))
        assertEquals(CONFIRM, watch.observe(3_500L, "reader", owner, "reader"))
    }

    @Test fun noFocusTimesOutWithoutAMisleadingSuccess() {
        assertEquals(CANCEL, watch.observe(61_200L, null, owner))
    }

    @Test fun oldEventsCannotCompleteNewerRequest() {
        assertEquals(DROP, watch.observe(1_030L, "reader", owner, "reader", 980L))
    }
}
