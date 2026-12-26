package app.opal.core.service

import app.opal.core.data.OpalState
import app.opal.core.data.policyFor
import app.opal.core.data.withManagedApps
import app.opal.core.data.withPrelude
import app.opal.core.model.*
import app.opal.core.policy.PolicyEngine
import org.junit.Assert.*
import org.junit.Test

class ChannelsVisitTest {
    private val viewer = "com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI"
    private val wx = ManagedApp(WECHAT_PACKAGE, "微信", channelsOnly = true)
    private val visit = ChannelsVisit()

    @Test fun matchOnlyNamedViewersInTheRightPackage() {
        assertEquals(WeChatPage.FEED, WeChatPage.identify(WECHAT_PACKAGE, viewer))
        assertEquals(WeChatPage.FEED, WeChatPage.identify(WECHAT_PACKAGE, viewer.replace("Affinity", "")))
        assertNull(WeChatPage.identify("other", viewer))
        assertNull(WeChatPage.identify(WECHAT_PACKAGE, null))
        for (name in listOf("视频号", "android.widget.FrameLayout", "com.tencent.mm.ui.LauncherUI",
            "com.tencent.mm.ui.chatting.ChattingUI", "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI",
            "com.tencent.mm.plugin.wallet.pay.ui.WalletPayUI", "com.tencent.mm.plugin.finder.ui.FinderProfileUI",
            viewer + "Preview")) {
            assertNotEquals(name, WeChatPage.FEED, WeChatPage.identify(WECHAT_PACKAGE, name))
        }
    }

    @Test fun sameAppNavigationCanEnterExitAndEnterAgain() {
        assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.OTHER, 100, 1))
        assertEquals(ChannelsVisit.Change.ENTER, visit.observe(WeChatPage.FEED, 101, 2))
        repeat(80) { assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.FEED, 101, 3L + it)) }
        assertEquals(ChannelsVisit.Change.LEAVE, visit.observe(WeChatPage.OTHER, 100, 85))
        assertFalse(visit.active)
        assertEquals(ChannelsVisit.Change.ENTER, visit.observe(WeChatPage.FEED, 104, 86))
    }

    @Test fun timersRequireTheSameForegroundWindow() {
        assertFalse(visit.owns(WECHAT_PACKAGE, null))
        visit.observe(WeChatPage.FEED, 8, 10)
        assertTrue(visit.owns(WECHAT_PACKAGE, 8))
        assertFalse(visit.owns(WECHAT_PACKAGE, 9))
        assertFalse(visit.owns("other", 8))
        assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.FEED, 9, 20))
        assertFalse(visit.owns(WECHAT_PACKAGE, 8))
        assertTrue(visit.owns(WECHAT_PACKAGE, 9))
        visit.reset(21)
        assertFalse(visit.owns(WECHAT_PACKAGE, 9))
    }

    @Test fun staleEventsDoNotResurrectVisits() {
        visit.observe(WeChatPage.FEED, 8, 6)
        visit.observe(WeChatPage.OTHER, 9, 8)
        assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.FEED, 8, 7))
        assertFalse(visit.active)
        visit.reset(12)
        assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.FEED, 8, 11))
        assertEquals(ChannelsVisit.Change.SAME, visit.observe(WeChatPage.FEED, -1, 13))
        assertFalse(visit.active)
    }

    @Test fun otherWeChatScreensNeverTriggerPolicyEvenWithAnExhaustedBudget() {
        val state = OpalState(apps = listOf(wx.copy(dailyLimit = 0)))
        val snap = state.policyFor(WECHAT_PACKAGE, 10L)
        val engine = PolicyEngine()
        assertEquals(Decision.Allow(DecisionReason.NOT_RESTRICTED), engine.evaluate(WECHAT_PACKAGE, snap))
        assertTrue(engine.evaluate(WECHAT_PACKAGE, snap.copy(inChannels = true)) is Decision.Block)
    }

    @Test fun viewerRespectsExistingPolicyAndQuietPeriods() {
        val engine = PolicyEngine()
        val snap = OpalState(apps = listOf(wx)).policyFor(WECHAT_PACKAGE, 10L).copy(inChannels = true)
        assertTrue(engine.evaluate(WECHAT_PACKAGE, snap) is Decision.Intervene)
        val allDay = QuietPeriod("rest", 0, 1440, QuietRepeat.DAILY)
        assertEquals(Decision.Allow(DecisionReason.QUIET_PERIOD),
            engine.evaluate(WECHAT_PACKAGE, snap.copy(quietPeriods = listOf(allDay))))
    }

    @Test fun scopeChangesOnlyInvalidateWeChatAllowanceAndPreserveRules() {
        val old = ManagedApp(WECHAT_PACKAGE, "微信")
        assertFalse(old.channelsOnly)
        val allowance = mapOf(WECHAT_PACKAGE to 8000L, "other" to 9000L)
        val state = OpalState(apps = listOf(old), lastOpenAt = allowance, reInterventionAt = allowance)
        val prelude = Prelude(PreludeMode.REDIRECT, target = "com.tencent.weread")
        val updated = state.withPrelude(WECHAT_PACKAGE, prelude, true)
        assertEquals("微信视频号", updated.apps.single().protectionLabel)
        assertEquals(prelude, updated.apps.single().prelude)
        assertEquals(mapOf("other" to 9000L), updated.reInterventionAt)
        assertEquals(mapOf("other" to 9000L), updated.lastOpenAt)
        val edit = updated.withPrelude(WECHAT_PACKAGE, Prelude(PreludeMode.MESSAGE, message = "先休息"))
        assertTrue(edit.apps.single().protectsChannelsOnly)
        assertEquals("微信", edit.withPrelude(WECHAT_PACKAGE, prelude, false).apps.single().protectionLabel)
    }

    @Test fun wholeAppAndOtherPackagesAreUnchanged() {
        val old = wx.copy(channelsOnly = false)
        val other = ManagedApp("com.test", "Other", channelsOnly = true)
        val stored = OpalState().withManagedApps(listOf(old, other))
        assertFalse(stored.apps.last().channelsOnly)
        for (pkg in listOf(WECHAT_PACKAGE, "com.test")) {
            assertTrue(PolicyEngine().evaluate(pkg, stored.policyFor(pkg, 10L)) is Decision.Intervene)
        }
    }
}
