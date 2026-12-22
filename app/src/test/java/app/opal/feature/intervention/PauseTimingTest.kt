package app.opal.feature.intervention

import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTimingTest {
    @Test fun breathResetsAtExhaleAndOnlyEndsAfterTwelveSeconds() {
        assertEquals(6, remainingSeconds(0f, BREATH_MS, true))
        assertEquals(1, remainingSeconds(5999f, BREATH_MS, true))
        assertEquals(6, remainingSeconds(6000f, BREATH_MS, true))
        assertEquals(1, remainingSeconds(11999f, BREATH_MS, true))
        assertEquals(0, remainingSeconds(12000f, BREATH_MS, true))
        assertEquals(4, remainingSeconds(6000f, 10000, false))
    }

    @Test fun alarmAndLabelUseTheSameSnappedSeconds() {
        assertEquals(60, snapSeconds(0f))
        assertEquals(90, snapSeconds(100f))
        assertEquals(300, snapSeconds(333f))
        assertEquals("1 分 30 秒", durationLabel(90))
        assertEquals("3 分钟", durationLabel(180))
        for (seconds in 0..360) assertEquals(0, snapSeconds(seconds.toFloat()) % 30)
    }

    @Test fun touchUsesTheDrawnArcAndIgnoresCenter() {
        assertEquals(180, secondsAt(0f, 0f, 100f, 180))
        assertEquals(90, secondsAt(100f, 0f, 100f, 180))
        assertEquals(150, secondsAt(0f, 100f, 100f, 180))
        assertEquals(300, secondsAt(1f, -100f, 100f, 300))
        assertEquals(60, secondsAt(1f, -100f, 100f, 60))
    }
}
