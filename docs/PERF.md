# Performance and latency — targets, physics, and the render-path decision

## DECISION (owner, 2026-10-30)
Stay on Kotlin + Jetpack Compose; Android's own C++ engine (HWUI/Skia) does the drawing. Latency target is 10 ms, to be verified by measurement on the real unit. Gates below are therefore: app+GPU frame cost p99 <= 10 ms (hard), 5 ms as stretch goal; zero missed vsyncs; input-to-callback p99 <= 3 ms. Options B (Kotlin SurfaceView) and C (NDK C++) are held in reserve and are built only if Compose misses a gate on the unit. Touch-to-photon is reported (camera method), not gated: it is bounded by the panel refresh and touch sample rate.

Owner target (2026-10-30): "<5 ms, peak smoothness, maybe a lower-level language than Kotlin".

## 1. What <5 ms can and cannot mean

- Touch-to-photon (finger moves -> pixels change) cannot be <5 ms on this hardware, in any language. The chain is: touch controller scan (typically 60-120 Hz, i.e. 8-16 ms between samples) -> kernel -> InputDispatcher -> app -> render -> SurfaceFlinger composition -> panel scanout. Each hop that waits for vsync costs up to one whole frame, and a 60 Hz panel's frame is 16.7 ms. Realistic end-to-end on Android is a few frames. (The emulator reports a 60.000 Hz period; the real panel's refresh and touch report rate are measured in recon.)
- What IS achievable and is the right way to get "peak smoothness":
  1. Per-frame cost (app CPU + GPU) p99 <= 5 ms, so every vsync is hit with ~11 ms of headroom for SurfaceFlinger, vendor overlays and a hot-dashboard thermal throttle.
  2. Zero missed vsyncs over a 10-minute drive-cycle run (janky frames < 1%).
  3. Input delivered at the touch sample rate, not batched to vsync (`requestUnbufferedDispatch`), and gesture response computed at render time from the latest event.
  4. No GC or allocation in the frame path; no recomposition per frame.

## 2. Where the time actually goes (language is a small factor)

HWUI/Skia (C++) does the drawing for Views and Compose alike; Kotlin only records the draw commands. ART runs Kotlin ahead-of-time compiled (install, then `adb shell cmd package compile -m speed -f <pkg>`); its GC is concurrent with sub-millisecond pauses, so GC only hurts if we allocate per frame. The usual jank sources on cheap head units are fill rate (1280x800 @ 60 fps with translucent layers), memory pressure (2 GB RAM, vendor services), CPU contention from the vendor stack, and heat. None of those is fixed by switching language; all are fixed by rendering less per frame.

## 3. Render-path options

| id | stack | per-frame control | cost | notes |
|----|-------|-------------------|------|-------|
| A | Kotlin + Compose, draw-phase-only gauges (`drawWithCache` static layer + `drawBehind` dynamic layer, no recomposition per frame) | good | lowest | planned default |
| B | Kotlin + `SurfaceView` with our own render thread, Canvas/GLES, `Choreographer` vsync callback | very good | medium | removes Compose/View overhead from the Drive screen only |
| C | NDK C++ (or Rust) renderer in a `SurfaceView`: GLES 3.x (Vulkan only if the GPU/driver is solid), `AChoreographer` vsync, glyph atlas (SDF), batched draws, own input thread, Swappy-style frame pacing | maximum, deterministic | highest | worth it only if A and B miss the gate on the real unit |

Hybrid is the sensible end state if C is needed: Kotlin/Compose for launcher, lists, settings, media (not latency-critical); a native renderer only for the Drive/gauge surface; vehicle data crosses JNI at <= 60 Hz through a direct ByteBuffer (no per-frame JNI calls, no allocation).

## 4. Decision method: spike on the real unit, not opinions

Build the same Drive screen (tach arc + speed numerals + boost bar, driven by DriveCycle at 60 Hz) as A, B, C. Install each on the unit; run 10 minutes each with the engine running; record:

