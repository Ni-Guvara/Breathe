package app.opal.feature.intervention

import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

internal const val BREATH_MS = 12_000
internal const val INHALE_MS = BREATH_MS / 2
internal const val MIN_SECONDS = 60
internal const val MAX_SECONDS = 300
internal const val STEP_SECONDS = 30

/** The ring, quick picks, accessibility adjustment and final alarm all use whole seconds. */
internal fun snapSeconds(seconds: Float): Int =
    (seconds.coerceIn(MIN_SECONDS.toFloat(), MAX_SECONDS.toFloat()) / STEP_SECONDS)
        .roundToInt() * STEP_SECONDS

internal fun secondsAt(dx: Float, dy: Float, radius: Float, previous: Int): Int {
    if (radius <= 0 || hypot(dx, dy) < radius * 0.55f) return previous
    val fromTop = (Math.toDegrees(atan2(dy, dx).toDouble()) + 450.0) % 360.0
    // Draw and read the same five-minute arc. Keep the upper endpoint at the 12 o'clock seam.
    if (fromTop < 18 && previous >= MAX_SECONDS - STEP_SECONDS) return MAX_SECONDS
    return snapSeconds((fromTop / 360.0).toFloat() * MAX_SECONDS)
}

internal fun durationLabel(seconds: Int): String =
    if (seconds % 60 == 0) "${seconds / 60} 分钟" else "${seconds / 60} 分 ${seconds % 60} 秒"

internal fun remainingSeconds(elapsedMs: Float, totalMs: Int, breathing: Boolean): Int {
    val end = if (breathing && elapsedMs < INHALE_MS) INHALE_MS else totalMs
    return ceil((end - elapsedMs).coerceAtLeast(0f) / 1000f).toInt()
}

// Count visible character clusters, not UTF-16 units or whitespace.
internal fun missingReasonCharacters(value: String): Int {
    val chars = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT)
    chars.setText(value)
    var missing = 2
    var start = chars.first()
    while (missing > 0) {
        val end = chars.next()
        if (end == java.text.BreakIterator.DONE) break
        val point = value.codePointAt(start)
        if (!Character.isSpaceChar(point) && !Character.isWhitespace(point) &&
            !Character.isISOControl(point) && Character.getType(point) != Character.FORMAT.toInt()) {
            missing--
        }
        start = end
    }
    return missing
}
