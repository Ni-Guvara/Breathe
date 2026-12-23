package app.opal.core.model

import app.opal.BuildConfig
import app.opal.core.data.OpalState
import app.opal.core.data.withFriction
import app.opal.core.data.withManagedApps
import app.opal.core.data.withPrelude
import app.opal.core.data.withoutApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PreludeTest {
    private fun route(source: String, target: String) =
        ManagedApp(source, source, prelude = Prelude(PreludeMode.REDIRECT, target))

    @Test fun legacyAppsDefaultToNoPreludeAndBlankNotesUseDefaultCopy() {
        assertEquals(PreludeMode.NONE, ManagedApp("a", "A").prelude.mode)
        assertEquals("不要继续！不要继续！不要继续！", Prelude(PreludeMode.MESSAGE, message = "  \n").displayMessage)
    }

    @Test fun switchingModesDropsTheOldNoteOrDestination() {
        val note = Prelude(PreludeMode.MESSAGE, "b", "  读两页书  ")
        assertEquals(Prelude(PreludeMode.MESSAGE, message = "读两页书"), note.normalized())
        assertEquals(Prelude(PreludeMode.REDIRECT, "b"), note.copy(mode = PreludeMode.REDIRECT).normalized())
        assertEquals(Prelude(), note.copy(mode = PreludeMode.NONE).normalized())
    }

    @Test fun messageLengthLimitKeepsSurrogatePairsIntact() {
        val prefix = "字".repeat(MAX_PRELUDE_MESSAGE_LENGTH - 1)
        val note = Prelude(PreludeMode.MESSAGE, message = prefix + "🌱多余")
        assertEquals(prefix, note.normalized().message)
    }

    @Test fun invalidAndSelfEndpointsAreRejected() {
        for (invalid in listOf("", " ", "a..b", "foo/bar", "app.a ", "a".repeat(256), BuildConfig.APPLICATION_ID)) {
            assertFalse(canRedirect("a", invalid, emptyList()))
            assertFalse(canRedirect(invalid, "a", emptyList()))
        }
        assertFalse(canRedirect("a", "a", emptyList()))
    }

    @Test fun forbidsClosingOrJoiningACycleEvenAcrossDisabledRules() {
        val path = listOf(route("a", "b"), route("b", "c").copy(enabled = false))
        assertFalse(canRedirect("c", "a", path))
        assertFalse(canRedirect("b", "a", path))
        assertFalse(canRedirect("d", "a", path + route("c", "a")))
    }

    @Test fun safeChainsSharedTargetsAndReplacingEdgesAreAllowed() {
        val path = listOf(route("a", "b"), route("b", "c"), ManagedApp("c", "C"))
        assertTrue(canRedirect("d", "a", path))
        assertTrue(canRedirect("d", "b", path))
        assertTrue(canRedirect("a", "c", path))
        assertTrue(canRedirect("b", "org.reader_app", path))
    }

    @Test fun damagedRoutesCannotDisableTheUnderlyingProtection() {
        val first = route("a", "b").copy(dailyLimit = 2, friction = FrictionMode.WRITE_REASON)
        val safe = route("d", "e")
        val restored = restoreApps(listOf(first, route("b", "a"), route("c", ""), safe, first))
        assertEquals(4, restored.size)
        assertEquals(first.copy(prelude = Prelude()), restored.first())
        assertTrue(restored.take(3).all { it.prelude == Prelude() })
        assertEquals(safe, restored.last())
    }

    @Test fun batchEditsValidateTheFinalGraphAsOneOperation() {
        val state = OpalState(apps = listOf(route("a", "b")))
        assertThrows(IllegalArgumentException::class.java) {
            state.withManagedApps(listOf(route("b", "c"), route("c", "a")))
        }
        assertEquals(listOf(route("a", "b")), state.apps)
        val reversed = state.withManagedApps(listOf(route("b", "a"), route("a", "c")))
        assertEquals(listOf(route("a", "c"), route("b", "a")), reversed.apps)
    }

    @Test fun staleEditorCannotCompleteACycleOrResurrectARemovedApp() {
        val state = OpalState(apps = listOf(route("a", "b"), ManagedApp("b", "B")))
        assertThrows(IllegalArgumentException::class.java) {
            state.withPrelude("b", Prelude(PreludeMode.REDIRECT, "a"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            state.withoutApp("b").withPrelude("b", Prelude(PreludeMode.MESSAGE))
        }
    }

    @Test fun independentPauseAndPreludeEditsPreserveOtherSettingsAndUsage() {
        val original = ManagedApp("a", "A", dailyLimit = 3)
        val state = OpalState(apps = listOf(original), dailyUsage = mapOf("a@2026-12-20" to 2))
        val rule = Prelude(PreludeMode.REDIRECT, "b")
        val updated = state.withPrelude("a", rule)
        assertEquals(state.copy(apps = listOf(original.copy(prelude = rule))), updated)
        assertEquals(rule, updated.withFriction(FrictionMode.WAIT_10S).apps.single().prelude)
    }
}
