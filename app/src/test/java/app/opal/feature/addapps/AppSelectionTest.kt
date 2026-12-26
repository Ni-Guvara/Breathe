package app.opal.feature.addapps

import app.opal.core.data.InstalledApp
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.WECHAT_PACKAGE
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

    @Test
    fun eachPendingPackageGetsItsOwnDraftAndKeepsTheSavedPausePolicy() {
        val installed = listOf("a", "b", "c", "d").associateWith { InstalledApp(it, "Same label") }
        val route = Prelude(PreludeMode.REDIRECT, target = "b")
        val note = Prelude(PreludeMode.MESSAGE, message = "Read one page")
        val batch = pendingApps(
            listOf("d", "a", "stale", "b", "a", "c"), installed, setOf("c"),
            mapOf("a" to route, "b" to note, "stale" to note), FrictionMode.WAIT_10S
        )
        assertEquals(listOf("d", "a", "b"), batch.map { it.packageName })
        assertEquals(listOf(Prelude(), route, note), batch.map { it.prelude })
        assertTrue(batch.all { it.friction == FrictionMode.WAIT_10S })
    }

    @Test
    fun searchForChannelsFindsWeChatAsASourceOnly() {
        assertTrue(matchesProtection("  视频号 ", "WeChat", WECHAT_PACKAGE))
        assertTrue(matchesProtection("微信视频号", "微信", WECHAT_PACKAGE))
        assertFalse(matchesProtection("视频号", "微信读书", "com.tencent.weread"))
        assertFalse(matchesApp("视频号", "微信", WECHAT_PACKAGE))
    }

    @Test
    fun newWeChatDefaultsToChannelsWithoutChangingOtherSelectionsOrExistingRules() {
        val other = "com.tencent.mm.example"
        val apps = listOf(WECHAT_PACKAGE, other).associateWith { InstalledApp(it, "微信") }
        val route = Prelude(PreludeMode.REDIRECT, target = other)
        val new = pendingApps(apps.keys.toList(), apps, emptySet(),
            mapOf(WECHAT_PACKAGE to route), FrictionMode.WAIT_10S)
        assertEquals(listOf(true, false), new.map { it.channelsOnly })
        assertEquals(route, new.first().prelude)
        assertEquals("微信视频号", new.first().protectionLabel)
        val existing = ManagedApp(WECHAT_PACKAGE, "微信")
        assertFalse(existing.channelsOnly)
        assertEquals(listOf(other), pendingApps(apps.keys.toList(), apps, setOf(WECHAT_PACKAGE),
            emptyMap(), FrictionMode.BREATHING).map { it.packageName })
    }

    @Test
    fun wholeWeChatChoiceIsIndependentOfTheMessage() {
        val apps = mapOf(WECHAT_PACKAGE to InstalledApp(WECHAT_PACKAGE, "微信"))
        val note = Prelude(PreludeMode.MESSAGE, message = "暂停一下")
        val selected = pendingApps(listOf(WECHAT_PACKAGE), apps, emptySet(), mapOf(WECHAT_PACKAGE to note),
            FrictionMode.WRITE_REASON, weChatChannelsOnly = false).single()
        assertFalse(selected.channelsOnly)
        assertEquals("微信", selected.protectionLabel)
        assertEquals(note, selected.prelude)
        assertEquals(FrictionMode.WRITE_REASON, selected.friction)
    }

    @Test
    fun choicesPreventLoopsAcrossPendingAndPreviouslySavedApps() {
        val installed = listOf("a", "b", "c", "d").associateWith { InstalledApp(it, it) }
        val saved = ManagedApp("a", "a", prelude = Prelude(PreludeMode.REDIRECT, target = "b"))
        val batch = pendingApps(
            listOf("b", "c"), installed, setOf("a"),
            mapOf("b" to Prelude(PreludeMode.REDIRECT, target = "c")), FrictionMode.BREATHING
        )
        val allowed = redirectChoices("c", installed.values.toList(), listOf(saved) + batch)
        assertEquals(listOf("d"), allowed.map { it.packageName })
        val cancelled = redirectChoices("c", installed.values.toList(), listOf(saved))
        assertEquals(listOf("a", "b", "d"), cancelled.map { it.packageName })
    }

    @Test
    fun reselectingRestoresTheDraftWithoutAddingUnselectedRules() {
        val installed = listOf("a", "b", "c").associateWith { InstalledApp(it, it) }
        val note = Prelude(PreludeMode.MESSAGE, message = "See you later")
        val route = Prelude(PreludeMode.REDIRECT, target = "c")
        val drafts = mapOf("a" to note, "b" to route)
        val reduced = toggleSelection(listOf("a", "b"), "a")
        val first = pendingApps(reduced, installed, emptySet(), drafts, FrictionMode.BREATHING)
        assertEquals(listOf(route), first.map { it.prelude })
        assertTrue(canRestoreDraft("a", note, installed.keys, first))
        val restored = pendingApps(toggleSelection(reduced, "a"), installed, emptySet(), drafts, FrictionMode.BREATHING)
        assertEquals(listOf(route, note), restored.map { it.prelude })
        assertTrue(canRestoreDraft("b", route, installed.keys, restored))
    }

    @Test
    fun deactivatedDraftCannotRejoinAnExistingChainOrReopenAnUninstalledTarget() {
        val route = Prelude(PreludeMode.REDIRECT, target = "b")
        val apps = setOf("a", "b", "c")
        val managed = ManagedApp("b", "B", prelude = Prelude(PreludeMode.REDIRECT, target = "c"))
        val pending = ManagedApp("c", "C", prelude = Prelude(PreludeMode.REDIRECT, target = "a"))
        assertFalse(canRestoreDraft("a", route, apps, listOf(managed, pending)))
        assertFalse(canRestoreDraft("a", route, apps - "b", emptyList()))
        assertTrue(canRestoreDraft("a", route, apps, listOf(managed)))
        assertTrue(canRestoreDraft("a", null, apps, listOf(managed, pending)))
    }
}
