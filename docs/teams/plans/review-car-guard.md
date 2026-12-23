# Review: team-car @ 06c70e5 (parking), team-guard @ 0be7fe7

Architect, 22 Dec. Looked for stale values, late answers and two owners of one state. Four defects in parking, each with a test that
fails; none found in guard. JVM only. Paths are under `app/src/main/java/dev/kuntal/cockpit/`.

## Parking

1. **"Level 3" is lost.** `CockpitViewModel.kt:83` stamps the spot with the time the trip was *saved*, about three minutes after the car
   stopped. "Remember I parked on level 3", said on getting out, is then older than the spot, and "where did I park" leaves it out. Before
   this branch the note was the answer. **Fix:** stamp with the trip's own end: `onTripSaved = { t -> Parking.tripEnded(..., t.endMs) }`.
2. **"0 metres from here" after walking away.** `CockpitApp.kt:433` asks `LocationFeed.lastKnown()`, which prefers the last fix it
   followed, however old: the parking spot itself. The driver was 270 m away. **Fix:** `fresh(Parking.MAX_FIX_AGE_MS)`, which gave 267 m in
   the same test; with no fresh fix the distance is left out, as the reply already allows.
3. **The spot before last, after a power cut.** A trip still open when the unit loses power is closed at the next start by
   `VehicleHub.restore()`, which adds it to the history without `onTripSaved`. The spot of the drive before stays, though the car has moved.
   **Fix:** in that branch clear the spot. Do not note the position at the restart: on a phone it may be somewhere else.
4. **"I've forgotten where you parked", and it has not.** With no screen hosting her, `ForgetParked` (`voice/android/MegEffects.kt:109`)
   does nothing and still counts as done. **Fix:** go through `withHost`, so she says the app is closed.

Read, not tested: with an OBD adapter nothing holds the GPS during a drive unless the map or screen control does. A fresh fix at the end of
the trip then depends on another app using the GPS, and without one the spot is always cleared. Car should decide whether to hold the GPS
while a trip is open.

## Guard

Nothing to report. The old command's result is dropped at a barge-in, the call check stops at the first sign of a call, the rest of a request
moves with a repeated question, and only the planner reads the new percent code for the volume.

`watchTheCall` is also item 7 of `health.md`, which went to meg: take one of the two.

## Merging (against the lead's branch as fetched at 22:46)

- Car conflicts in `CockpitApp.kt`. `ParkedHost` is found by a cast on the host (`MegKnows`, `MegEffects`), so whoever resolves it must keep
  `ParkedHost by parking` on the host, or parking goes quiet with no compile error.
- Guard conflicts in `HindiWords.kt`, `LocalGrammar.kt` and `MegClaims.kt`.

## The tests

Into `TripCheckpointTest`:

```kotlin
    /** The unit loses power with the ignition: the trip is closed at the next start, from its checkpoint. */
    @Test fun aTripClosedAtTheNextStartDoesNotLeaveTheSpotOfTheTripBefore() = drive {
        val first = start(FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 60.0 }))
        pass(12 * 60_000L)
        first.kill()
        jump = 11 * 3_600_000L                                       // the next morning
        val yesterday = ParkedSpot(LatLon(12.9, 77.5), 1_000)        // where it was left before that drive
        val store = MemoryParkedStore(yesterday)
        val life = CoroutineScope(coroutineContext + Job().also { alive += it })
        val trips = FileTripStore(tripsFile)
        val src = FakeVehicleSource(virtualClock(), periodMs = 1_000, speedKmh = { 0.0 }, connectDelayMs = 2_000)
        var told = 0
        val hub = VehicleHub(
            life, MutableStateFlow(adapter), { s, a -> VehicleRepository(src, simulated = false, startTrip = a).states() }, trips,
            StandardTestDispatcher(testScheduler), recorder = TripRecorder(wallNow = { wall() }, nextId = { wall() }),
            checkpoints = TripCheckpointStore(openFile) { bad += it }, wallNow = { wall() },
            onTripSaved = { told++; Parking.tripEnded(store, null, wall()) },          // no fresh fix: the old spot must go
        )
        life.launch { hub.states.collect { } }
        pass(60_000)
        assertEquals("control: the drive is in the history", 1, history().size)
        assertNull("the car has moved since: 12 km", store.get())
    }
```

Into `CarDailyTest`:

