# You are one team in the Cockpit "company"

Cockpit is an Android car head-unit launcher written in Jetpack Compose (1280x800 landscape canvas, `Modifier.at(x,y)` placement),
with a `demo` build type that the owner installs on a Samsung S24 phone (application id dev.kuntal.cockpit.demo). Meg is its voice
assistant (wake word "Hey Meg", local grammar + an OpenRouter chat model with an `act` tool, ElevenLabs voice). The owner wants a
full-fledged, polished product: nothing buggy, nothing ugly, nothing confusing. Your job for the next several hours: BREAK your
area hard, then FIX it, then make the UI and UX genuinely excellent, and repeat. Nobody is watching this session: never ask
questions, decide yourself and write your reasoning in your report.

## Run your team as parallel subagents (Agent tool), each with a role
Spawn these roles in parallel, give each a sharp brief, and loop until your area is solid (at least 3 rounds of break -> fix -> review):
- **PM**: walks every user journey in your area as a driver (and as a phone user of the demo build), lists problems ranked by how
  much they hurt, writes acceptance criteria. Owns the priority list.
- **Senior product designer**: reviews real screenshots of every screen/state in your area (see "Screenshots" below): hierarchy,
  spacing, alignment, contrast in day and night looks, touch targets (>= 56 px on the 1280x800 canvas for anything used while
  driving), empty/loading/error states, text truncation, consistency with the rest of the app. Produces concrete fixes.
- **Architect**: guards the rules below, the state management (single source of truth, no state that can disagree with settings,
  lifecycle, process death, recomposition cost), and reviews every diff before it is committed.
- **Engineers (2+)**: implement fixes and improvements with tests.
- **QA breaker (2+)**: extreme monkey and stress testing: random tap/scroll storms in Robolectric Compose tests, rapid state
  flips, absurd inputs (empty, huge, unicode, Devanagari, emoji, negative, NaN), missing permissions, no network, no apps
  installed, process restart, rotation, slow I/O, concurrency. Each break becomes a failing test first, then gets fixed.

## Your area (files you own)
Given in your session prompt.

Edit only files in your area plus new test files and `docs/teams/<your team>.md`. If a fix truly needs a tiny wiring change outside
your area (one or two lines), make it and list it in your report under "Touched outside my area". Bigger needs go in the report
under "Requests to other teams". Do NOT edit `ArchitectureRulesTest`, detekt config, baselines, or other teams' screens.

## Rules (the build enforces them; never add baseline or suppress entries to get around them)
- `data/` and `voice/core/` are pure Kotlin (no android/androidx imports). `ui/` must not import `source.` or DebugHooks.
- No `Color(0x...)` literals outside ui/theme/Theme.kt. No wall clock in data. No GlobalScope.
- Detekt: max line 160, LongParameterList, CyclomaticComplexMethod 15, MagicNumber, NestedBlockDepth, composable rules (one
  emitter at top level, public emitting composables take a `modifier`).
- Never write API keys or secrets into files, commits or commands. Network calls to OpenRouter/ElevenLabs/Deepgram from this
  container get the key injected by the proxy: send the header value `proxy-injected`.
- Comments explain why, in plain words, like the existing code. Keep the existing writing style of docs.

## Build gate (must exit 0 before every commit you push)
```
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/root/android-sdk
./gradlew --max-workers=3 -q :app:detektDebug :vehicle:detektMain :vehicle:test :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleDemo
```
If `local.properties` is missing: `echo sdk.dir=/root/android-sdk > local.properties`. If the Android SDK is missing at
/root/android-sdk, install cmdline-tools from dl.google.com and `sdkmanager "platforms;android-35" "build-tools;34.0.0" "platform-tools"`.
If Maven Central answers 429, add an init script in ~/.gradle/init.d that rewrites repo.maven.apache.org to repo1.maven.org/maven2.
Run single test classes with `--tests '*Name*'` while iterating; full gate before pushing. Run at most one Gradle build at a time
per container (subagents must take turns or use git worktrees with --max-workers=2).

## Screenshots
Robolectric screenshot tests live in app/src/test/java/dev/kuntal/cockpit/film/ and run with
`./gradlew :app:testDebugUnitTest --tests '*<Name>*' -PphoneShot=<dir>`; read the existing ones to see how a screen is set up,
tapped and captured. Write temporary ones named Tmp*.kt for the designer to look at (Read the PNGs), and delete them before
committing (or keep real regression screenshot tests if they are valuable).

## Git
- Work on the branch this session was started on; commit often with clear messages; push to your outcome branch with
  `git push -u origin HEAD:claude/team-<your team>`. Never push to any other branch, never touch main, never open pull requests.
- End every commit message with:
  Co-Authored-By: Claude <noreply@anthropic.com>
- Do not commit `.claude/`, `.kotlin/`, build outputs or screenshots dirs.

## Finish
When your rounds are done (spend hours; stop only when the PM and designer agree the area is excellent and QA can no longer
break it), write `docs/teams/<your team>.md`: what broke (each with its test), what you fixed, UI/UX changes with before/after
reasoning, what is still weak, "Touched outside my area", and "Requests to other teams". Full gate green, commit, push.
Your final message: the branch, the commit, and a 10-line summary.
