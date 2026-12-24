package app.opal.feature.intervention

import app.opal.core.model.*
import app.opal.core.data.withPrelude
import org.junit.Assert.assertEquals
import org.junit.Test

class BeforePauseTest {
    private val switch = Prelude(PreludeMode.REDIRECT, target = "example.reader")
    private val source = ManagedApp("example.video", "Video", prelude = switch)

    @Test fun offerOnNewAndExpiredPausesButNeverOnHardBlocksOrLaterSteps() {
        for (kind in BlockKind.entries) {
            val expected = when (kind) {
                BlockKind.INTERVENTION, BlockKind.RE_INTERVENTION_SHIELD -> switch
                else -> Prelude()
            }
            assertEquals(expected, preludeForPause(source, kind, 0))
            assertEquals(Prelude(), preludeForPause(source, kind, 1))
        }
    }

    @Test fun messageDoesNotChangeTheOriginalGate() {
        val note = Prelude(PreludeMode.MESSAGE)
        for (mode in FrictionMode.entries) {
            val app = source.copy(prelude = note, friction = mode)
            assertEquals(note, preludeForPause(app, BlockKind.INTERVENTION, 0))
            assertEquals(note, preludeForPause(app, BlockKind.RE_INTERVENTION_SHIELD, 0))
            assertEquals(Prelude(), preludeForPause(app, BlockKind.RE_INTERVENTION_SHIELD, 1))
            assertEquals(mode, app.friction)
        }
    }

    @Test fun editingWhileTheTimerRunsTakesEffectWhenItExpires() {
        val note = Prelude(PreludeMode.MESSAGE, message = "先去倒杯水")
        val timer = mapOf(source.packageName to 42L)
        val original = app.opal.core.data.OpalState(apps = listOf(source), reInterventionAt = timer)
        val edited = original.withPrelude(source.packageName, note)
        assertEquals(timer, edited.reInterventionAt)
        for (kind in BlockKind.entries) {
            val expected = if (kind == BlockKind.INTERVENTION || kind == BlockKind.RE_INTERVENTION_SHIELD)
                note else Prelude()
            assertEquals(expected, preludeForPause(edited.apps.single(), kind, 0))
        }
        val restored = edited.withPrelude(source.packageName, switch)
        assertEquals(switch, preludeForPause(restored.apps.single(), BlockKind.RE_INTERVENTION_SHIELD, 0))
        assertEquals(Prelude(), preludeForPause(null, BlockKind.RE_INTERVENTION_SHIELD, 0))
        assertEquals(Prelude(), preludeForPause(source.copy(enabled = false), BlockKind.RE_INTERVENTION_SHIELD, 0))
    }

    @Test fun missingDisabledOrDefaultRulesStayOnTheExistingPath() {
        for (app in listOf(null, source.copy(enabled = false), source.copy(prelude = Prelude()))) {
            assertEquals(Prelude(), preludeForPause(app, BlockKind.INTERVENTION, 0))
        }
    }
}
