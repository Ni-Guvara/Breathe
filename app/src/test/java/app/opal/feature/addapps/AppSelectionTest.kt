package app.opal.feature.addapps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSelectionTest {

    @Test
    fun matchesAppTrimsAndIgnoresEnglishCaseInLabelOrPackage() {
        assertTrue(matchesApp("  CaMeRa ", "Camera", "com.opal.camera"))
        assertTrue(matchesApp("CAMERA", "Camera", "com.opal.camera"))
        assertTrue(matchesApp("  OPAL.cam ", "Camera", "com.opal.camera"))
        assertFalse(matchesApp("  video  ", "Camera", "com.opal.camera"))
    }

    @Test
    fun matchesAppBlankQueryMatchesEverythingAndNoResultReturnsFalse() {
        assertTrue(matchesApp("", "Camera", "com.opal.camera"))
        assertTrue(matchesApp("   ", "Camera", "com.opal.camera"))

        val candidates = listOf(
            "Camera" to "com.opal.camera",
            "Chat" to "com.opal.chat"
        )
        val results = candidates.filter { matchesApp("  gallery ", it.first, it.second) }
        assertTrue(results.isEmpty())
        assertFalse(matchesApp("gallery", "Camera", "com.opal.camera"))
    }

    @Test
    fun selectionSurvivesSearchChangesAndCanBeCancelled() {
        val candidates = listOf(
            "Camera" to "com.opal.camera",
            "Chat" to "com.opal.chat",
            "Photos" to "com.opal.photos"
        )
        val installed = setOf("com.opal.camera", "com.opal.chat", "com.opal.photos")

        var selected = emptyList<String>()

        val cameraResults = candidates
            .filter { matchesApp("ca", it.first, it.second) }
            .map { it.second }
        assertEquals(listOf("com.opal.camera"), cameraResults)
        selected = toggleSelection(selected, cameraResults.single())

        val chatResults = candidates
            .filter { matchesApp("chat", it.first, it.second) }
            .map { it.second }
        assertEquals(listOf("com.opal.chat"), chatResults)

        selected = toggleSelection(selected, chatResults.single())
        assertEquals(
            listOf("com.opal.camera", "com.opal.chat"),
            selected
        )
        assertEquals(
            listOf("com.opal.camera", "com.opal.chat"),
            pendingPackages(selected, installed, emptySet())
        )

        val afterCancel = toggleSelection(selected, "com.opal.camera")
        assertFalse("com.opal.camera" in afterCancel)
        assertEquals(listOf("com.opal.chat"), afterCancel)
        assertEquals(
            listOf("com.opal.chat"),
            pendingPackages(afterCancel, installed, emptySet())
        )
    }

    @Test
    fun pendingPackagesKeepsOrderDeduplicatesAndSkipsUnavailableApps() {
        val selected = listOf(
            "pkg.beta",
            "pkg.missing",
            "pkg.alpha",
            "pkg.managed",
            "pkg.beta",
            "pkg.gamma"
        )
        val installed = setOf("pkg.beta", "pkg.alpha", "pkg.managed", "pkg.gamma")
        val managed = setOf("pkg.managed")

        assertEquals(
            listOf("pkg.beta", "pkg.alpha", "pkg.gamma"),
            pendingPackages(selected, installed, managed)
        )
    }

    @Test
    fun toggleSelectionIsImmutableOrderedAndSupportsReselection() {
        val original = listOf("pkg.beta", "pkg.alpha")

        val added = toggleSelection(original, "pkg.gamma")
        assertEquals(listOf("pkg.beta", "pkg.alpha", "pkg.gamma"), added)
        assertEquals(listOf("pkg.beta", "pkg.alpha"), original)

        val removed = toggleSelection(added, "pkg.alpha")
        assertEquals(listOf("pkg.beta", "pkg.gamma"), removed)

        val reselected = toggleSelection(removed, "pkg.alpha")
        assertEquals(listOf("pkg.beta", "pkg.gamma", "pkg.alpha"), reselected)
        assertEquals(
            listOf("pkg.beta", "pkg.gamma", "pkg.alpha"),
            pendingPackages(
                reselected,
                setOf("pkg.beta", "pkg.alpha", "pkg.gamma"),
                emptySet()
            )
        )
    }

    @Test
    fun duplicateInputsAreRemovedAndExistingSelectionRemovesAllCopies() {
        val duplicated = listOf("pkg.alpha", "pkg.beta", "pkg.alpha")

        assertEquals(
            listOf("pkg.alpha", "pkg.beta", "pkg.gamma"),
            toggleSelection(duplicated, "pkg.gamma")
        )
        assertEquals(
            listOf("pkg.beta"),
            toggleSelection(duplicated, "pkg.alpha")
        )
        assertEquals(
            listOf("pkg.alpha", "pkg.beta"),
            pendingPackages(
                duplicated,
                setOf("pkg.alpha", "pkg.beta"),
                emptySet()
            )
        )
    }
}
