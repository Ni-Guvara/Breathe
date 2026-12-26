package app.opal.core.service

/**
 * A single trajectory. While the phone changes tasks, the card eases away without
 * revealing the underlying app. The arrival of Home blends in the final flight.
 * Both speed and position are continuous at the handoff, regardless of its timing.
 */
internal object ChannelsExitMotion {
    const val FINISH_MS = 224L

    data class Frame(
        val scale: Float,
        val drop: Float,
        val cardAlpha: Float,
        val backdropAlpha: Float,
        val finished: Boolean
    )

    fun frame(elapsedMs: Long, revealMs: Long?): Frame {
        val t = elapsedMs.coerceAtLeast(0L).toFloat()
        // Complete most of the retreat in the first 200 ms. The short tail keeps
        // the card moving until Android can take it without a second easing start.
        val remaining = 140f / (t + 140f)
        val retreat = .9f * (1f - remaining * remaining * remaining) + .1f * (t / (t + 550f))
        val progress = ((revealMs ?: 0L).toFloat() / FINISH_MS).coerceIn(0f, 1f)
        val flight = smooth(progress)
        val scale = 1f - .34f * retreat
        val drop = .095f * retreat
        return Frame(
            scale = scale + (.115f - scale) * flight,
            drop = drop + (.34f - drop) * flight,
            cardAlpha = 1f - smooth((progress - .22f) / .78f),
            backdropAlpha = 1f - smooth(progress / .91f),
            finished = progress >= 1f
        )
    }

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** Require a sustained launcher focus. A single transient launcher sample is insufficient. */
internal class DesktopArrival(private val requestedAt: Long) {
    private var focusedAt: Long? = null

    fun ready(now: Long, home: Boolean): Boolean {
        if (!home) {
            focusedAt = null
            return false
        }
        val since = focusedAt ?: now.also { focusedAt = it }
        // Launcher focus can lead the end of the system task animation by many frames.
        // Without an OS stop signal, keep a bounded guard for the compositor instead.
        return now - since >= 48L && now - requestedAt >= 1_080L
    }
}
