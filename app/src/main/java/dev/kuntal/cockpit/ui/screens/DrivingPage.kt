package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kuntal.cockpit.data.Built
import dev.kuntal.cockpit.data.DrivingChoices
import dev.kuntal.cockpit.data.DrivingRow
import dev.kuntal.cockpit.data.Settings
import dev.kuntal.cockpit.data.SpeedVolume
import dev.kuntal.cockpit.ui.components.Chips
import dev.kuntal.cockpit.ui.components.SettingRow

/**
 * Settings > Driving (backlog 6): the speed reminder, the break reminder, louder with speed and the start-up volume, each shown only
 * once its feature is in the build ([Built.DRIVING]), so no row does nothing. Limits are shown in the unit the screens use, as round
 * figures in mph. The page itself is listed only when at least one row is built.
 */
@Composable
internal fun DrivingPage(s: Settings, set: ((Settings) -> Settings) -> Unit, rows: Set<DrivingRow> = Built.DRIVING) = Box(Modifier.fillMaxSize()) {
    val shown = DrivingRow.entries.filter { it in rows }
    shown.forEachIndexed { i, row ->
        val y = Y0 + ROW * i
        val last = i == shown.lastIndex
        when (row) {
            DrivingRow.SpeedReminder -> SettingRow(X, y, "Speed reminder", "Said once, above this", last) {
                Chips(DrivingChoices.speedChips(s.speedUnit, s.speedReminderKmh), s.speedReminderKmh, { DrivingChoices.speedLabel(it, s.speedUnit) }) { v ->
                    set { it.copy(speedReminderKmh = v) }
                }
            }
            DrivingRow.BreakReminder -> SettingRow(X, y, "Break reminder", "After this long at the wheel", last) {
                Chips(DrivingChoices.BREAK_HOURS, s.breakReminderH, { if (it == DrivingChoices.OFF) "Off" else "$it h" }) { v ->
                    set { it.copy(breakReminderH = v) }
                }
            }
            DrivingRow.LouderWithSpeed -> SettingRow(X, y, "Louder with speed", "The music rises with road noise", last) {
                Chips(SpeedVolume.entries, s.speedVolume, { it.label }) { v -> set { it.copy(speedVolume = v) } }
            }
            DrivingRow.StartVolume -> SettingRow(X, y, "Start-up volume", "Only ever lowers it", last) {
                Chips(DrivingChoices.START_LEVELS, s.startVolume, { if (it == DrivingChoices.LEAVE_IT) "Leave it" else "$it" }) { v ->
                    set { it.copy(startVolume = v) }
                }
            }
        }
    }
}

/** Whether "Driving" is listed in Settings: only when some row's feature is built. */
internal fun drivingListed(rows: Set<DrivingRow> = Built.DRIVING) = rows.isNotEmpty()

private const val X = 412
private const val Y0 = 150
private const val ROW = 72