| metric | how | gate |
|--------|-----|------|
| app frame cost p50/p99 | `adb shell dumpsys gfxinfo <pkg> framestats` (reset first), plus Perfetto trace | p99 <= 10 ms (stretch 5 ms) |
| janky frames | same | < 1% |
| missed vsync | `dumpsys SurfaceFlinger --latency <layer>` | 0 over the run |
| input-to-callback | in-app: `SystemClock.uptimeMillis() - event.eventTime` in `onTouchEvent` | p99 <= 3 ms |
| touch-to-photon | 240 fps phone camera filming finger + screen, frame counting | reported, not gated (hardware-bound) |
| memory / heat | `dumpsys meminfo`, 30 min soak in a parked sunny car | PSS < 200 MB, no throttle collapse |

Pick the lightest option that passes. Emulator numbers do not count (host GPU, no thermals).

## 5. Rules that apply whatever we choose

1. Opaque full-screen background; no alpha layers over large areas; no blur, no shadows, no gradients across large areas.
2. Static gauge furniture (ticks, numerals, labels) rendered once to a bitmap/texture; per frame only needles/progress arcs/digits change; digits from a pre-built glyph atlas.
3. Frame loop allocates nothing: pre-allocated Paths/Paints/arrays; value smoothing in primitives.
4. Vehicle data -> UI at <= 20 Hz; interpolate visually between samples in the frame loop.
5. Keep the process light: no background work on the render thread's cores; raise render-thread priority with `Process.setThreadPriority(THREAD_PRIORITY_URGENT_DISPLAY)`.
6. Install-time: `cmd package compile -m speed -f dev.kuntal.cockpit` after every install; ship a baseline profile for the Compose parts.

## 6. Toolchain if C is needed

NDK + CMake via `sdkmanager "ndk;<version>" "cmake;3.22.1"` (about 1.5-2 GB; the Mac has ~18 GB free), `externalNativeBuild { cmake }` in :app, `minSdk 28`. Rust alternative: `cargo-ndk` + `android-activity`; skip unless the owner prefers it. Nothing is installed yet; the `:vehicle` module stays pure Kotlin because OBD parsing is not on the render path.

## Ford theme: what "super smooth" means in code (added with the Ford design pass)

The Ford theme adds gradients, glass, a tip glow, an ambient light and a boot animation. These are the rules that keep them inside the 10 ms frame budget:

1. Animate only transform and opacity, on layers that are already rasterised. Never animate blur, shadow, size, layout or clip paths per frame.
2. Gradients and glows are drawn once into bitmaps (`ImageBitmap` / cached `Brush`) and then only moved. The tach arc is one `drawArc` with a cached `sweepGradient`; per frame only the sweep angle and the tip rotation change.
3. Rpm, speed and boost are smoothed with a frame-rate-independent exponential filter (about 55 ms time constant) in the frame callback, not with animation objects. State is read in the draw phase (`drawBehind`), so a new value redraws one layer and never recomposes.
4. Entrance motion is capped: 460 ms, cards staggered 38 ms, first six columns only. No animation runs while a gauge is changing except the gauge itself.
5. Boot animation is pre-rendered (animated vector or frame sequence), never computed at runtime. It must not delay the launcher becoming interactive.
6. Quality tiers: Rich (all of the above) and Lite (no stagger, no ambient drift, solid cards, no tip glow). `FrameMetrics` samples the last 30 s; if more than 2 % of frames exceed 12 ms the app switches to Lite and says so in Diagnostics.
7. Escape ladder if Compose still misses the gate on the real unit: gauge as a Kotlin `SurfaceView`, then NDK GLES for the Drive screen only. Decided by measurement, not before.

What the design site proves and does not prove:

- Measured: scripting cost of one frame's data update, `tools/design.sh bench drive` (drive 0.03 ms mean, boost 0.16 ms mean, p99 0.5 ms in headless Chrome). It says the data-to-pixels logic is not the bottleneck.
- Not measured: GPU raster and compositing on the unit's SoC. Only `dumpsys gfxinfo` / Perfetto on the real Palm Bay 1000 can show that. The emulator (software GL) cannot.


## Measuring in the app (added with the Compose build)

