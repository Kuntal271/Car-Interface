package dev.kuntal.cockpit.data

/**
 * The synthetic engine note's character (Sound > Engine sound). [Off] is the default: nothing is generated and no audio track is
 * open. The sound itself is made by sound/synth/EngineSynth from rpm, throttle, load and boost.
 */
enum class EngineStyle(val label: String) {
    Off("Off"),
    Sport4("Sport 4"),        // inline-4, raspy, a light whistle
    V8("V8"),                 // cross-plane burble, no turbo
    Rally("Rally"),           // turbo four: strong whistle, blow-off and overrun pops
}

object EngineSoundLevel {
    const val DEFAULT = 60
    const val MAX = 100
}
