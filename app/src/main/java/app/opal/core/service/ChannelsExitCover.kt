package app.opal.core.service

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.doOnPreDraw
import app.opal.R

/**
 * One user-initiated exit. PixelCopy sees only Breathe's own pause window. Never
 * capture other apps, persist a frame or allow taps to pass through to WeChat.
 * All service decisions and the deadline stay on the main thread.
 */
internal class ChannelsExitCover(private val service: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val started = SystemClock.uptimeMillis()
    private var layer: ExitLayer? = null
    private var pauseFrame: Bitmap? = null
    val ticket = java.util.UUID.randomUUID().toString()
    private var firstFrameMs = -1L
    private var desktopMs = -1L
    private var ready: (() -> Unit)? = null
    private var closed = false
    val isShowing: Boolean get() = !closed && layer != null && firstFrameMs >= 0L

    fun show(window: Window, onReady: () -> Unit) {
        ready = onReady
        val decor = window.decorView
        val width = decor.width
        val height = decor.height
        main.postDelayed({ remove() }, 2_800L)
        // Do not let a late frame appear on top of a desktop already in use.
        main.postDelayed({ if (ready != null) remove() }, 210L)
        if (!decor.hasWindowFocus() || width <= 0 || height <= 0) return remove()
        val scale = minOf(1.0, kotlin.math.sqrt(1_800_000.0 / (width.toDouble() * height)))
        runCatching {
            val frame = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, frame, { result ->
                if (closed) return@request
                if (result != PixelCopy.SUCCESS || !decor.isAttachedToWindow || !decor.hasWindowFocus()) {
                    remove()
                    return@request
                }
                runCatching {
                    pauseFrame = frame
                    val renderer = ExitLayer(service, main, ::frameReady, ::remove)
                    layer = renderer
                    renderer.show(frame)
                }.onFailure { remove() }
            }, main)
        }.onFailure { remove() }
    }

    private fun frameReady() {
        if (closed || ready == null) return
        firstFrameMs = SystemClock.uptimeMillis() - started
        proceed()
    }

    private fun proceed() {
        val callback = ready ?: return
        ready = null
        callback()
    }

    /** The new Activity owns its own views, sharing just the immutable Breathe pixels. */
    fun handoffView(context: Context): View? {
        val frame = pauseFrame ?: return null
        val content = FrameLayout(context)
        content.setBackgroundColor(context.getColor(R.color.opal_bg))
        val card = pauseCard(context, frame)
        content.addView(card, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        content.doOnPreDraw {
            val motion = ChannelsExitMotion.frame(SystemClock.uptimeMillis() - started - firstFrameMs, null)
            card.scaleX = motion.scale
            card.scaleY = motion.scale
            card.translationY = content.height * motion.drop
        }
        return content
    }

    fun cardReady() {
        desktopMs = SystemClock.uptimeMillis() - started
        Log.d("OpalTransition", "handoff=${desktopMs}ms")
    }

    /** Fallback only if the system refuses the handoff activity. */
    fun revealDesktop(launcherFocused: () -> Boolean) {
        if (closed || layer == null) return remove()
        val requested = SystemClock.uptimeMillis()
        val arrival = DesktopArrival(requested)
        val poll = object : Runnable {
            override fun run() {
                if (closed) return
                val home = launcherFocused()
                val now = SystemClock.uptimeMillis()
                if (arrival.ready(now, home) || now - requested >= 1_300L) {
                    desktopMs = if (home) now - started else -1L
                    // Never cut a fade short just because an earlier timeout expired.
                    layer?.reveal()
                    return
                }
                main.postDelayed(this, 24L)
            }
        }
        main.post(poll)
    }

    fun remove() {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        layer?.let {
            it.close()
            Log.d("OpalTransition", "frame=$firstFrameMs release=$desktopMs total=${SystemClock.uptimeMillis() - started}ms")
        }
        layer = null
        pauseFrame = null
        proceed()
    }
}