`FrameMeter` (app/perf/) reads the platform FrameMetrics for every frame and keeps a rolling window of 600 frames. Two numbers per frame:
**total** (intended vsync to buffer swap: layout, draw, sync, command issue and GPU wait, the number the 10 ms gate applies to) and
**app-cpu** (animation + layout/measure + draw + sync: what the app itself costs, independent of the GPU). Every 5 s it logs
`n, total p50/p99/max, share over 12 ms, share missing the 60 Hz budget, app-cpu p50/p99/max, gate PASS/FAIL, mode` under logcat tag `CockpitPerf`.

    adb shell am start -n dev.kuntal.cockpit/.MainActivity --es screen drive --ez perf true
    adb logcat -s CockpitPerf:I        # also shown on screen as a PASS/FAIL overlay

Without adb: Settings > About > *Frame-time overlay* > On puts the same verdict on a line along the bottom of every screen
(`WAITING` until frames have been measured, then `PASS` / `FAIL`). The meter ignores the first 2.5 s after launch (cold start).

Gate: total p99 <= 10 ms and zero frames over 16.7 ms. `PerfGovernor` implements the fallback: two consecutive windows with more than
2 % of frames over 12 ms, and at least three such frames, drop telemetry to the UI from 20 Hz to 10 Hz (`PerfMode.Light`); three clean
windows (under 0.5 %) restore it. A window counts from 40 frames in 5 s, so a Home that draws once a reading and Light mode itself are judged.

What was done for it so far: telemetry values are read in leaf text/draw lambdas, so a 20 Hz sample recomposes only the strings that changed;
bars and the tach arc are drawn in the draw phase only; the tach's static layer is cached; Home is split into a static render layer and a live
one (app-cpu p50 5.7 -> 3.8 ms, p99 30.5 -> 12.2 ms with identical pixels); smoothing stops scheduling frames once a value has settled.

**Not yet known:** the real unit's numbers. The emulator is an arm64 Android 11 image on a Mac GPU through the emulator's GL translation, in a
debug build with a cold JIT: total p50 is 14-19 ms there, which says nothing about the head unit. First on-unit run: install a release build
(R8 on), run the command above on Drive and Home for a few minutes, and record the lines here.


## Findings of the performance review (branch review/perf, 2026-11-08)

Full evidence, commands and per-finding commits: `docs/reviews/perf.md`. Tools: `tools/perf/` (`README.md` there). All numbers are from the
Android 11 arm64 emulator on an Apple M2 host (host GPU), release build, AOT-compiled (`cmd package compile -m speed -f`), governor pinned,
interleaved A/B runs; the host was shared with other jobs, so every run records the load average and only paired ratios outside the spread are claimed.
They say what the app does and how much work it avoids, **not** what the Palm Bay's GPU and CPU will do.

What was cut, measured, pixels unchanged (parity.py: home/settings/apps 0 differing pixels, drive 5 px by at most 15/255):

| area | before | after |
|------|--------|-------|
| frames per second on an idle screen (no data source) | 1.0 (clock redrew the screen every second) | 0.0-0.1 |
| main-thread wake-ups per second, idle | 17.5 (`Flow.sample` ticker) | 2.9 |
| steady data (parked car, adapter connected): frames/s, process cpu | 16.9 fps, 95 ms/s (every sample repainted every bar) | 0.2-0.4 fps, 18 ms/s |
| Light mode on Drive: frames/s, process cpu | no reduction (gauges kept gliding at 60 fps) | x0.64 both (28 -> 18 fps, 180 -> 115 ms/s) |
| Drive UI-thread cost per frame, app-cpu p50 (JIT-only run) | 0.75 ms | 0.60 ms (paired x0.68) |
| overdraw, draws per pixel (Home / Drive / Apps / Settings) | 4.75 / 4.60 / 4.56 / 4.84 | 3.25 / 2.60 / 2.75 / 3.37 |
| Apps search, 300 apps, per keystroke (JVM) | 6.5 ms median, 124 ms max | 0.05 ms |
| cold start (compile state, not code): verify -> speed | 364 ms -> 281 ms | add one adb command to the install |
| OBD polling against an instant adapter | tight loop (PERF-10 in reviews/perf.md) | one cycle per 40 ms |

Not a problem (checked): Compose stability (all 46 restartable composables are skippable; `VehicleUiState` is "unstable" only because `:vehicle` has no
Compose compiler, and it is only ever passed inside a `State`), number formatting (about 7 us per telemetry sample on the JVM), GC (about 0.1 per second at
about 500 KB/s allocation while driving), APK size (2.2 MB, R8 + resource shrinking already on), threads (22-25 idle).

