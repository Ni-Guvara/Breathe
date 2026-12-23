package app.opal.feature.intervention

import app.opal.core.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

class BeforePauseTest {
    private val switch = Prelude(PreludeMode.REDIRECT, target = "example.reader")
    private val source = ManagedApp("example.video", "Video", prelude = switch)

    @Test fun onlyOfferOnFirstOpen() {
        for (kind in BlockKind.entries) {
            val expected = if (kind == BlockKind.INTERVENTION) switch else Prelude()
            assertEquals(expected, preludeForPause(source, kind, 0))
            assertEquals(Prelude(), preludeForPause(source, kind, 1))
        }
    }

    @Test fun messageDoesNotChangeTheOriginalGate() {
        val note = Prelude(PreludeMode.MESSAGE)
        for (mode in FrictionMode.entries) {
            val app = source.copy(prelude = note, friction = mode)
            assertEquals(note, preludeForPause(app, BlockKind.INTERVENTION, 0))
            assertEquals(Prelude(), preludeForPause(app, BlockKind.RE_INTERVENTION_SHIELD, 0))
            assertEquals(mode, app.friction)
        }
    }

    @Test fun missingDisabledOrDefaultRulesStayOnTheExistingPath() {
        for (app in listOf(null, source.copy(enabled = false), source.copy(prelude = Prelude()))) {
            assertEquals(Prelude(), preludeForPause(app, BlockKind.INTERVENTION, 0))
        }
    }
}
