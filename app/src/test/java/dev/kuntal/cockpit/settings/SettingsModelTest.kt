package dev.kuntal.cockpit.settings

import dev.kuntal.cockpit.data.AppEntry
import dev.kuntal.cockpit.data.AppIndex
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings team's breaks in the pure model: each was a wrong value shown or used, found by feeding the model what a real unit can hold. */
class SettingsModelTest {
    @Test fun storedBooleansInAnyCaseAreRead() {
        // a hand-edited or older file wrote "True": it used to fall back to the default, so the screen and the file disagreed
        assertEquals(false, Settings.fromMap(mapOf("chat" to "False")).megChat)
        assertEquals(true, Settings.fromMap(mapOf("record" to " TRUE ")).recordSessions)
        assertEquals("junk is the default", true, Settings.fromMap(mapOf("chat" to "yes")).megChat)
    }

    @Test fun theSideBySidePairIsAlwaysAPackageName() {
        for (bad in listOf("x".repeat(100_000), "com.evil app", "noDots", "1com.x", "com..x", "😀.x")) {
            val s = Settings.fromMap(mapOf("splitL" to bad, "splitR" to bad))
            assertEquals(bad.take(20), Settings.SPLIT_LEFT, s.splitLeft)
            assertEquals(Settings.SPLIT_RIGHT, s.splitRight)
        }
        assertEquals("com.spotify.music", Settings(splitLeft = " com.spotify.music ").sanitized().splitLeft)
    }

    @Test fun simulatorOffReturnsToTheAdapterLastUsed() {
        // the quick panel used to pick Wi-Fi every time (the host is never blank), even for a Bluetooth driver
        val bt = Settings(source = SourceKind.ObdBluetooth, btAddress = "AA:BB:CC:DD:EE:FF").sanitized()
        val sim = bt.copy(source = SourceKind.Simulator).sanitized()
        assertEquals(SourceKind.ObdBluetooth, sim.lastObd)
        assertEquals(SourceKind.ObdBluetooth, sim.realSource)
        assertEquals("survives the file", SourceKind.ObdBluetooth, Settings.fromMap(sim.toMap()).realSource)
        assertEquals(SourceKind.ObdTcp, Settings().realSource)
        assertNull("Bluetooth with no adapter chosen has nothing to go back to",
            Settings(source = SourceKind.ObdBluetooth).sanitized().copy(source = SourceKind.Simulator).sanitized().realSource)
        assertEquals("a stored 'Simulator' is never the adapter", SourceKind.ObdTcp, Settings.fromMap(mapOf("lastObd" to "Simulator")).lastObd)
    }

    @Test fun aFileFromAnOlderBuildKeepsEverythingItHad() {
        // an upgrade adds keys; the ones already there must come through untouched and the new ones take their defaults
        val old = mapOf("theme" to "Midnight", "speed" to "MPH", "voice" to "phone", "tcpPort" to "35001", "standbyMin" to "5")
        val s = Settings.fromMap(old)
        assertEquals(old.mapValues { (k, _) -> s.toMap()[k] }, old)
        assertEquals(Settings().lastObd, s.lastObd)
    }

    @Test fun aVoiceThatNoLongerExistsFallsBackToOneThatDoes() {
        val s = Settings.fromMap(mapOf("voice" to "a-voice-removed-in-an-update"))
        assertEquals(s, s.sanitized())
        assertEquals(Settings().megVoice, s.megVoice)
    }

    @Test fun theOldDefaultVoiceGivesWayToLedaAndAPickedOneStays() {
        fun read(voice: String, schema: String) = Settings.fromMap(Settings().toMap() + mapOf("voice" to voice, "schema" to schema)).megVoice
        assertEquals("written by every save before, picked or not", "leda", read("priya", "5"))
        for (v in listOf("kavya", "english", "phone", "leda")) assertEquals(v, read(v, "5"))
        assertEquals("picked since", "priya", read("priya", Settings.SCHEMA.toString()))
        assertEquals("and kept from then on", "priya", Settings.fromMap(Settings(megVoice = "priya").toMap()).megVoice)
    }

    @Test fun theSameActivityListedTwiceIsOneTile() {
        val a = AppEntry("Maps", "com.google.android.apps.maps", "Main")
        val list = AppIndex.visible(listOf(a, a.copy(label = "Maps "), AppEntry("Phone", "com.x", "Dial"), AppEntry("Contacts", "com.x", "People")), own = "me")
        assertEquals(3, list.size)
        assertEquals(3, AppIndex.Search(listOf(a, a, a)).filter("").size + 2)
    }
}

class AppOrderTest {
    @Test fun numbersInNamesSortAsNumbers() {
        val names = listOf("App 110", "App 11", "App 2", "app 1", "Éclair", "eclair 10", "Zoo", "App 007", "App " + "9".repeat(40))
        val sorted = AppIndex.visible(names.mapIndexed { i, n -> AppEntry(n, "p$i", "a") }, own = "me").map { it.label }
        assertEquals(listOf("app 1", "App 2", "App 007", "App 11", "App 110", "App " + "9".repeat(40), "Éclair", "eclair 10", "Zoo"), sorted)
    }
}