### The fallback ladder (what each step buys; the first two exist)

| step | what changes | status |
|------|--------------|--------|
| Full | 20 Hz data, 60 fps gauges | default |
| Light | 10 Hz data **and** gauges glide at 30 fps (skipped frames draw nothing) | implemented, measured: Drive cpu x0.64 |
| Flat | static layers rendered once into a texture (`--ez flatten true`) | implemented as a switch; no effect measurable on the emulator, decide on the unit |
| Lean (proposal) | no frame glows, no card sheen, no tach tip glow: about one draw per pixel less; visible but small change | not built |
| Still (proposal) | no gliding, gauges jump at 5-10 Hz: no animation frames at all | not built |
| SurfaceView / GLES gauge | existing escape hatch above | not built |

The governor should try Flat first (it does not change motion), keep it only if the share of frames over 12 ms falls by a fifth within two
windows, then Light, then Lean. Light is the only automatic step today.

## What to measure first on the real unit

Ordered; stop at the first step that fails. Commands and pass criteria are in `tools/perf/unit-checklist.md`.

1. **Facts** (30 s): Android version, ABI, `wm size/density`, refresh rate, GPU string, RAM, core count and max frequency, thermal zones.
2. **Compile ahead of time**: `adb shell cmd package compile -m speed -f dev.kuntal.cockpit`, then `tools/perf/coldstart.py` (verify vs speed).
   If start-up and the first minutes are janky only before this step, the answer is an install step, not code.
3. **Idle**: `bench.py --scenario static --noperf` on Home and Drive for two minutes: frames/s below 0.1, main wake-ups below 5/s, cpu below 20 ms/s.
4. **The gate** on the moving case (`--scenario sim`, Full): read app-cpu p50/p99 *and* total p99, per screen.
   app-cpu over 5 ms = CPU-bound; app-cpu fine but total over 10 ms = GPU/fill-bound.
5. **If GPU-bound**: `@full+flat` (static layers as textures) vs plain; `overdraw.py` / `setprop debug.hwui.overdraw show`; then `--perfmode light`.
6. **Apps with the real list**: fling, thread count below 40, search keystrokes without a stall.
7. **Real adapter**: engine on for five minutes on Drive; `top -H` to see whether the OBD thread, main or RenderThread is hot.
8. **Soak / thermal** (`soak.py`, 30 min, parked in the sun): PSS slope about 0, no frames over 16.7 ms after warm-up.
9. **If it still fails**: one Perfetto trace of the worst screen (sched, freq, gfx, view), then the ladder above.


## Second performance pass (2026-12-12): everything added since the first review

Scope: Meg (voice), YouTube Music / media sessions / library, the windowed app launch, trips, settings, volume, overlays.
Three code audits (findings MEG-01..09, MED-1..7, PERF-16..24), then fixes. Measured with `ScreenCostProbe`
(`./gradlew :app:testDebugUnitTest --tests '*ScreenCostProbe*' -PperfProbe=1`): every screen for 10 s of virtual time under
Robolectric, parked (`--ez freeze`) and driving (the recorded demo drive). JVM numbers, not the unit's; counts and ratios are what matter.

**Corrected 23 December 2026 (guard G-15): the driving figures below prove nothing about smoothness.** Nothing is drawn in that test
runtime by itself, and a view not drawn since it last asked for a frame does not ask again, so the probe saw no frame at all while
driving. The drive also ran on real time, not the test's, so only a few readings arrived. The parked figures leave out drawing too. The
probe is mended; what it finds now is under "What a screen does for each reading" at the end of this page.

Main-thread CPU per second, before -> after (parked / driving, both without drawing; the driving half is not to be relied on):

| screen | before | after |
|--------|--------|-------|
| Home | 10.5 / 2.6 ms | 6.4 / 1.2 ms |
| Drive | 6.4 / 0.7 ms | 2.2 / 0.4 ms |
| Car | 7.1 / 2.9 ms | 3.1 / 2.7 ms |
| Media | 4.6 / 2.9 ms | 2.9 / 2.4 ms |
| Phone, Maps, Apps, Settings, Trips, Parking, Sound, Diagnostics | 0.9-3.1 ms | 0.1-1.1 ms |

