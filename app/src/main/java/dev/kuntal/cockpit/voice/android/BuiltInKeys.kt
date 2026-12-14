package dev.kuntal.cockpit.voice.android

import dev.kuntal.cockpit.BuildConfig

/**
 * Cloud keys compiled into the app from the git-ignored .env (app/build.gradle.kts), so the owner's demo build works with no setup on
 * the phone. A key pasted on the phone (kept in [SecretBox]) wins over these. Empty when the build had none.
 */
object BuiltInKeys {
    val openRouter: String? = BuildConfig.OPENROUTER_KEY.takeIf { it.isNotBlank() }
    val elevenLabs: String? = BuildConfig.ELEVENLABS_KEY.takeIf { it.isNotBlank() }
}