```kotlin
    private val spot = dev.kuntal.cockpit.data.LatLon(12.9716, 77.5946)

    /** Her notes: "remember I parked on level 3", said as the driver gets out; the trip is saved only after three minutes at rest. */
    @Test fun theLevelSaidOnGettingOutIsStillTold() {
        val core = dev.kuntal.cockpit.CockpitCore.get(app)
        val f = java.io.File(app.filesDir, dev.kuntal.cockpit.data.Parking.FILE)
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setLastKnownLocation("gps", loc(spot, 0))
        val saved = System.currentTimeMillis(); val stopped = saved - 180_000L
        @Suppress("UNCHECKED_CAST")
        val hook = dev.kuntal.cockpit.data.VehicleHub::class.java.getDeclaredField("onTripSaved").apply { isAccessible = true }.get(core.hub) as (dev.kuntal.cockpit.data.TripRecord) -> Unit
        hook(dev.kuntal.cockpit.data.TripRecord(1, stopped - 1_200_000, stopped, 9.0, 30.0, 60.0, null, null, emptyList(), emptyList()))
        val got = dev.kuntal.cockpit.data.FileParkedStore(f).get()
        val note = dev.kuntal.cockpit.voice.core.Memo(1, stopped + 20_000, "I parked on level 3")
        fun told(atMs: Long) = dev.kuntal.cockpit.voice.core.Planner.plan(
            dev.kuntal.cockpit.voice.core.MegCommand.Recall(dev.kuntal.cockpit.voice.core.MemoryPhrases.PARK),
            dev.kuntal.cockpit.voice.core.PlanContext(dev.kuntal.cockpit.voice.core.Lang.En, parked = { dev.kuntal.cockpit.voice.core.ParkedFacts(spot.lat, spot.lon, atMs, 270) }, memos = { listOf(note) }, nowMs = { saved + 1_500_000 }),
        ).toString()
        assertTrue("control", "evel 3" in told(stopped))
        assertTrue(told(got.atMs), "evel 3" in told(got.atMs))
    }

    private fun loc(p: dev.kuntal.cockpit.data.LatLon, ageMs: Long) = android.location.Location("gps").apply {
        latitude = p.lat; longitude = p.lon; time = System.currentTimeMillis() - ageMs
        elapsedRealtimeNanos = (android.os.SystemClock.elapsedRealtime() - ageMs) * 1_000_000
    }

    /** The driver walked off with the phone; the GPS had stopped at the car. */
    @Test fun howFarIsFromWhereTheyAreNow() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val lm = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(lm).setLocationEnabled(true); shadowOf(lm).setProviderEnabled("gps", true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(60))
        val feed = dev.kuntal.cockpit.source.LocationFeed(app)
        feed.hold("nav"); shadowOf(lm).simulateLocation(loc(spot, 0)); idle()
        assertEquals("control: the feed follows", spot.lat, feed.fix.value!!.lat, 1e-6)
        feed.release("nav")
        val store = dev.kuntal.cockpit.data.MemoryParkedStore(); dev.kuntal.cockpit.data.Parking.tripEnded(store, spot, System.currentTimeMillis())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(25))
        shadowOf(lm).setLastKnownLocation("gps", loc(dev.kuntal.cockpit.data.LatLon(12.9740, 77.5946), 1_000))     // 270 m north
        val asWired = dev.kuntal.cockpit.ParkingHost(store) { feed.lastKnown() }.parked()!!.metres
        val fresh = dev.kuntal.cockpit.ParkingHost(store) { feed.fresh(dev.kuntal.cockpit.data.Parking.MAX_FIX_AGE_MS) }.parked()!!.metres
        assertEquals("control", 267.0, fresh!!.toDouble(), 5.0)
        assertEquals(267.0, asWired!!.toDouble(), 5.0)
    }

    /** No screen hosts her (Android destroyed the activity): nothing can be forgotten, so she must not say it was. */
    @Test fun forgottenIsOnlySaidWhenItIs() {
        device(demo = false)
        val store = dev.kuntal.cockpit.data.MemoryParkedStore(dev.kuntal.cockpit.data.ParkedSpot(spot, 1_000))
        val parking = dev.kuntal.cockpit.ParkingHost(store) { null }
        meg.host = object : Host(CarHost(data, { live }, { canbox }, { now }, { zone })), dev.kuntal.cockpit.voice.core.ParkedHost by parking {}
        meg.host = null
        val s = say("forget where I parked")
        assertTrue(s, store.get() == null || "forgotten" !in s)
    }
```
