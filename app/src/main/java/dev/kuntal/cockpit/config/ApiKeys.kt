package dev.kuntal.cockpit.config

import dev.kuntal.cockpit.BuildConfig

/** The cloud services the app talks to, each with the .env name its key is given under. */
enum class ApiKey(val envName: String) {
    OpenRouter("OPENROUTER_API_KEY"),
    ElevenLabs("ELEVENLABS_API_KEY"),
    Deepgram("DEEPGRAM_API_KEY"),
}

/**
 * Every API key the app uses, from one place. The keys live in the git-ignored `.env` at the repository root (template:
 * `.env.example`); the build compiles them in (app/build.gradle.kts) and the app reads them here, so nothing is typed, pasted or
 * copied on the phone. A key the build did not have reads as null, and the feature says so instead of failing silently.
 */
object ApiKeys {
    fun get(k: ApiKey): String? = built(k).trim().takeIf { it.isNotEmpty() }

    fun has(k: ApiKey): Boolean = get(k) != null

    private fun built(k: ApiKey): String = when (k) {
        ApiKey.OpenRouter -> BuildConfig.OPENROUTER_API_KEY
        ApiKey.ElevenLabs -> BuildConfig.ELEVENLABS_API_KEY
        ApiKey.Deepgram -> BuildConfig.DEEPGRAM_API_KEY
    }
}
