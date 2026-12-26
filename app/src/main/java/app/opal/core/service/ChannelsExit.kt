package app.opal.core.service

import app.opal.core.model.WECHAT_PACKAGE

/**
 * One explicit "返回桌面" choice. Back is reserved for the original viewer. Home is a
 * separate action: accepting Back does not mean WeChat has finished its transition.
 * All timestamps use uptime, as do accessibility events.
 */
internal class ChannelsExit(private val original: Int, private val started: Long) {
    enum class Action { WAIT, BACK, HOME, CANCEL }
    private var lastPageAt = started
    private var otherSeen = false
    private var ordinaryWindow: Int? = null
    private var returnedToLauncher = false
    private var candidate: Int? = null
    private var stableSince = started
    private var backAt: Long? = null
    private var done = false
    private var confirmedViewer = false

    fun page(name: String?, id: Int, at: Long) {
        if (done || at < lastPageAt || id < 0) return
        val page = WeChatPage.identify(WECHAT_PACKAGE, name) ?: return
        lastPageAt = at
        confirmedViewer = page == WeChatPage.FEED && id == original
        returnedToLauncher = backAt != null && name == "com.tencent.mm.ui.LauncherUI"
        if (page == WeChatPage.OTHER) {
            // FinderHomeAnimUI is the short-lived exit animation, not the destination.
            otherSeen = true
            ordinaryWindow = id.takeUnless { name == "com.tencent.mm.plugin.finder.ui.FinderHomeAnimUI" }
        } else ordinaryWindow = null
    }

    /** Null means the pause still owns focus or the system is between two windows.
     * A different foreground app must cancel this operation at the service boundary. */
    fun next(now: Long, weChatWindow: Int?): Action {
        if (done) return Action.CANCEL
        val window = weChatWindow?.takeIf { it >= 0 }
        if (window != candidate) {
            candidate = window
            stableSince = now
        }
        val sinceBack = backAt
        if (now - (sinceBack ?: started) >= TIMEOUT_MS) {
            done = true
            // If Back was rejected, still honor Home, never issue a second Back.
            return if (window != null) Action.HOME else Action.CANCEL
        }
        if (window == null) return Action.WAIT
        val stable = now - stableSince
        val viewerSettle = if (confirmedViewer) 16L else 34L
        if (sinceBack == null && !otherSeen && window == original && stable >= viewerSettle) {
            backAt = now
            return Action.BACK
        }
        // The known WeChat landing page after our Back needs only a second focus check.
        // Keep the longer guard for unrecognized return paths and external navigation.
        val settleMs = if (returnedToLauncher) 16L else 110L
        if (window == ordinaryWindow && stable >= settleMs) {
            done = true
            return Action.HOME
        }
        return Action.WAIT
    }

    private companion object {
        const val TIMEOUT_MS = 1_500L
    }
}