Layout passes on an idle screen: 0.1/s -> 0.0/s on every screen (as counted then, so possibly more). Meg, heard text to reply on screen: 0.2-5 ms for every command tested.

What was fixed, by cost on the unit (the probe cannot see the first four: they are binder calls and microphone work):

| id | was | now |
|----|-----|-----|
| MEG-01 | wake word: every 0.2 s audio buffer posted to the main thread (JSON parse + regex, 5/s, forever), free-form decoding | own mic loop off main, only a hit reaches main; recogniser limited to the wake phrases |
| MEG-02 | stopping the wake word joined its thread on main: up to ~200 ms frozen on every "Hey Meg" | stop returns at once; the thread releases the mic itself |
| MED-1/2 | media watcher: 3+ binder calls a second (metadata with artwork, whole queue), and without notification access a failing register every second | cached from the player's callbacks; position ticks only while playing and watched; access re-checked when the app comes to the front |
| PERF-20 | two volume polls, 2 binder calls a second, also in the background | system volume/mute broadcasts and on resume |
| PERF-16 | trip history (up to ~1 MB) parsed on the UI thread at every Trips and Standby visit; delete rewrote it on main | parsed once off main, served from memory, written in the background |
| PERF-17 | simulator kept running at 20 Hz behind Maps / YouTube Music for the trip recorder | recorder subscribes only for a real adapter |
| MED-4 | every Media visit rebound YouTube Music's library (up to 9 IPCs, 8 s wait on refusal) | loaded once per session, refusals remembered, one publish |
| MED-3 | Home re-recorded its whole static layer every second while music played | elapsed time and bar in the live layer |
| MEG-03 | ~40 regexes compiled per utterance | compiled once |
| MEG-04 | every partial transcript recomposed the whole shell | Meg's layer collects its own state |
| MEG-05 | Meg's speech model (~37 MB) loaded during cold start | after 5 s; TTS built on first use |
| PERF-18/19 | trip export written on the UI thread; adapter address reconnected per keystroke | IO thread; stored on pause/Done |
| PERF-21..24, MED-5..7, MEG-06..09 | smaller: per-drag binder calls, per-frame banner recomposition, 10 s standby timer when off, double start-up build, overlay allocations, contact re-reads | fixed |

Open, for the unit: the wake word's recogniser now only knows the wake phrases. It caught 11 of 12 recorded "hey meg" clips;
false wakes on ordinary speech and radio are untested. Check both in the car before relying on it.


## Third pass (2026-12-12): start-up, install and first visits

A CPU and allocation profile (JFR) of every screen under Robolectric found no app code that is still hot: the app's own methods are a
few percent of the samples, the rest is the framework. What is left is what a device feels and the probe cannot: start-up, first
visit to a screen while code is still interpreted, and install size.

- **Startup profile** (`app/src/main/baseline-prof.txt`): every app method is compiled ahead of time at install (profileinstaller,
  already a Compose dependency, installs it on a sideloaded APK too); the androidx and Compose rules ship with the libraries. Before
  this only the library rules were in the APK, so the app's own code ran interpreted until the phone compiled it in the background.
- **Demo trip history built on first use**, not while the app starts (about 1.2 ms on a fast JVM, tens of ms interpreted on a weak SoC).
- **APK size**: release 32.9 -> 22.4 MB (the wake word's native engine only for ARM; x86_64 is the emulator's, debug builds); the
  phone demo is 13.4 MB (64-bit ARM only). Less to install, verify and map.
- Not measured on a device: cold start before/after. On the unit: `tools/perf/coldstart.py` with a fresh install (no `cmd package
  compile`), once with the profile and once with `assets/dexopt` removed.


## What a screen does for each reading (guard G-15, 23 December 2026)

`ScreenWorkTest` runs with every test run and holds each screen to a limit, parked and driving. It opens the real app, gives it 60 readings
in virtual time, 21 a second, and draws every frame the app asks for. It counts, for each reading, frames drawn, composables run and memory
made on the main thread. Counts, not times: with 12 busy loops on 4 cores the frames and composables came out the same, and memory
within 1 KB.

