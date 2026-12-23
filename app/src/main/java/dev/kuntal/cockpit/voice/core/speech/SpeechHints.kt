package dev.kuntal.cockpit.voice.core.speech

/**
 * Names the recogniser is told to expect: places around Bengaluru and artists people ask for. In heavy noise they took the right
 * command from 69 to 74 in 100 (docs/SPEECH.md). The same fixed list for everyone: nothing of the driver's (contacts, apps, places
 * they went) is sent, and contact names were measured to add nothing on top.
 */
object SpeechHints {
    val ALL = listOf(
        "Indiranagar", "Koramangala", "Whitefield", "Marathahalli", "Silk Board", "HSR Layout", "Electronic City", "Jayanagar", "Hebbal",
        "Yelahanka", "Malleshwaram", "Rajajinagar", "BTM Layout", "Bellandur", "Kempegowda International Airport", "Jayadeva Hospital",
        "Majestic", "Banashankari", "Mysore", "Nandi Hills",
        "Arijit Singh", "A R Rahman", "Lata Mangeshkar", "Kishore Kumar", "Coldplay", "Tum Hi Ho", "Kesariya", "Shreya Ghoshal", "YouTube Music",
    )
}
