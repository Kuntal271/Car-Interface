# ADR-0016: Meg reads and operates other apps through an accessibility service

Status: Accepted (owner decision, 2026-12-17: "I want full screen control")

## Context
Meg acts only through Cockpit's own controls (ADR-0015). She cannot read another app's screen: she knows only the routes she started,
not what Google Maps shows, and she cannot reply in WhatsApp, pick a song from a list in YouTube Music, or change a setting in Android's
own Settings. The owner wants what desktop agents now do (OpenAI's Skydive, December 2026): see the screen and operate any app by voice.

The head unit runs Android 11. An accessibility service there can read every app's window as a tree of labelled items, act on them
(click, set text, scroll, Back, Home), make gestures anywhere, and take a screenshot (API 30). Meg's chat model accepts images.

## Decision
- One `AccessibilityService` in Cockpit (`ScreenService`) implements `ScreenHands` (voice/core/ScreenContract.kt). The loop that
  decides what to do is pure Kotlin in voice/core, sees only `ScreenLook` and sends only `ScreenAct`, so it is tested on the JVM with
  recorded screens.
- She reads the item tree first: it is exact, small (1–2 thousand tokens a screen) and instant. A screenshot is taken only when the tree
  says too little (a map, a video, a game) and goes to the same model.
- A task runs look → one act → settle → look, up to a step cap. It stops at once on "Meg, stop", the overlay's stop button, the driver
  touching the screen, a blocked app, or the cap; she then says what she did and what is left.
- She asks by voice before any act that cannot be undone: sending, deleting, paying, buying, calling, posting, uninstalling, signing out.
- Never read or typed into: password fields. Never entered: the apps on the blocked list (payment and banking apps by default; the
  driver can change it). Both the loop and `ScreenHands` check, so one bug cannot get past.
- Allowed while the car moves by default (the driver touches nothing); a setting turns that off.
- The overlay shows which app she is in, the step, what she is doing, a highlight on the item she is about to act on, and a stop button.
- The phone demo carries the service only in the -media build (Play Protect is paused for it anyway), like the notification listener.

Also in this round, without the accessibility service: she is told which Cockpit screen is open and its key figures, the current
settings, more about what is playing (the app, the position, what is next), and Google Maps' next turn, distance and ETA from its
navigation notification, so she knows a route the driver started by hand and when it ends.

## Consequences
+ Meg can do what any app on the unit can do, by voice, and answer about what any app shows.
+ ADR-0015's "Meg only knows routes she started" no longer holds while Maps navigates with Notification access granted.
- What is on screen leaves the unit for the model provider (through OpenRouter). Password fields and blocked apps never do.
- A one-time switch in Android's Accessibility settings, behind a strong system warning; Android 13+ phones (the S24) also need
  "Allow restricted settings" in the app's info page because the app is sideloaded.
- Each step waits for the screen to settle and for the model: a few seconds a step, slower than a desktop agent with a live video feed.
- Apps that hide their content from accessibility services or forbid screenshots (banking, some streaming apps) cannot be operated.
