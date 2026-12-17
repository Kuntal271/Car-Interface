# ADR-0008: A process-scoped VehicleHub plus a foreground service own the vehicle data and the trip counters

Status: Accepted; parts 1, 2, 4 and 5 built (see "As built"), part 3 not (fixes ARCH-01)

## Context
A launcher is stopped every time the owner opens Maps, Radio or the phone. Today the pipeline lives in `CockpitViewModel` behind
`WhileSubscribed(5_000)` twice, so polling stops about 10 s after `onStop`, the trip counters restart from zero, and driving done while another app
is in front is never counted (pinned by `LauncherBackgroundingTest`). The process can also be killed (about 2 GB RAM, vendor task killers, ACC cycles).

## Decision
1. `VehicleHub` (plain class, owned by `AppContainer`) collects the selected source in an application-scoped coroutine on a confined background
   dispatcher. It owns the `VehicleRepository`/`TripTracker` and publishes `StateFlow<VehicleSnapshot>`. The UI only collects; the 20 Hz sampling stays in the UI layer.
2. The hub's lifetime is the vehicle's, not the screen's: it runs while the ignition is on (adapter answers) and backs off to a slow probe when the engine
   is off, so the car battery is not drained.
3. A foreground service (`VehicleService`, type `connectedDevice`, low-importance notification) raises the process priority while the hub runs. It holds no
   logic: it starts/stops the hub with the process.
4. Trips are checkpointed every few seconds and on engine-off (`TripStore`: one small file), and restored on start. "Trip A" resets only when the owner resets it.
5. Settings changes restart the source only when `sourceKey` changes (unchanged), and a restart keeps the trip.

## Consequences
+ Correct trip counters; instant, non-stale first frame; recovery logic (backoff) keeps running while another app is in front.
+ Testable on the JVM with `FakeVehicleSource` and a test scope (no Android).
- A foreground service needs the `FOREGROUND_SERVICE` permission (normal, install-time), a notification channel and, on targetSdk >= 34, a foreground service
  type + permission. Head units often hide the notification shade; the notification is still required by the platform. Android 12+ limits starting it from
  the background (not an issue while the activity is in front, or from a BOOT_COMPLETED receiver).
- Battery: polling with the key off must stop. Needs an engine-off policy (no answer / rpm = 0 for N minutes -> slow probe), and a test on the car.
- More moving parts than a ViewModel; keep the service empty so it cannot grow logic.

## As built (December 2026)
Parts 1, 2 and 5: `VehicleHub` in `data/VehicleRepository.kt`, owned by `CockpitCore` (process-scoped; a real adapter is read with no
screen watching; the simulator stops when nobody watches). Part 3 (a vehicle foreground service) is not built: Meg's microphone
service keeps the process up in practice, and `MegService` starts the core when Android restarts it.

Part 4, as built:
- One small file, `files/trip-open.txt` (`TripCheckpointStore`), not a trip store of its own: a schema version, the wall time it was
  written, the adapter's source key, Trip A's counters, and the open trip as a trip record (the trips file's line format). Written
  through a temporary file that is synced and renamed. A damaged or newer-version file is deleted and logged, never half applied.
- Written every 15 s of driving (a kill loses at most that much; a few kB a write, about 1 MB an hour at most), at once when a trip
  ends or the engine goes off (the adapter is Lost), and on the activity's onStop and the Application's onTrimMemory. Always on the
  hub's IO dispatcher, never the main thread. The car team's five-minute checkpoint into the trip history stays as a second line.
- Read once when the process starts, before the first repository is built. Trip A goes on from the file whatever its age (it resets
  only when the owner resets it), for the same real adapter only. The open trip goes on if the file is at most 10 min old and the
  clock is set (a kill at the lights); the next part of the drive is joined to it (`TripJoin`) under its id. Otherwise, or if the car
  does not drive on within the 10 minutes, it is saved as a trip ending at its last checkpoint. The history replaces a trip by id, so
  a trip is listed once however often the process restarts.
- The simulator is never checkpointed, and a real adapter's Trip A is never applied to it.
- Also kept: the trip that ended last, for a minute, in case its history write (on its own thread) is cut off by a power cut right
  after engine-off; a quick restart puts it back (by id, so never twice). A Trip A reset is checkpointed at once, so a kill seconds
  after it does not undo it. A first failed attempt to reach the adapter after a restart does not end the carried trip (the adapter
  often still holds the dead process's connection); the ten minutes are counted from the drive, not from each restart.
- Not known across the gap: the distance driven while the process was dead is lost (nothing integrates across it), and the joined
  trip's chart puts the second part straight after the first.
