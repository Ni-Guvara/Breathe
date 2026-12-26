package app.opal.core.service

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.doOnPreDraw

/**
 * Give the OS a Breathe surface for the real Home animation. It must match the
 * moving cover before taking over, never enter Recents, and never survive reuse.
 * There is no screenshot or target app data in the Intent.
 */
class ChannelsHomeActivity : Activity() {
    private var committed = false
    private var dispatched = false
    private val ticket get() = intent.getStringExtra(EXTRA_TICKET)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        val cover = OpalAccessibilityService.instance?.homeCover(ticket)
        val content = if (savedInstanceState == null) cover?.handoffView(this) else null
        if (content == null) return finish()
        setContentView(content)
        content.doOnPreDraw {
            fun frameReady() {
                committed = true
                dispatchIfReady()
            }
            if (it.isHardwareAccelerated) it.viewTreeObserver.registerFrameCommitCallback { frameReady() }
            else it.postOnAnimation { frameReady() }
        }
        content.postDelayed({ if (!isFinishing && !isDestroyed) finish() }, 2_000L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) dispatchIfReady()
    }

    private fun dispatchIfReady() {
        if (!committed || dispatched || isFinishing || isDestroyed || !hasWindowFocus()) return
        dispatched = true
        if (OpalAccessibilityService.instance?.showHomeFromCard(ticket) != true) finish()
    }

    override fun onStop() {
        super.onStop()
        finish()
    }

    companion object {
        internal const val EXTRA_TICKET = "channels_exit_ticket"
    }
}
