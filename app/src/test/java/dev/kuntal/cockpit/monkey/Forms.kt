package dev.kuntal.cockpit.monkey

import dev.kuntal.cockpit.ui.screens.SettingsList
import dev.kuntal.cockpit.ui.screens.SettingsPage

/**
 * Targeted monkeys for the screens that take input and write files: the fuel log on Trips, the service panel on Diagnostics and
 * the settings pages. They aim at the real controls (design coordinates of the measured layouts), hammer them in bursts and mix
 * in random input and lifecycle changes, so a form is abused while it is half filled in.
 */
object Forms {
    // Trips (TripsScreen.kt / FuelPanel.kt)
    private val tripB = 432f to 166f
    private val tripAReset = 206f to 166f
    private val tabs = listOf(350f to 100f, 450f to 100f)
    private val litresMinus = 846f to 420f
    private val litresPlus = 1074f to 420f
    private val paidMinus = 846f to 480f
    private val paidPlus = 1074f to 480f
    private val save = 748f to 744f
    private val delete = 1067f to 744f
    private fun tripRow(i: Int) = 259f to 332f + 80f * i

    // Diagnostics (ServicePanel.kt)
    private val serviceTile = 866f to 140f
    private fun done(i: Int) = 1052f to 286f + 72f * i + 32f

    // Settings (SettingsScreen.kt)
    // by page, not by number: pages added above Connections had left this monkey typing hosts into the Home page
    private val pages = SettingsPage.listed(car = true)
    private fun category(i: Int) = SettingsList.pitch(pages.size).let { 194f to SettingsList.TOP + it * (i + .5f) }
    private val connections = category(pages.indexOf(SettingsPage.Connections))
    private val vehicle = category(pages.indexOf(SettingsPage.Vehicle))
    private val useSim = 1045f to 194f
    private val useBt = 1045f to 282f
    private val useWifi = 1045f to 370f
    private val hostBox = 622f to 484f
    private val portBox = 932f to 484f

    private fun MonkeyHarness.tap(p: Pair<Float, Float>, times: Int = 1) = repeat(times) { tapDesign(p.first, p.second, rnd.nextLong(0, 80)); idle(rnd.nextLong(0, 90)) }

    fun fuel(m: MonkeyHarness, n: Int) {
        m.act("open fuel log") { m.tap(tripB) }
        repeat(n) {
            when (m.rnd.nextInt(14)) {
                0 -> m.act("litres burst") { m.tap(if (m.rnd.nextBoolean()) litresMinus else litresPlus, m.rnd.nextInt(1, 120)) }
                1 -> m.act("paid burst") { m.tap(if (m.rnd.nextBoolean()) paidMinus else paidPlus, m.rnd.nextInt(1, 450)) }
                2 -> m.act("save x2") { m.tap(save, m.rnd.nextInt(1, 4)) }
                3 -> m.act("delete last x2") { m.tap(delete, m.rnd.nextInt(1, 4)) }
                4 -> m.act("trip B toggle") { m.tap(tripB, m.rnd.nextInt(1, 3)) }
                5 -> m.act("trip A reset") { m.tap(tripAReset) }
                6 -> m.act("filter tab") { m.tap(tabs[m.rnd.nextInt(tabs.size)]) }
                7 -> m.act("trip row") { m.tap(tripRow(m.rnd.nextInt(6))) }
                8 -> m.act("Fuel log -> delete trip x2") { m.tap(delete, 2) }
                9 -> m.act("export") { m.tap(save) }
                else -> m.chaos(1, lifecycle = m.rnd.nextInt(3) == 0)
            }
            if (m.rnd.nextInt(10) == 0) m.act("reopen fuel log") { m.tap(tripB) }
        }
    }

    fun service(m: MonkeyHarness, n: Int) {
        m.act("open service") { m.tap(serviceTile) }
        repeat(n) {
            when (m.rnd.nextInt(8)) {
                0, 1, 2 -> m.act("Done x2") { m.tap(done(m.rnd.nextInt(6)), 2) }
                3 -> m.act("Done x1..5") { m.tap(done(m.rnd.nextInt(-1, 8)), m.rnd.nextInt(1, 6)) }
                4 -> m.act("Done, other Done") { m.tap(done(m.rnd.nextInt(6))); m.tap(done(m.rnd.nextInt(6))) }
                5 -> m.act("tile") { m.tap(serviceTile) }
                else -> m.chaos(1, lifecycle = m.rnd.nextInt(3) == 0)
            }
            if (m.rnd.nextInt(8) == 0) m.act("reopen service") { m.tap(serviceTile) }
        }
    }

    fun settings(m: MonkeyHarness, n: Int) {
        repeat(n) {
            when (m.rnd.nextInt(12)) {
                0 -> m.act("category") { m.tap(category(m.rnd.nextInt(pages.size))) }
                1, 2 -> m.act("chip/stepper") { m.tapDesign(412f + m.rnd.nextFloat() * 708f, 150f + 72f * m.rnd.nextInt(9) + 36f) }
                3 -> m.act("stepper burst") { m.tap(vehicle); repeat(m.rnd.nextInt(1, 40)) { m.tapDesign(if (m.rnd.nextBoolean()) 852f else 1088f, 418f + 72f * m.rnd.nextInt(4) + 36f) } }
                4 -> m.act("source") { m.tap(connections); m.tap(listOf(useSim, useBt, useWifi)[m.rnd.nextInt(3)]) }
                5, 6 -> m.act("type host") { typeInto(m, hostBox) }
                7 -> m.act("type port") { typeInto(m, portBox) }
                8 -> m.act("demo data chip") { m.tap(connections); m.tapDesign(1000f + m.rnd.nextFloat() * 120f, 492f + 36f + 102f * m.rnd.nextInt(3)) }
                else -> m.chaos(1, lifecycle = m.rnd.nextInt(3) == 0)
            }
        }
    }

    private fun typeInto(m: MonkeyHarness, box: Pair<Float, Float>) {
        m.tap(connections); m.tap(useWifi); m.idle(200)
        m.tap(box)
        if (m.rnd.nextBoolean()) m.deleteAll()
        repeat(m.rnd.nextInt(1, 4)) { m.type(MonkeyHarness.ODD_TEXT[m.rnd.nextInt(MonkeyHarness.ODD_TEXT.size)]); m.idle(m.rnd.nextLong(0, 1_000)) }
        if (m.rnd.nextBoolean()) m.key(android.view.KeyEvent.KEYCODE_ENTER)
        m.idle(m.rnd.nextLong(0, 1_200))
    }
}
