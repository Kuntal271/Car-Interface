package dev.kuntal.cockpit.vehicle

import dev.kuntal.cockpit.vehicle.canbox.CanboxFrameParser
import dev.kuntal.cockpit.vehicle.canbox.CanboxProto
import dev.kuntal.cockpit.vehicle.canbox.CanboxReading
import dev.kuntal.cockpit.vehicle.canbox.RaiseFord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Seeded fuzzing of everything that turns adapter or file bytes into readings: never a throw, never a value no car can have. */
class VehicleFuzzTest {
    private val junk = listOf("NO DATA", "?", "SEARCHING...", "STOPPED", "CAN ERROR", "BUS INIT: ...ERROR", ">", "", "\u0000", "OK", "ELM327 v1.5",
        "UNABLE TO CONNECT", "41", "41 0C", "7E8 04 41 0C 1A F8", "41 0D FF", "41 05 FF", "41 42 FF FF", "41 0C FF FF", "41 2F FF", "41 33 00")

    private fun hex(rnd: Random, n: Int) = List(n) { "%02X".format(rnd.nextInt(256)) }.joinToString(if (rnd.nextBoolean()) " " else "")

    private fun pidOf(column: Int): Pid = when (SessionCsv.COLUMNS[column]) {
        "rpm" -> Pid.RPM; "speedKmh" -> Pid.SPEED; "coolantC" -> Pid.COOLANT_TEMP; "intakeC" -> Pid.INTAKE_TEMP; "ambientC" -> Pid.AMBIENT_TEMP
        "oilC" -> Pid.OIL_TEMP; "mapKpa" -> Pid.MAP; "baroKpa" -> Pid.BARO; "throttlePct" -> Pid.THROTTLE; "loadPct" -> Pid.ENGINE_LOAD
        "fuelPct" -> Pid.FUEL_LEVEL; else -> Pid.MODULE_VOLTAGE
    }

    @Test fun adapterRepliesDecodeToNothingOrAPlausibleNumber() {
        val rnd = Random(41)
        repeat(20_000) {
            val pid = Pid.entries[rnd.nextInt(Pid.entries.size)]
            val lines = List(rnd.nextInt(0, 5)) {
                when (rnd.nextInt(4)) {
                    0 -> junk[rnd.nextInt(junk.size)]
                    1 -> "41" + "%02X".format(pid.code) + hex(rnd, rnd.nextInt(0, 5))
                    2 -> hex(rnd, rnd.nextInt(0, 8))
                    else -> String(CharArray(rnd.nextInt(0, 12)) { rnd.nextInt(0, 128).toChar() })
                }
            }
            val raw = lines.joinToString(listOf("\r", "\n", "\r\n", "\r\r")[rnd.nextInt(4)])
            ElmParser.parse(pid, raw)?.let { v -> assertTrue("$pid '$raw' -> $v", v.isFinite() && PidDecoder.plausible(pid, v)) }
            ElmParser.parseBitmap(0, raw)?.let { b -> assertTrue(PidDecoder.supportedFrom(0, b).all { it in 1..32 }) }
        }
    }

    @Test fun everyDecodedByteIsInsideItsPidsRange() {
        for (pid in Pid.entries) for (a in 0..255) for (b in listOf(0, 0x7F, 0xFF)) {
            val v = PidDecoder.decode(pid, intArrayOf(a, b))
            if (PidDecoder.plausible(pid, v)) assertTrue("$pid $a $b -> $v", v in range(pid))
        }
    }

    private fun range(pid: Pid) = when (pid) {
        Pid.ENGINE_LOAD, Pid.THROTTLE, Pid.FUEL_LEVEL -> 0.0..100.0
        Pid.MAP -> 0.0..255.0
        else -> -40.0..12_000.0
    }

    @Test fun replayLinesNeverCarryAnImpossibleReading() {
        val rnd = Random(42)
        val cells = listOf("", "0", "-1", "-40", "255", "1e9", "-1e9", "NaN", "Infinity", "14.2", "100.0", "101", "250", "251", "9e307", "x", "12000")
        repeat(20_000) {
            val line = (listOf(rnd.nextLong().toString()) + List(SessionCsv.COLUMNS.size - 1) { cells[rnd.nextInt(cells.size)] }).joinToString(",")
            val s = SessionCsv.parse(line) ?: return@repeat
            val values = listOf(s.rpm, s.speedKmh, s.coolantC, s.intakeC, s.ambientC, s.oilC, s.mapKpa, s.baroKpa, s.throttlePct, s.loadPct, s.fuelPct, s.batteryV)
            values.forEachIndexed { i, v -> v?.let { assertTrue("$line col ${i + 1} -> $v", PidDecoder.plausible(pidOf(i + 1), it) && it in range(pidOf(i + 1))) } }
        }
    }

    @Test fun aDamagedReplayCellIsUnknownNotTheWholeSample() {
        val s = SessionCsv.parse("5,800,1000000000,90,,,,,,,,500,12.5")!!
        assertEquals(800.0, s.rpm!!, 0.0)
        assertNull(s.speedKmh)
        assertNull(s.fuelPct)
        assertEquals(12.5, s.batteryV!!, 0.0)
    }

    @Test fun canboxBytesInAnyChunkingNeverThrowOrDecodeNonsense() {
        val rnd = Random(43)
        for (proto in CanboxProto.entries) repeat(300) {
            val p = CanboxFrameParser(proto)
            var r = CanboxReading()
            repeat(40) {
                val chunk = ByteArray(rnd.nextInt(0, 64)) { (if (rnd.nextInt(5) == 0) listOf(0x2E, 0x5A, 0xA5, 0xFF)[rnd.nextInt(4)] else rnd.nextInt(256)).toByte() }
                val off = if (chunk.isEmpty()) 0 else rnd.nextInt(chunk.size)
                for (f in p.feed(chunk, off, chunk.size - off)) {
                    assertTrue("$f", f.data.size <= CanboxFrameParser.MAX_LEN)
                    r = RaiseFord.apply(r, f)
                }
            }
            r.climate?.let { c -> assertTrue("$c", c.fan in 0..15 && (c.setC == null || c.setC!! in 10.0..35.0)) }
            r.rearRadar?.let { l -> assertTrue("$l", l.size == 4 && l.all { it in 0..RaiseFord.RADAR_MAX_LEVEL }) }
            r.version?.let { assertTrue(it, it.length <= 48 && it.all { ch -> ch.code in 0x20..0x7E }) }
        }
    }

    @Test fun faultCodeRepliesOnlyEverGiveWellFormedCodes() {
        val rnd = Random(44)
        val code = Regex("^[PCBU][0-3][0-9A-F]{3}$")
        repeat(10_000) {
            val raw = List(rnd.nextInt(0, 6)) {
                when (rnd.nextInt(5)) {
                    0 -> junk[rnd.nextInt(junk.size)]
                    1 -> "43" + hex(rnd, rnd.nextInt(0, 9))
                    2 -> "7E" + "89ABCDEF"[rnd.nextInt(8)] + hex(rnd, rnd.nextInt(1, 9))
                    3 -> "%X:".format(rnd.nextInt(16)) + hex(rnd, 7)
                    else -> "%03X".format(rnd.nextInt(0x40))
                }
            }.joinToString("\r")
            for (mode in listOf(CommandGuard.DTC_STORED, CommandGuard.DTC_PENDING, "01", "")) {
                DtcParser.parse(mode, raw)?.forEach { assertTrue("'$raw' -> $it", code.matches(it)) }
            }
        }
    }
}
