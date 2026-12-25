package dev.kuntal.cockpit.data

import dev.kuntal.cockpit.vehicle.VehicleSample
import dev.kuntal.cockpit.voice.core.DueState
import dev.kuntal.cockpit.voice.core.Lang
import dev.kuntal.cockpit.voice.core.LocalGrammar
import dev.kuntal.cockpit.voice.core.MegCommand
import dev.kuntal.cockpit.voice.core.ServiceItems
import dev.kuntal.cockpit.voice.core.ServiceLine
import dev.kuntal.cockpit.voice.core.ServiceReplies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every line Meg says unasked for safety, in both languages: English to the letter, Hinglish with what to do before why. */
class AlertWordsTest {
    private val running = VehicleSample(0, rpm = 2_000.0, coolantC = 90.0, batteryV = 14.1, fuelPct = 60.0)
    private fun dtc(code: String) = Dtc(code, DtcText.title(code), DtcStatus.Stored, "", null)

    private fun check(s: VehicleSample, kmPerL: Double? = null) = { l: Lang ->
        val a = CarAlerts().apply { lang = l }
        (a.check(s, 0, kmPerL) + a.check(s, CarAlerts.HOLD_MS, kmPerL)).single()
    }
    private fun faults(vararg codes: String) = { l: Lang -> CarAlerts().apply { lang = l }.faults(codes.map(::dtc))!! }
    private fun reminder(kmh: Double, limit: Int, hours: Int, breakH: Int) = { l: Lang ->
        val r = DriveReminders().apply { lang = l }
        val said = (0..hours * 3_600 + 60).mapNotNull { r.tick(it * 1_000L, kmh, limit, breakH, false, SpeedUnit.KMH) }.first()
        CarAlert(AlertKind.Service, said.says)
    }
    private val service = { l: Lang -> CarAlert(AlertKind.Service, ServiceReplies(l).reminder(listOf(ServiceLine(ServiceItems.PUC, DueState.Due, daysLeft = 0)))!!) }

    private class Row(val say: (Lang) -> CarAlert, val en: String, val hi: String)

    private val table = mapOf(
        AlertKind.EngineStop.name to Row(check(running.copy(coolantC = 116.0)),
            "The engine is at 116 degrees. Stop now and switch the engine off. Don't open the coolant cap until it's cold.",
            "Gaadi abhi side mein lagaiye aur engine band kijiye, engine 116 degree pe hai. Thanda hone tak coolant ka dhakkan mat kholiye."),
        AlertKind.EngineHot.name to Row(check(running.copy(coolantC = 106.0)),
            "The engine is running hot, 106 degrees. Turn the AC off, ease off, and stop when it's safe.",
            "Dheere chalaiye aur AC band kijiye, engine garam hai: 106 degree. Safe jagah dekh kar rukiye."),
        AlertKind.FaultStop.name to Row(faults("P0217"),
            "Stop when it's safe and switch the engine off. Fault code P0217: engine overheating.",
            "Safe jagah dekh kar rukiye aur engine band kijiye. Fault code P0217: engine overheating."),
        AlertKind.NotCharging.name to Row(check(running.copy(batteryV = 12.1)),
            "The battery isn't charging: 12.1 volts with the engine running. Get the alternator checked soon.",
            "Alternator jaldi check karwaiye, battery charge nahi ho rahi: engine chalte hue sirf 12.1 volt."),
        AlertKind.FuelLow.name to Row(check(running.copy(fuelPct = 9.0)),
            "Fuel is low, 9 percent. Say \"find a petrol pump\" when you're ready.",
            "Petrol bharwa lijiye, sirf 9 percent bacha hai. Pump chahiye toh boliye: petrol pump dhundo."),
        "FuelLow with a range" to Row(check(running.copy(fuelPct = 10.0), 15.0),
            "Fuel is low, 10 percent. About 70 km left. Say \"find a petrol pump\" when you're ready.",
            "Petrol bharwa lijiye, sirf 10 percent bacha hai, lagbhag 70 km ka. Pump chahiye toh boliye: petrol pump dhundo."),
        AlertKind.BatteryLow.name to Row(check(running.copy(rpm = 0.0, batteryV = 11.5)),
            "The battery is low, 11.5 volts. Start the engine soon, or it may not crank next time.",
            "Engine jaldi start kijiye, battery kam hai: 11.5 volt. Warna agli baar shayad start na ho."),
        AlertKind.NewFault.name to Row(faults("P0299"),
            "The engine computer has a new fault code, P0299: turbocharger underboost. Details are on the Diagnostics screen.",
            "Diagnostics screen dekh lijiye, engine computer mein naya fault code hai, P0299: turbocharger underboost."),
        "NewFault, several" to Row(faults("P0456", "P0299"),
            "The engine computer has 2 new fault codes. The most urgent is P0299: turbocharger underboost. Details are on the Diagnostics screen.",
            "Diagnostics screen dekh lijiye, engine computer mein 2 naye fault codes hain. Sabse zaroori: P0299: turbocharger underboost."),
        AlertKind.Service.name to Row(service,
            "Service reminder: PUC certificate due today. Say \"got the PUC\" when you've had it done.",
            "Service reminder: PUC certificate aaj due. Ho jaye toh boliye: PUC ho gaya."),
        "Speed" to Row(reminder(112.0, 100, 1, 0), "You're over 100.", "Speed kam kijiye, aap 100 se upar hain."),
        "Break" to Row(reminder(60.0, 0, 2, 2), "Two hours of driving. A chai stop would do you good.",
            "Thoda ruk kar chai pee lijiye, do ghante ho gaye gaadi chalate hue."),
        "Break, one hour" to Row(reminder(60.0, 0, 1, 1), "One hour of driving. A chai stop would do you good.",
            "Thoda ruk kar chai pee lijiye, ek ghanta ho gaya gaadi chalate hue."),
    )

    @Test fun everyAlertInBothLanguages() {
        for ((name, r) in table) {
            assertEquals("$name, English", r.en, r.say(Lang.En).says)
            assertEquals("$name, Hinglish", r.hi, r.say(Lang.Hinglish).says)
            assertEquals("$name: the banner stays as it is", r.say(Lang.En).title, r.say(Lang.Hinglish).title)
            assertEquals("$name: spoken as English", Lang.En, LocalGrammar.detectLang(r.en))
            assertEquals("$name: spoken as Hinglish", Lang.Hinglish, LocalGrammar.detectLang(r.hi))
        }
        assertEquals("no alert without its row", AlertKind.entries.map { it.name }.toSet(), AlertKind.entries.map { it.name }.toSet() intersect table.keys)
    }

    @Test fun saidAfterAWaitItIsStillTheDriversLanguage() {
        val hot = CarAlert(AlertKind.EngineHot, "old words")
        val again = AlertWords.again(hot, running.copy(coolantC = 109.0), null, TempUnit.C, SpeedUnit.KMH, Lang.Hinglish)
        assertEquals("Dheere chalaiye aur AC band kijiye, engine garam hai: 109 degree. Safe jagah dekh kar rukiye.", again.says)
    }

    @Test fun whatSheTellsTheDriverToSayWorks() {
        assertTrue(LocalGrammar.parse("petrol pump dhundo")?.command is MegCommand.FindNearby)
        assertTrue(CarAlerts.demoSaid("Diagnostics screen dekh lijiye.", Lang.Hinglish).startsWith("Demo data mein, "))
    }
}
