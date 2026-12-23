package app.opal.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceSettingsTest {
    @Test fun brandIdentifiesSubBrandsEvenWhenManufacturerIsShared() {
        assertEquals(BackgroundProfile.IQOO, BackgroundProfile.detect("iQOO", "vivo", "OriginOS"))
        assertEquals(BackgroundProfile.ONEPLUS, BackgroundProfile.detect(" OnePlus ", "OPPO", "ColorOS"))
        assertEquals(BackgroundProfile.REALME, BackgroundProfile.detect("realme", "OPPO", ""))
    }

    @Test fun manufacturerAndSystemNameAreFallbacks() {
        assertEquals(BackgroundProfile.VIVO, BackgroundProfile.detect("generic", "VIVO", ""))
        assertEquals(BackgroundProfile.OPPO, BackgroundProfile.detect("OPPO", "", ""))
        assertEquals(BackgroundProfile.OPPO, BackgroundProfile.detect("", "", "ColorOS 15"))
        assertEquals(BackgroundProfile.VIVO, BackgroundProfile.detect("", "", "Funtouch OS"))
        assertEquals(BackgroundProfile.VIVO, BackgroundProfile.detect("", "", "OriginOS 5"))
    }

    @Test fun xiaomiFamilyAndUnknownDevicesUseAppropriateHints() {
        for (brand in listOf("Redmi", "POCO", "Xiaomi")) {
            assertEquals(BackgroundProfile.XIAOMI, BackgroundProfile.detect(brand, "", ""))
        }
        assertEquals(BackgroundProfile.XIAOMI, BackgroundProfile.detect("", "", "HyperOS"))
        assertEquals(BackgroundProfile.GENERIC, BackgroundProfile.detect("Android", "Google", "unknown"))
    }

    @Test fun directSettingsOpenOnlyOnce() {
        for (page in SettingsPage.entries) {
            val attempts = mutableListOf<SettingsPage>()
            assertEquals(page, page.open { attempts.add(it) })
            assertEquals(listOf(page), attempts)
        }
    }

    @Test fun unavailableAccessibilityPageUsesSettingsWithoutAskingForAnyOtherPermission() {
        val attempts = mutableListOf<SettingsPage>()
        val result = SettingsPage.ACCESSIBILITY.open {
            attempts.add(it)
            if (it != SettingsPage.SYSTEM) throw SecurityException()
        }
        assertEquals(SettingsPage.SYSTEM, result)
        assertEquals(listOf(SettingsPage.ACCESSIBILITY, SettingsPage.SYSTEM), attempts)
    }

    @Test fun overlayCanOpenWithoutPackageData() {
        val attempts = mutableListOf<SettingsPage>()
        val result = SettingsPage.APP_OVERLAY.open {
            attempts.add(it)
            if (it.forApp) throw IllegalArgumentException()
        }
        assertEquals(SettingsPage.OVERLAYS, result)
        assertEquals(listOf(SettingsPage.APP_OVERLAY, SettingsPage.OVERLAYS), attempts)
    }

    @Test fun batteryFallbackStopsAtFirstAvailableScreen() {
        val attempts = mutableListOf<SettingsPage>()
        val result = SettingsPage.BATTERY.open {
            attempts.add(it)
            if (it != SettingsPage.APPS) throw IllegalStateException()
        }
        assertEquals(SettingsPage.APPS, result)
        assertEquals(listOf(SettingsPage.BATTERY, SettingsPage.APP_INFO, SettingsPage.APPS), attempts)
    }

    @Test fun missingScreensReturnFailureWithNoCycles() {
        for (page in SettingsPage.entries) {
            val attempts = mutableSetOf<SettingsPage>()
            val result = page.open {
                if (!attempts.add(it)) throw AssertionError("Retried $it")
                throw SecurityException()
            }
            assertNull(result)
            assertEquals(SettingsPage.SYSTEM, attempts.last())
        }
    }
}
