package app.opal.core.service

import app.opal.core.model.WECHAT_PACKAGE

/**
 * Only an exact WeChat viewer activity is evidence of a Channels visit. In particular, neither
 * the Discover shortcut, a chat mentioning Channels, nor a finder.* package prefix is enough.
 */
internal enum class WeChatPage {
    FEED, OTHER;

    companion object {
        fun identify(pkg: String, name: String?): WeChatPage? {
            if (pkg != WECHAT_PACKAGE || name == null) return null
            return when (name) {
                "com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI",
                "com.tencent.mm.plugin.finder.ui.FinderHomeUI" -> FEED
                else -> if (name.startsWith("com.tencent.mm.") &&
                    (name.endsWith("UI") || name.endsWith("Activity"))) OTHER else null
            }
        }
    }
}

internal class ChannelsVisit {
    enum class Change { ENTER, LEAVE, SAME }
    var feedWindow: Int? = null
        private set
    private var lastSignal = Long.MIN_VALUE

    val active get() = feedWindow != null

    fun owns(pkg: String?, window: Int?): Boolean =
        active && pkg == WECHAT_PACKAGE && feedWindow == window

    /** Call only for a foreground activity. Duplicate resume events do not restart a visit. */
    fun observe(page: WeChatPage, window: Int, at: Long): Change {
        if (window < 0 || at < lastSignal) return Change.SAME
        lastSignal = at
        val before = active
        feedWindow = if (page == WeChatPage.FEED) window else null
        return when {
            !before && active -> Change.ENTER
            before && !active -> Change.LEAVE
            else -> Change.SAME
        }
    }

    fun reset(at: Long) {
        lastSignal = maxOf(lastSignal, at)
        feedWindow = null
    }
}