private fun pauseCard(context: Context, frame: Bitmap) = ImageView(context).apply {
    setImageBitmap(frame)
    scaleType = ImageView.ScaleType.FIT_XY
    background = GradientDrawable().apply {
        setColor(context.getColor(R.color.opal_bg))
        cornerRadius = 32f * resources.displayMetrics.density
    }
    clipToOutline = true
}

/**
 * Owns a separate window with its own Looper, including creation and teardown.
 * Synchronous accessibility IPC on the service thread cannot block its frame clock.
 * Only the bitmap of Breathe's own window crosses threads, never an Activity view.
 */
private class ExitLayer(
    private val service: AccessibilityService,
    private val main: Handler,
    private val ready: () -> Unit,
    private val done: () -> Unit
) : Choreographer.FrameCallback {
    private val manager = requireNotNull(service.getSystemService(WindowManager::class.java))
    private val thread = HandlerThread("BreatheExit").apply { start() }
    private val render = Handler(thread.looper)
    private var root: FrameLayout? = null
    private lateinit var backdrop: View
    private lateinit var card: ImageView
    private var startNs = 0L
    private var revealNs = 0L
    private var revealing = false
    private var lastNs = 0L
    private var maxGapNs = 0L
    private var frames = 0
    private var gaps = 0
    private val animated = ValueAnimator.areAnimatorsEnabled()

    fun show(frame: Bitmap) {
        render.post {
            runCatching { attach(frame) }.onFailure { main.post(done) }
        }
    }

    private fun attach(frame: Bitmap) {
        val color = service.getColor(R.color.opal_bg)
        backdrop = View(service).apply { setBackgroundColor(color) }
        card = pauseCard(service, frame)
        val full = WindowManager.LayoutParams.MATCH_PARENT
        val view = FrameLayout(service).apply {
            addView(backdrop, full, full)
            addView(card, full, full)
            isClickable = true
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val params = WindowManager.LayoutParams(
            full, full, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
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
        root = view
        view.doOnPreDraw {
            if (it.isHardwareAccelerated) {
                it.viewTreeObserver.registerFrameCommitCallback { main.post(ready) }
            } else it.postOnAnimation { main.post(ready) }
            if (animated) Choreographer.getInstance().postFrameCallback(this)
        }
        manager.addView(view, params)
    }

    fun reveal() {
        render.post {
            revealing = true
            if (!animated) main.post(done)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        val view = root ?: return
        if (startNs == 0L) startNs = frameTimeNanos
        if (revealing && revealNs == 0L) revealNs = frameTimeNanos
        if (lastNs != 0L) {
            val gap = frameTimeNanos - lastNs
            maxGapNs = maxOf(maxGapNs, gap)
            if (gap > 24_000_000L) gaps++
        }
        lastNs = frameTimeNanos
        frames++
        val motion = ChannelsExitMotion.frame(
            (frameTimeNanos - startNs) / 1_000_000L,
            if (revealing) (frameTimeNanos - revealNs) / 1_000_000L else null
        )
        card.scaleX = motion.scale
        card.scaleY = motion.scale
        card.translationY = view.height * motion.drop
        card.alpha = motion.cardAlpha
        backdrop.alpha = motion.backdropAlpha
        if (!motion.finished) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            // The window must submit its transparent final frame before removal.
            if (view.isHardwareAccelerated) {
                view.viewTreeObserver.registerFrameCommitCallback { main.post(done) }
                view.invalidate()
            } else view.postOnAnimation { main.post(done) }
            render.postDelayed({ main.post(done) }, 80L)
        }
    }

    fun close() {
        render.post {
            Choreographer.getInstance().removeFrameCallback(this)
            root?.let { runCatching { manager.removeViewImmediate(it) } }
            root = null
            Log.d("OpalTransition", "frames=$frames maxGap=${maxGapNs / 1_000_000L}ms gaps24=$gaps")
            thread.quitSafely()
        }
    }
}
