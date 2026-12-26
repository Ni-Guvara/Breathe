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

    @Test fun neverInterruptWechatExitAnimationEvenAfterTheViewerIsGone() {
        exit.page(viewer, 17, 1020)
        assertEquals(WAIT, exit.next(1021, 17))
        assertEquals(BACK, exit.next(1037, 17))
        exit.page(animation, 18, 1110)
        for (at in 1120L..1540L step 16L) assertEquals(WAIT, exit.next(at, 18))
        exit.page(launcher, 12, 1600)
        assertEquals(WAIT, exit.next(1600, 12))
        assertEquals(HOME, exit.next(1624, 12))
    }

    @Test fun cardCompletesMostOfItsRetreatInTwoTenthsOfASecond() {
        val early = ChannelsExitMotion.frame(200, null)
        org.junit.Assert.assertTrue(early.scale in .68f.. .72f)
        org.junit.Assert.assertTrue(early.scale - ChannelsExitMotion.frame(1000, null).scale < .05f)
    }

    @Test fun cardKeepsMovingAndNeverExposesWeChatWhileWaiting() {
        var previous = ChannelsExitMotion.frame(0, null)
        assertEquals(1f, previous.scale)
        assertEquals(0f, previous.drop)
        for (t in 1L..2500 step 8) {
            val frame = ChannelsExitMotion.frame(t, null)
            org.junit.Assert.assertTrue(frame.scale < previous.scale && frame.drop > previous.drop)
            assertEquals(1f, frame.backdropAlpha)
            assertEquals(1f, frame.cardAlpha)
            assertEquals(false, frame.finished)
            previous = frame
        }
    }

    @Test fun lateOrEarlyLauncherNeverSnapsOrReversesTheCard() {
        for (time in listOf(180L, 450L, 820L, 1600L)) {
            var last = ChannelsExitMotion.frame(time, null)
            assertEquals(last, ChannelsExitMotion.frame(time, 0L))
            for (elapsed in 1L..ChannelsExitMotion.FINISH_MS) {
                val frame = ChannelsExitMotion.frame(time + elapsed, elapsed)
                org.junit.Assert.assertTrue(frame.cardAlpha <= last.cardAlpha)
                org.junit.Assert.assertTrue(frame.backdropAlpha <= last.backdropAlpha)
                org.junit.Assert.assertTrue(frame.scale <= last.scale && frame.drop >= last.drop)
                org.junit.Assert.assertTrue(frame.cardAlpha >= frame.backdropAlpha)
                last = frame
            }
            assertEquals(0f, last.backdropAlpha, .00001f)
            assertEquals(0f, last.cardAlpha, .00001f)
            assertEquals(true, last.finished)
        }
    }

    @Test fun fallbackNeedsStableHomeAndMustWaitForTheOutgoingTask() {
        val state = DesktopArrival(1000)
        assertEquals(false, state.ready(1010, true))
        assertEquals(false, state.ready(1830, true))
        assertEquals(false, state.ready(2080, false))
        assertEquals(false, state.ready(2090, true))
        assertEquals(false, state.ready(2106, true))
        assertEquals(true, state.ready(2138, true))
    }

    @Test fun fourObservedK90AnimationDurationsAllWaitForOrdinaryWechat() {
        for (elapsed in listOf(55L, 120L, 210L, 352L)) {
            val state = ChannelsExit(17, 1000)
            state.page(viewer, 17, 1010)
            assertEquals(WAIT, state.next(1011, 17))
            assertEquals(BACK, state.next(1030, 17))
            state.page(animation, 18, 1110)
            assertEquals(WAIT, state.next(1110, 18))
            assertEquals(WAIT, state.next(1110 + elapsed, 18))
            state.page(launcher, 12, 1120 + elapsed)
            assertEquals(WAIT, state.next(1120 + elapsed, 12))
            assertEquals(HOME, state.next(1136 + elapsed, 12))
        }
    }

    @Test fun noActionWhenThePhoneNeverReturnsToWeChat() {
        assertEquals(WAIT, exit.next(1080, null))
        assertEquals(CANCEL, exit.next(2500, null))
        assertEquals(CANCEL, exit.next(2700, 17))
    }
}
