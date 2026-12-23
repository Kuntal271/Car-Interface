package dev.kuntal.cockpit.data

/** "Louder with speed" (backlog 8): how much the music rises with the road. */
enum class SpeedVolume(val label: String) { Off("Off"), Low("Low"), High("High") }

/** Meg's ears (backlog 0): the phone's own recogniser (the default; no audio leaves it for a speech company) or the best online one. */
enum class Hearing(val label: String) { Phone("Phone"), Best("Best (online)") }

/** A row of Settings > Driving (backlog 6), each the setting of a feature built by another item. */
enum class DrivingRow { SpeedReminder, BreakReminder, LouderWithSpeed, StartVolume }

/**
 * Which rows have their feature merged: a row whose feature is not in the build stays hidden, so no switch does nothing (the wave-1
 * rule). The one place to change when backlog 7 (speed and break reminders), 8 (louder with speed, start-up volume) or 0 (hearing)
 * lands: add its rows here, in the same commit as the feature.
 */
object Built {
    val DRIVING: Set<DrivingRow> = setOf(
        DrivingRow.SpeedReminder, DrivingRow.BreakReminder,             // backlog 7 (team car: data/DriveReminders.kt, CarWatch)
        DrivingRow.LouderWithSpeed, DrivingRow.StartVolume,             // backlog 8 (team media)
    )
    const val HEARING: Boolean = true
}

/** The choices of Settings > Driving and what a stored value may be. Speeds are stored in km/h whatever the screens show. */
object DrivingChoices {
    const val OFF = 0
    /** Speed reminder limits as the driver picks them, in km/h ... */
    val SPEED_KMH: List<Int> = listOf(OFF, 60, 80, 100, 120)
    /** ... and as round figures in mph (stored as their km/h, so a later switch to km/h shows the same limit, not a new one). */
    val SPEED_MPH: List<Int> = listOf(OFF, 40, 50, 60, 75)
    val BREAK_HOURS: List<Int> = listOf(OFF, 2, 3)
    const val DEFAULT_BREAK = 2
    /** Start-up volume: -1 leaves it as it was; otherwise a level of the unit's 30-step scale. */
    const val LEAVE_IT = -1
    val START_LEVELS: List<Int> = listOf(LEAVE_IT, 8, 12, 16, 20)
    const val MAX_LEVEL = 30
    private const val MIN_LIMIT_KMH = 30
    private const val MAX_LIMIT_KMH = 200

    /** The limits to offer, stored values in km/h, in the unit the screens show. */
    fun speedChoices(u: SpeedUnit): List<Int> = if (u == SpeedUnit.KMH) SPEED_KMH else SPEED_MPH.map { mphToKmh(it) }

    fun mphToKmh(mph: Int): Int = Math.round(mph * Units.KM_PER_MILE).toInt()

    /** A stored limit as the driver reads it: "Off", "100", or round mph ("60" for 97 km/h). */
    fun speedLabel(kmh: Int, u: SpeedUnit): String =
        if (kmh == OFF) "Off" else Math.round(Units.speed(kmh.toDouble(), u)).toInt().toString()

    fun cleanSpeed(kmh: Int): Int = if (kmh == OFF || kmh in MIN_LIMIT_KMH..MAX_LIMIT_KMH) kmh else OFF
    fun cleanBreak(h: Int): Int = if (h in BREAK_HOURS) h else DEFAULT_BREAK
    fun cleanStart(level: Int): Int = if (level == LEAVE_IT || level in 0..MAX_LEVEL) level else LEAVE_IT
}
