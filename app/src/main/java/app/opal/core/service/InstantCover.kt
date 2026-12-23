package app.opal.core.service

import app.opal.R
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shown the instant a decision is made, before the pause Activity exists.
 *
 * It is not a plain black rectangle: it draws the same top block as the pause screen (icon /
 * name / “停一下”), so when the Activity finally draws there is nothing to “jump”. That
 * hides the 200–500ms an OEM needs to start an activity (MIUI is slow here).
 *
 * The whole window is dimmed with FLAG_DIM_BEHIND because MIUI caps overlay window alpha at 0.8.
 */
object InstantCover {

    private const val TAG = "OpalCover"
    private var view: View? = null
    private var windowManager: WindowManager? = null

    fun show(context: Context, packageName: String? = null, label: String? = null) {
        if (view != null) return
        if (!Settings.canDrawOverlays(context)) return
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val cover = buildView(context, packageName, label)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            dimAmount = 1f
        }
        runCatching {
            wm.addView(cover, lp)
            view = cover
            windowManager = wm
            Log.d(TAG, "shown at ${android.os.SystemClock.uptimeMillis()}")
        }
    }

    fun hide() {
        val v = view ?: return
        Log.d(TAG, "hidden at ${android.os.SystemClock.uptimeMillis()}")
        runCatching { windowManager?.removeView(v) }
        view = null
        windowManager = null
    }

    // ---- fake first frame -------------------------------------------------------------

    private fun buildView(context: Context, packageName: String?, label: String?): View {
        val density = context.resources.displayMetrics.density
        val root = FrameLayout(context).apply {
            setBackgroundColor(context.getColor(R.color.opal_bg))
        }

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        if (packageName != null) {
            val icon = loadIcon(context, packageName)
            if (icon != null) {
                val size = (64 * density).toInt()
                val radius = 21 * density
                val image = ImageView(context).apply {
                    setImageDrawable(icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProviderShape(radius) {}
                }
                column.addView(
                    image,
                    LinearLayout.LayoutParams(size, size)
                )
                column.addView(spacer(context, 15))
            }
            column.addView(
                text(context, label ?: packageName, 21f, context.getColor(R.color.opal_text), Typeface.NORMAL),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            column.addView(spacer(context, 5))
            column.addView(text(context, "停一下", 12f, context.getColor(R.color.opal_accent), Typeface.NORMAL))
        }

        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            // the overlay window already starts below the status bar, so only the 36dp offset
            topMargin = (36 * density).toInt()
        }
        root.addView(column, params)
        return root
    }

    private fun text(context: Context, value: String, sizeSp: Float, color: Int, style: Int): TextView =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Typeface.create("sans-serif", style)
            includeFontPadding = false
        }

    private fun spacer(context: Context, dp: Int): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(1, (dp * context.resources.displayMetrics.density).toInt())
        }

    private fun loadIcon(context: Context, packageName: String) = runCatching {
        context.packageManager.getApplicationIcon(packageName)
    }.getOrNull()

    private open class ViewOutlineProviderShape(private val radius: Float) : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
    }
}
