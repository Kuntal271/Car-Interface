package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.ui.screens.SettingsPage
import dev.kuntal.cockpit.ui.shell.Dest
import dev.kuntal.cockpit.ui.shell.dockSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cockpit Lite is one switch, [Settings.carData]: whatever a file or a change says, nothing from (or pretending to be) the car. */
class LiteSettingsTest {
    private val lite = Settings.fromMap(emptyMap(), carData = false)

    @Test fun aNewInstallReadsTheGpsAndMakesNothingUp() {
        assertEquals(SourceKind.Gps, lite.source)
        assertEquals(Settings.GPS_KEY, lite.sourceKey)
        assertFalse(lite.demoData)
        assertFalse(lite.recordSessions)
        assertEquals(EngineStyle.Off, lite.engineStyle)
        assertNull("no adapter for the quick panel to go back to", lite.realSource)
    }

    @Test fun aFileFromTheFullAppCannotBringTheCarBack() {
        val full = Settings(source = SourceKind.ObdTcp, demoData = true, recordSessions = true, engineStyle = EngineStyle.entries.last(), megChat = false)
        val s = Settings.fromMap(full.toMap(), carData = false)
        assertEquals(SourceKind.Gps, s.source)
        assertFalse(s.demoData || s.recordSessions)
        assertEquals(EngineStyle.Off, s.engineStyle)
        assertFalse("the owner's own choices stay", s.megChat)
        val changed = s.copy(source = SourceKind.Simulator, demoData = true).sanitized()
        assertEquals("nor a change made later", SourceKind.Gps, changed.source)
        assertFalse(changed.demoData)
    }

    @Test fun theFullAppNeverRunsOnTheGpsAndItsAdapterIsRemembered() {
        val s = Settings.fromMap(lite.toMap())
        assertTrue(s.carData)
        assertEquals(SourceKind.Simulator, s.source)
        assertEquals("the GPS is not an adapter to go back to", SourceKind.ObdTcp, s.lastObd)
        assertEquals(SourceKind.ObdTcp, Settings(source = SourceKind.Simulator, lastObd = SourceKind.Gps).sanitized().lastObd)
    }

    @Test fun whichBuildItIsIsNeverStored() {
        assertFalse(lite.toMap().keys.any { it.contains("carData", ignoreCase = true) })
        assertFalse(Settings.fromMap(mapOf("carData" to "true"), carData = false).carData)
    }

    @Test fun homeStartsWithWhatWorksWithoutTheCar() {
        assertEquals(listOf(HomeTile.Maps, HomeTile.SideBySide, HomeTile.LastTrip), lite.home.tiles)
        // changed on purpose (design's review): the shortcuts no longer repeat Lite's dock (Trips, Media, Phone, Settings)
        assertEquals(
            listOf(
                "Diagnose", "app:com.google.android.apps.youtube.music", "app:com.google.android.apps.maps", "app:com.google.android.youtube",
                "app:com.whatsapp",
            ),
            lite.home.links,
        )
        val dock = dev.kuntal.cockpit.ui.shell.Dest.dock(car = false).map { it.name }
        assertTrue("no shortcut repeats the dock", lite.home.links.none { it in dock })
        assertEquals(HomeLayout.defaultFor(car = false).tiles, lite.home.tiles)
        assertEquals("the full app's Home is as it was", HomeLayout(), Settings.fromMap(emptyMap()).home)
    }

    @Test fun aCarTileOrShortcutFromAFileGetsAnotherAndTheRestStays() {
        val h = HomeLayout.parse("Climate,Radio,Service", "Parking,Trips,Car,app:com.spotify.music,Drive", null, car = false)
        assertFalse(HomeTile.Climate in h.tiles)
        assertEquals(HomeTile.Radio, h.tiles[1]); assertEquals(HomeTile.Service, h.tiles[2])
        assertTrue(h.links.none { it in setOf("Parking", "Sound", "Car", "Drive") })
        assertEquals("Trips", h.links[1]); assertEquals("app:com.spotify.music", h.links[3])
        assertEquals("no slot twice", h.links.size, h.links.toSet().size)
        assertEquals(h, h.normalised(car = false))
    }

    @Test fun theChoicesLeaveOutWhatOnlyTheCarCouldFill() {
        assertFalse(HomeTile.Climate in HomeTile.choices(car = false))
        assertEquals(HomeTile.entries, HomeTile.choices(car = true))
        assertEquals("Service", HomeLink.Diagnose.label(car = false)); assertEquals("Diagnostics", HomeLink.Diagnose.label(car = true))
        assertFalse(SettingsPage.Connections in SettingsPage.pages(car = false))
        assertEquals("Units", SettingsPage.Vehicle.label(car = false))
    }

    @Test fun theDockAndTheScreensMegCanOpen() {
        assertEquals(listOf("Home", "Media", "Phone", "Maps", "Trips", "Apps", "Settings"), Dest.dock(car = false).map { it.name })
        assertEquals(Dest.entries.filter { it.dock }, Dest.dock(car = true))
        for (gone in listOf("Drive", "Car", "Parking", "Sound", "RadioDemo", "PhoneDemo", "Projection")) assertFalse(gone, gone in Dest.names(car = false))
        assertTrue(listOf("Home", "Media", "Maps", "Trips", "Diagnostics", "Settings").all { it in Dest.names(car = false) })
        assertEquals(Dest.entries.map { it.name }, Dest.names(car = true))
        assertEquals(Dest.Trips, Dest.Trips.dockSlot(car = false)); assertEquals(Dest.Home, Dest.Trips.dockSlot())
        assertTrue("every screen lights a slot that is there", Dest.dock(car = false).all { it.dockSlot(car = false) == it })
    }
}