| for each reading, driving | frames | composables run | memory | limit |
|---|---|---|---|---|
| Home | 1.0 | 6.2 | 40 KB | 3 frames, 12 composables, 80 KB |
| Drive | 1.6 | 1.0 | 46 KB | 3 frames, 4 composables, 80 KB |
| Diagnostics | 1.0 | 6.1 | 37 KB | 1.5 frames, 12 composables, 55 KB |
| every other screen | 0 to 0.1 | 0 to 0.6 | 15 to 19 KB | 0.3 frames, 2 composables, 30 KB |
| any screen, parked | 0 to 0.1 | 0 to 0.6 | 3 to 6 KB | 0.3 frames, 2 composables, 15 KB |

- **It fails when it should.** Reading the revs where the Drive screen is composed, instead of where they are drawn, took Drive from 1.0
  to 32.4 composables a reading, and the test failed naming them. Four small screens made slow on purpose stay in the test as a check.
- **It cannot see** slow code that makes no garbage, the GPU, or the app's own thinning of readings (they are put in after it). Those need the
  unit: `FrameMeter`, above.
- **Memory on screens that show nothing of the drive.** It was 20 KB a reading. About 4 KB of that was the overlays: any change in the fuel
  level re-armed their timer and listed the lanes again, on every screen. Now only the reading that raises the warning does
  (`aDriftingFuelLevelCostsNothing`). It helps most on the simulator, whose level moves at every reading; an adapter reports fuel in steps
  of 0.4 %, so in the car it moves far less often.
- Of the 16 KB left, an allocation profile puts about two thirds in the test itself (Robolectric, and names coroutines carry only in
  tests). About 5 KB, some 110 KB a second, would be made on a device too: Compose passing each reading to those that watch it, about half
  a KB for each. No single part stands out, so it is left. These shares come from about 200 samples and are rough.
- `ScreenCostProbe` (opt-in) prints the same counts with this machine's CPU time beside them.

## The whole-code audit (25 December 2026)

Every main file was read for bugs and wasted work, each finding was checked by a second reader, and 12 teams fixed what was confirmed.

**What the screens do for each reading did not change** (`ScreenCostProbe`, before and after): Home 1.02 and 1.02 frames, Drive 1.58 and
1.57, Diagnostics 1.00 and 1.00, memory within 0.5 KB. Maps and Split run 1.4 composables a reading instead of 0.6, inside their limit. Apps
went from 1.0 to 2.6, over its limit, and `ScreenWorkTest` caught it: the page ran again at every look at the clock for the typing lock. It
now runs again only when the lock changes: 0.0 composables a reading. The gains are in what that probe cannot see:

| work | before | now | held by |
|---|---|---|---|
| the route line on our map | the whole line sent again at every fix | at most 51 points a fix; the rest 3 times in 100 fixes | `RoadAheadTest` |
| an hour's drive in the trip history | the file written 13 times | 3 times at most; the checkpoint still keeps the drive every 15 s | `TripCheckpointTest` |
| the mileage since the last fill-up | every point of every trip, on the main thread | only trips across a fill-up, off the main thread | `FuelSplitTest`, `CarWatchQuietTest` |
| the adapter's conversation | partly on the main thread | off it, newest sample kept | `OffMainSourceTest` |
| the map library | loaded on the main thread at the first visit | off it, 15 s after the start | `MapPreloadTest` |
| the arc on a picture Home | all readings drawn again with every frame | in a layer of its own: none | `LayersTest` |
| the revs needle, revs steady | kept drawing | rests within a tenth of a degree | `SmootherGlideTest` |
| the governor | could not judge a screen that draws few frames | judges from 40 frames in 5 s | `PerfGovernorTest` |

**To be measured on a device; no test here can show them:**

- **How the map is drawn.** `MapLibreSurface` uses a TextureView, so each map frame, up to 30 a second, makes the app's window draw again
  too. A SurfaceView may be cheaper, but it is not clipped to the round corners. Not changed: compare both on the unit first.
- **The map is built again at every visit.** The road ahead now stands there until it is ready. Keeping the map alive would hold graphics
  memory on a 2 GB unit.
- A picture look kept as one layer at rest, and pictures sent to the GPU before they show: both spare GPU work only.
