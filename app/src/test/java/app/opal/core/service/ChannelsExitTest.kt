package app.opal.core.service

import app.opal.core.service.ChannelsExit.Action.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelsExitTest {
    private val exit = ChannelsExit(17, 1000)
    private val viewer = "com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI"
    private val animation = "com.tencent.mm.plugin.finder.ui.FinderHomeAnimUI"
    private val launcher = "com.tencent.mm.ui.LauncherUI"

    @Test fun waitForOriginalViewerThenOrdinaryPageThenHome() {
        assertEquals(WAIT, exit.next(1010, null))
        exit.page(viewer, 17, 1030)
        assertEquals(WAIT, exit.next(1032, 17))
        assertEquals(BACK, exit.next(1096, 17))
        exit.page(animation, 18, 1110)
        assertEquals(WAIT, exit.next(1112, 18))
        assertEquals(WAIT, exit.next(1350, 18))
        exit.page(launcher, 12, 1360)
        assertEquals(WAIT, exit.next(1360, 12))
        assertEquals(HOME, exit.next(1470, 12))
        assertEquals(CANCEL, exit.next(1600, 12))
    }

    @Test fun confirmedLandingPageCanGoHomeOnNextStablePoll() {
        assertEquals(WAIT, exit.next(1000, 17))
        assertEquals(BACK, exit.next(1075, 17))
        exit.page(launcher, 12, 1220)
        assertEquals(WAIT, exit.next(1220, 12))
        assertEquals(WAIT, exit.next(1230, 12))
        assertEquals(HOME, exit.next(1244, 12))
    }

    @Test fun lateAnimationOrFocusLossCannotUseTheFastPath() {
        assertEquals(WAIT, exit.next(1000, 17))
        assertEquals(BACK, exit.next(1075, 17))
        exit.page(launcher, 12, 1220)
        assertEquals(WAIT, exit.next(1220, 12))
        assertEquals(WAIT, exit.next(1230, null))
        assertEquals(WAIT, exit.next(1250, 12))
        exit.page(animation, 18, 1260)
        assertEquals(WAIT, exit.next(1280, 12))
        assertEquals(WAIT, exit.next(1400, 18))
        assertEquals(WAIT, exit.next(1550, 18))
    }

    @Test fun neverSendBackTwiceEvenIfTheSameViewerRemains() {
        assertEquals(WAIT, exit.next(1000, 17))
        assertEquals(BACK, exit.next(1090, 17))
        for (t in 1100L..2530L step 20L) {
            exit.page(viewer, 17, t)
            assertEquals(WAIT, exit.next(t, 17))
        }
        assertEquals(HOME, exit.next(2590, 17))
    }

    @Test fun changedWindowOrChatMustNotReceiveBack() {
        exit.page(viewer, 29, 1001)
        assertEquals(WAIT, exit.next(1010, 29))
        assertEquals(WAIT, exit.next(1210, 29))
        exit.page("com.tencent.mm.ui.chatting.ChattingUI", 34, 1230)
        assertEquals(WAIT, exit.next(1240, 34))
        assertEquals(HOME, exit.next(1400, 34))
    }

    @Test fun aReusedIdWithAnOrdinaryActivityCannotReceiveBack() {
        exit.page(launcher, 17, 1010)
        assertEquals(WAIT, exit.next(1010, 17))
        assertEquals(WAIT, exit.next(1100, 17))
        assertEquals(HOME, exit.next(1200, 17))
    }

    @Test fun transientFocusRestartsStabilityWindow() {
        exit.page(launcher, 12, 990)
        assertEquals(WAIT, exit.next(1000, 17))
        assertEquals(WAIT, exit.next(1050, null))
        assertEquals(WAIT, exit.next(1080, 17))
        assertEquals(WAIT, exit.next(1110, 17))
        assertEquals(BACK, exit.next(1150, 17))
    }

    @Test fun noActionWhenThePhoneNeverReturnsToWeChat() {
        assertEquals(WAIT, exit.next(1080, null))
        assertEquals(CANCEL, exit.next(2500, null))
        assertEquals(CANCEL, exit.next(2700, 17))
    }
}
