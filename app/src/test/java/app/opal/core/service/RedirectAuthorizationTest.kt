package app.opal.core.service

import app.opal.core.data.OpalState
import app.opal.core.model.BlockKind
import app.opal.core.model.ManagedApp
import app.opal.core.model.OpenAttempt
import app.opal.core.model.OpenOutcome
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectAuthorizationTest {
    private val source = ManagedApp("a", "A", prelude = Prelude(PreludeMode.REDIRECT, "b"))
    private val pause = OpenAttempt(
        id = 42L, packageName = "a", startedAt = 1L,
        blockKind = BlockKind.INTERVENTION, outcome = OpenOutcome.PAUSE_SHOWN
    )
    private val state = OpalState(apps = listOf(source), attempts = listOf(pause))

    @Test fun requiresAMatchingSourceTargetAndPause() {
        assertTrue(state.authorizesRedirect("a", "b", 42L))
        assertFalse(state.authorizesRedirect("a", "c", 42L))
        assertFalse(state.authorizesRedirect("a", "b", 43L))
        val unrelated = state.copy(attempts = listOf(pause.copy(packageName = "c")))
        assertFalse(unrelated.authorizesRedirect("a", "b", 42L))
    }

    @Test fun anExistingScreenCannotOverrideChangesToItsRule() {
        for (changed in listOf(source.copy(enabled = false), source.copy(prelude = Prelude()))) {
            assertFalse(state.copy(apps = listOf(changed)).authorizesRedirect("a", "b", 42L))
        }
        val cycle = ManagedApp("b", "B", prelude = Prelude(PreludeMode.REDIRECT, "a"))
        assertFalse(state.copy(apps = listOf(source, cycle)).authorizesRedirect("a", "b", 42L))
    }

    @Test fun anExpiredWindowCanRedirectOnlyWithAnUndecidedMatchingRequest() {
        val expired = pause.copy(blockKind = BlockKind.RE_INTERVENTION_SHIELD)
        val repeated = state.copy(attempts = listOf(expired))
        assertTrue(repeated.authorizesRedirect("a", "b", 42L))
        assertFalse(repeated.authorizesRedirect("a", "c", 42L))
        assertFalse(repeated.authorizesRedirect("a", "b", 43L))
        for (outcome in OpenOutcome.entries.filterNot { it == OpenOutcome.PAUSE_SHOWN }) {
            val decided = state.copy(attempts = listOf(expired.copy(outcome = outcome)))
            assertFalse(decided.authorizesRedirect("a", "b", 42L))
        }
    }

    @Test fun hardBlocksAndNonPauseEventsCannotRedirect() {
        assertFalse(state.copy(attempts = listOf(pause.copy(blockKind = null))).authorizesRedirect("a", "b", 42L))
        for (kind in BlockKind.entries.filterNot {
            it == BlockKind.INTERVENTION || it == BlockKind.RE_INTERVENTION_SHIELD
        }) {
            val blocked = state.copy(attempts = listOf(pause.copy(blockKind = kind)))
            assertFalse(blocked.authorizesRedirect("a", "b", 42L))
        }
    }

    @Test fun onceDecidedTheSameRequestCannotBeReused() {
        for (outcome in listOf(OpenOutcome.CONTINUED, OpenOutcome.DISMISSED)) {
            val decided = state.copy(attempts = listOf(pause.copy(outcome = outcome)))
            assertFalse(decided.authorizesRedirect("a", "b", 42L))
        }
    }
}
