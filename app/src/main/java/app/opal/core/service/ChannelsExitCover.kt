package app.opal.core.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.doOnPreDraw
import app.opal.R

/**
 * Short visual bridge across Back and Home. Only the app's own pause window is copied.
 * No screen capture permission, no file, no access to WeChat pixels or window contents.
 * Each instance belongs to one dismissal and has an absolute lifetime limit.
 */
internal class ChannelsExitCover(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val manager = service.getSystemService(WindowManager::class.java)
    private var layer: FrameLayout? = null
    private val started = SystemClock.uptimeMillis()
    private var firstFrameMs = -1L
    private var desktopMs = -1L
    private var ready: (() -> Unit)? = null
    private var closed = false

    fun show(window: Window, onReady: () -> Unit) {
        ready = onReady
        val decor = window.decorView
        val width = decor.width
        val height = decor.height
        // Don't leave the user stuck if a device rejects the copy or never commits a frame.
        main.postDelayed({ remove() }, 2_600L)
        main.postDelayed({ proceed() }, 190L)
        if (!decor.hasWindowFocus() || width <= 0 || height <= 0) return proceed()
        val scale = minOf(1.0, kotlin.math.sqrt(1_700_000.0 / (width.toDouble() * height)))
        runCatching {
            val frame = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, frame, { result ->
                if (closed || ready == null) return@request
                if (result != PixelCopy.SUCCESS || !decor.isAttachedToWindow || !decor.hasWindowFocus()) {
                    proceed()
                } else {
                    runCatching { attach(frame) }.onFailure { remove() }
                }
            }, main)
        }.onFailure { proceed() }
    }

    private fun attach(frame: Bitmap) {
        val backgroundColor = service.getColor(R.color.opal_bg)
        val card = ImageView(service).apply {
            setImageBitmap(frame)
            scaleType = ImageView.ScaleType.FIT_XY
            background = GradientDrawable().apply {
                setColor(backgroundColor)
                cornerRadius = 30f * resources.displayMetrics.density
            }
            clipToOutline = true
        }
        val view = FrameLayout(service).apply {
            // Only the card moves. The solid background must hide both WeChat windows.
            setBackgroundColor(backgroundColor)
            addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            // Discard repeat taps while the underlying app is hidden. A non-focusable
            // window still leaves the system Back action and focused page with WeChat.
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            windowAnimations = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
        }
        layer = view
        view.doOnPreDraw {
            if (closed) return@doOnPreDraw
            // Start moving immediately. Never delay Back or Home to finish the animation.
            card.animate().scaleX(.66f).scaleY(.66f).translationY(view.height * .085f)
                .alpha(.48f).setInterpolator(DecelerateInterpolator(1.4f)).setDuration(1_480L).start()
            if (it.isHardwareAccelerated) it.viewTreeObserver.registerFrameCommitCallback { frameReady() }
            else it.postOnAnimation { frameReady() }
        }
        requireNotNull(manager).addView(view, params)
    }

    private fun frameReady() {
        if (closed) return
        firstFrameMs = SystemClock.uptimeMillis() - started
        proceed()
    }

    private fun proceed() {
        val callback = ready ?: return
        ready = null
        callback()
    }

    /** Fade only after two consistent launcher samples. Never wait for the card to finish. */
    fun revealDesktop(launcherFocused: () -> Boolean) {
        if (closed || layer == null) return remove()
        main.postDelayed({ remove() }, 650L)
        val poll = object : Runnable {
            private var confirmed = false
            override fun run() {
                val view = layer ?: return
                val home = launcherFocused()
                if (home && confirmed) {
                    desktopMs = SystemClock.uptimeMillis() - started
                    view.animate().alpha(0f).setDuration(100L).withEndAction { remove() }.start()
                    return
                }
                confirmed = home
                main.postDelayed(this, if (home) 48L else 28L)
            }
        }
        main.post(poll)
    }

    fun remove() {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        layer?.let {
            it.animate().cancel()
            it.getChildAt(0)?.animate()?.cancel()
            runCatching { manager?.removeViewImmediate(it) }
            Log.d("OpalTransition", "frame=$firstFrameMs desktop=$desktopMs total=${SystemClock.uptimeMillis() - started}ms")
        }
        layer = null
        proceed()
    }
}
