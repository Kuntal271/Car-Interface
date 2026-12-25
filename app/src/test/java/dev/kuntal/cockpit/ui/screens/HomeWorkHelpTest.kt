package dev.kuntal.cockpit.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test

/** Night review M9: Home settings says where the one-tap Home and Work are. */
class HomeWorkHelpTest {
    @Test fun theHelpLineNamesHomeWorkAndTheMap() = assertTrue(HOME_WORK_HELP.contains("Home and Work") && HOME_WORK_HELP.contains("Maps"))
}