class AppOrderContractTest {
    @Test fun theOrderIsConsistentForAnyMixOfDigitsAndScripts() {
        // a comparator that is not a total order makes the sort throw "Comparison method violates its general contract"
        val parts = listOf("", "1", "9", "10", "007", "a", "A", "é", "٣", "١٠", "½", " ", "z9", "Z", "हिन्दी", "😀")
        val rnd = kotlin.random.Random(3)
        val labels = List(600) { List(rnd.nextInt(1, 4)) { parts[rnd.nextInt(parts.size)] }.joinToString("") }
        val sorted = AppIndex.visible(labels.mapIndexed { i, l -> AppEntry(l, "p%04d".format(i), "a") }, own = "me")
        for (i in 1 until sorted.size) assertTrue(AppIndex.compareLabels(sorted[i - 1].label, sorted[i].label) <= 0)
        for (a in labels.take(60)) for (b in labels.take(60)) for (c in labels.take(20)) {
            val ab = AppIndex.compareLabels(a, b); val bc = AppIndex.compareLabels(b, c)
            if (ab <= 0 && bc <= 0) assertTrue("$a <= $b <= $c", AppIndex.compareLabels(a, c) <= 0)
            assertEquals(Integer.signum(ab), -Integer.signum(AppIndex.compareLabels(b, a)))
        }
    }
}

class OlderFileTest {
    @Test fun aBluetoothDriverFromBeforeLastObdGoesBackToBluetooth() {
        val old = mapOf("source" to "Simulator", "bt" to "AA:BB:CC:DD:EE:FF", "btName" to "OBDII")
        assertEquals(SourceKind.ObdBluetooth, Settings.fromMap(old).realSource)
        assertEquals(SourceKind.ObdTcp, Settings.fromMap(mapOf("source" to "Simulator")).realSource)
    }
}

class ThemeSettingTest {
    @Test fun aThemeFromANewerVersionIsKeptAndDrawnAsTheDefault() {
        val s = Settings.fromMap(mapOf("theme" to "Nebula"))
        assertEquals("kept for the version that knows it", "Nebula", s.theme.id)
        assertEquals("Nebula", Settings.fromMap(s.toMap()).theme.id)
        assertEquals("drawn and marked as the default", dev.kuntal.cockpit.data.ThemeId.DEFAULT,
            dev.kuntal.cockpit.ui.screens.ThemeChoices.resolve(s.theme).id)
    }

    @Test fun storedThemesFromOlderBuildsStillWork() {
        assertEquals(dev.kuntal.cockpit.data.ThemeId.Midnight, Settings.fromMap(mapOf("theme" to "Midnight")).theme)
        assertEquals(dev.kuntal.cockpit.data.ThemeId.Ford, Settings.fromMap(mapOf("theme" to "Ford")).theme)
    }

    @Test fun aMalformedThemeIsTheDefault() {
        for (bad in listOf("", " ", "x".repeat(33), "Mid night", "<script>", "日本", "a\u0000b", "../x")) {
            assertEquals(bad.take(10), dev.kuntal.cockpit.data.ThemeId.DEFAULT, Settings.fromMap(mapOf("theme" to bad)).theme)
            assertEquals(dev.kuntal.cockpit.data.ThemeId.DEFAULT, Settings(theme = dev.kuntal.cockpit.data.ThemeId(bad)).sanitized().theme)
        }
    }

    @Test fun everyOfferedThemeResolvesToItself() {
        val all = dev.kuntal.cockpit.ui.screens.ThemeChoices.all
        assertEquals("ids are unique", all.size, all.map { it.id }.toSet().size)
        assertEquals("the first is the default look", dev.kuntal.cockpit.data.ThemeId.DEFAULT, all.first().id)
        for (t in all) assertEquals(t, dev.kuntal.cockpit.ui.screens.ThemeChoices.resolve(t.id))
    }
}

/** Answering when called is one switch; a file from before listed the phrases one by one. */
class WakeSwitchTest {
    @Test fun onWhenTheFileHasNone() = assertTrue(Settings.fromMap(emptyMap()).wakeByVoice)

    @Test fun anOlderFilesPhrasesBecomeOnAndNoneStaysOff() {
        assertTrue(Settings.fromMap(mapOf("wake" to "hey_meg")).wakeByVoice)
        assertTrue(Settings.fromMap(mapOf("wake" to "girl,hey_ai")).wakeByVoice)
        val off = Settings.fromMap(mapOf("wake" to ""))
        assertFalse("off is a choice, not a reset", off.wakeByVoice)
        assertEquals(off, Settings.fromMap(off.toMap()))
        assertTrue(Settings.fromMap(Settings().toMap()).wakeByVoice)
    }
}
