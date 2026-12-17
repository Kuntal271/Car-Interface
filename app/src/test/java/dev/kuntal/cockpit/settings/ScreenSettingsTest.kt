package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.ScreenBlocking
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.screenPrefs
import dev.kuntal.cockpit.voice.core.ScreenPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screen control's settings (ADR-0016): defaults, the stored form across versions, the first run's ticking, and what Meg is given. */
class ScreenSettingsTest {
    @Test fun theDefaultsAreOnAllowedWhileMovingAndPaymentAppsBlocked() {
        val s = Settings()
        assertTrue(s.screenControl)
        assertTrue(s.screenWhileMoving)
        assertEquals(ScreenBlocking.DEFAULT_PKGS, s.screenBlocked)
        for (pkg in listOf("com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp",
            "com.sbi.lotusintouch", "com.csam.icici.bank.imobile", "com.hdfcbank.android.now", "com.axis.mobile",
            "com.google.android.apps.walletnfcrel")) assertTrue(pkg, pkg in s.screenBlocked)
        assertFalse(s.screenSeeded)
    }

    @Test fun everySwitchSurvivesTheStoredForm() {
        val s = Settings(screenControl = false, screenWhileMoving = false, screenBlocked = setOf("com.whatsapp", "net.one97.paytm"), screenSeeded = true)
        val back = Settings.fromMap(s.toMap())
        assertEquals(s, back)
        assertEquals(Settings.SCHEMA.toString(), s.toMap()["schema"])
    }

    @Test fun aFileFromBeforeScreenControlReadsAsTheDefaultsAndIsSeededLater() {
        val old = Settings().toMap() - listOf("screen", "screenMoving", "screenBlocked", "screenSeeded", "schema")
        val s = Settings.fromMap(old)
        assertTrue(s.screenControl && s.screenWhileMoving)
        assertEquals(ScreenBlocking.DEFAULT_PKGS, s.screenBlocked)
        assertFalse("the first run's ticking still comes", s.screenSeeded)
    }

    @Test fun everyAppUntickedStaysUnticked() {
        val s = Settings.fromMap(Settings(screenBlocked = emptySet()).toMap())
        assertEquals(emptySet<String>(), s.screenBlocked)
    }

    @Test fun aDamagedBlockedListKeepsOnlyPackageNames() {
        val s = Settings.fromMap(mapOf("screenBlocked" to "com.phonepe.app, not a package ,x,${"a.b".repeat(200)},,com.whatsapp"))
        assertEquals(setOf("com.phonepe.app", "com.whatsapp"), s.screenBlocked)
        val many = Settings(screenBlocked = (0 until 5_000).map { "com.example.app$it" }.toSet()).sanitized()
        assertEquals(ScreenBlocking.MAX, many.screenBlocked.size)
        assertEquals(s, s.sanitized())
    }

    @Test fun theFirstRunTicksInstalledAppsThatLookLikeMoney() {
        val installed = listOf(
            AppEntry("WhatsApp", "com.whatsapp", "a"), AppEntry("Canara ai1 Banking", "com.canarabank.mobility", "a"),
            AppEntry("Amazon Pay", "in.amazon.mShop.android.shopping", "a"), AppEntry("CRED: UPI, Credit Cards", "com.dreamplug.androidapp", "a"),
            AppEntry("Samsung Wallet", "com.samsung.android.spay", "a"), AppEntry("Spotify", "com.spotify.music", "a"),
            AppEntry("Cockpit Pay test", "dev.kuntal.cockpit", "a"),
        )
        val ticked = ScreenBlocking.firstRun(installed, own = "dev.kuntal.cockpit")
        assertTrue(ticked.containsAll(ScreenBlocking.DEFAULT_PKGS))
        for (p in listOf("com.canarabank.mobility", "in.amazon.mShop.android.shopping", "com.dreamplug.androidapp", "com.samsung.android.spay")) {
            assertTrue(p, p in ticked)
        }
        for (p in listOf("com.whatsapp", "com.spotify.music", "dev.kuntal.cockpit")) assertFalse(p, p in ticked)
    }

    @Test fun megIsGivenExactlyTheDriversChoices() {
        val s = Settings(screenControl = false, screenWhileMoving = true, screenBlocked = setOf("com.phonepe.app"))
        assertEquals(ScreenPrefs(on = false, whileMoving = true, blocked = setOf("com.phonepe.app")), s.screenPrefs())
        assertEquals(ScreenPrefs(on = true, whileMoving = true, blocked = ScreenBlocking.DEFAULT_PKGS), Settings().screenPrefs())
    }
}
