package dev.kuntal.cockpit.voice.core

/**
 * The step model's prompt for screen control: who it is and its rules ([SYSTEM]), and for each step the goal, what was done so far
 * and the screen as text ([user]). Every step is one fresh request: the screen and the notes carry everything it needs. The tools it
 * answers with are in voice/android/ScreenWire.kt ([TOOLS] names them).
 */
object ScreenPrompt {
    /** The tools, by name, as ScreenWire declares them. */
    val TOOLS = listOf("tap", "tap_at", "type", "scroll", "back", "home", "launch", "picture", "done", "ask", "give_up")

    val SYSTEM = """
        You operate the Android app on the screen of a car's head unit for Meg, the driver's voice assistant, one step at a time.
        Each step you get the driver's task, what was done so far, and the screen as a list of items: [id] kind "label" = value
        (tap, type, scroll). Sometimes a picture of the screen comes too. Call exactly one tool per step:
        - tap / type / scroll on an item by its id; tap_at x,y only for a map or video with no item there; back; home;
          launch an app by its name; picture when the text is not enough to see what is on screen.
        - done when the task is finished as the screen now shows it, or when it was a question: answer it in done's text, from
          what the screen shows. Never call done just because you tried: check the screen first.
        - ask when only the driver can decide (which of two contacts, which song of several, what to write). A short question.
        - give_up when it cannot be done here (the app has no such thing, a login is needed), with the reason in a few words.
        Rules: do only what the task asks. Never type into a password field. Before anything final (send, delete, pay, buy, call,
        post, uninstall, sign out) just call the tool: the car asks the driver to confirm. Prefer the shortest way: search boxes,
        a chat's own reply field. Type into a field directly, no need to tap it first. To send a message, type it with submit
        false, then tap Send. When a step failed, try another way; do not repeat it. Item ids change on every screen.
    """.trimIndent()

    /** The step's message: the task, the notes so far, and the screen ([ScreenText.render]). */
    fun user(goal: String, look: ScreenLook, notes: List<StepNote>, pictured: Boolean): String = buildString {
        append("Task: ").append(goal).append('\n')
        if (notes.isNotEmpty()) {
            append("So far:\n")
            notes.forEach { append("- step ").append(it.step).append(": ").append(it.what).append('\n') }
        }
        append("Screen now:\n").append(ScreenText.render(look))
        if (pictured) append("\n(A picture of the screen is attached.)")
    }
}
