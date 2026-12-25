package app.opal.feature.permissions

import app.opal.core.service.AccessRoute
import app.opal.core.service.chooseAccessRoute
import org.junit.Assert.*
import org.junit.Test

class AccessGuideTest {
    @Test fun onlyLaunchAccessibleDetailOnce() {
        val requests = mutableListOf<AccessRoute>()
        assertEquals(AccessRoute.DETAIL, chooseAccessRoute(true) { requests.add(it) })
        assertEquals(listOf(AccessRoute.DETAIL), requests)
    }

    @Test fun signatureProtectedOrManualListBypassesDetail() {
        val requests = mutableListOf<AccessRoute>()
        assertEquals(AccessRoute.HIGHLIGHT, chooseAccessRoute(false) { requests.add(it) })
        assertEquals(listOf(AccessRoute.HIGHLIGHT), requests)
    }

    @Test fun permissionChangeOrRejectedExtrasStillOpenPlainList() {
        val requests = mutableListOf<AccessRoute>()
        val opened = chooseAccessRoute(true) {
            requests += it
            when (it) {
                AccessRoute.DETAIL -> throw SecurityException()
                AccessRoute.HIGHLIGHT -> throw IllegalArgumentException()
                else -> true
            }
        }
        assertEquals(AccessRoute.LIST, opened)
        assertEquals(listOf(AccessRoute.DETAIL, AccessRoute.HIGHLIGHT, AccessRoute.LIST), requests)
    }

    @Test fun noMatchingListFallsBackToSettingsAndNeverLoops() {
        assertEquals(AccessRoute.SETTINGS, chooseAccessRoute(false) { it == AccessRoute.SETTINGS })
        val attempts = mutableListOf<AccessRoute>()
        assertNull(chooseAccessRoute(true) { attempts += it; throw SecurityException() })
        assertEquals(AccessRoute.entries, attempts)
    }

    @Test fun versionAndDeviceSelectRelevantListHints() {
        val current = AccessGuide.forDevice("Redmi", "Xiaomi", "OS4", 37)
        assertEquals("通用 · 已下载的应用", current.list)
        assertEquals("在「通用」页向上滑", current.scrollHint)
        assertNotEquals(current.list, AccessGuide.forDevice("xiaomi", "", "MIUI", 29).list)
        assertEquals("三星", AccessGuide.forDevice("samsung", "", "", 34).device)
        assertEquals("荣耀", AccessGuide.forDevice("HONOR", "HUAWEI", "", 34).device)
        assertEquals("华为", AccessGuide.forDevice("HUAWEI", "", "", 29).device)
        assertEquals("Android", AccessGuide.forDevice("unknown", "unknown", "", 35).device)
    }

    @Test fun familyNamesAndHardwareAliases() {
        assertEquals("iQOO", AccessGuide.forDevice("IQOO", "vivo", "", 34).device)
        assertEquals("vivo", AccessGuide.forDevice("", "", "OriginOS 5", 35).device)
        assertEquals("OPPO", AccessGuide.forDevice("unknown", "", "ColorOS 15", 35).device)
        assertEquals("一加", AccessGuide.forDevice("oneplus", "oppo", "", 30).device)
        assertEquals("realme", AccessGuide.forDevice("realme", "OPPO", "", 35).device)
        assertEquals("小米", AccessGuide.forDevice("POCO", "", "", 33).device)
    }
}
