# Review: team-home @ 3737aab, team-design @ 9fb48a6

Architect, 22 Dec. Looked for stale values behind another app, late answers, and two owners of one state. Both branches were merged with
each other in a scratch tree and tested there (JVM only). Two defects, each with a test that fails; nothing else found by reading.

## 1. Home: the "Display over other apps" offer runs out behind the app that caused it

`ui/shell/FrontAccess.kt:68`. The card now goes by itself after 20 s, and that clock runs while Cockpit is behind another app. The usual
way to get the offer is "play Kesariya" without the access: the card is raised, YouTube Music covers Cockpit at once, and 20 s later the
card is gone unseen. A driver who comes back after the song never sees it, and the same happens at the next song. Before this branch the
card waited.

**Fix (tried in the scratch tree: green, and home's own six tests still pass):** count only while Cockpit is on screen:
`lifecycle.repeatOnLifecycle(RESUMED) { delay(offerMs); expire() }`.

## 2. Design: "Your first drive" to a driver who has drives

`ui/screens/TripsScreen.kt:163`. The new empty card is shown whenever the filtered list is empty. With one drive from last month and the
Week tab chosen it says "Your first drive". The left card's "No trips yet" (:126) is wrong in the same case and was so before.

**Fix:** both cards ask `all.isEmpty()`; with drives but none this week, say "No drives this week".

## Merging

- Design merges cleanly with `f52e47a`. Home conflicts in `QuickControls.kt` only: keep the lead's `openSystem` and `setBluetooth`, and
  home's `start` through `AppStarts`.
- `AppStarts` is now the one way the shell opens other apps by touch. That makes it the place to cancel the "come back" timers of
  `health.md` item 4: one call there instead of one in each launcher.

## The tests

Into `DailyNoBlockerTest`, whose helpers they use. The second one is the control: it passes.

```kotlin
    private fun ctl(r: DailyRig) = MonkeyHarness::class.java.getDeclaredField("controller").apply { isAccessible = true }.get(r.m) as org.robolectric.android.controller.ActivityController<*>

    /** The offer is raised by a song that covers Cockpit: its clock must not run out behind that app. */
    @Test fun theOfferWaitsForTheDriverToComeBack() {
        FrontAccess.offerMs = SHORT_OFFER_MS
        val r = rig()
        UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE)             // SongStart.play, Cockpit still in front
        assertTrue("control: offered", OFFER in r.texts())
        ctl(r).pause().stop(); r.m.idle(DailyRig.SETTLE)                    // YouTube Music covers it
        r.pumpRealTime(SHORT_OFFER_MS * 2)
        ctl(r).restart().start().resume(); r.m.idle(DailyRig.SETTLE)
        assertTrue("back in Cockpit the offer is still there", OFFER in r.texts())
    }
    /** Control: the same way back within the time shows it. */
    @Test fun controlBackInTimeTheOfferIsThere() {
        val r = rig()
        UiStarts.blocked.value = true; r.m.idle(DailyRig.SETTLE)
        ctl(r).pause().stop(); r.m.idle(DailyRig.SETTLE); r.pumpRealTime(500)
        ctl(r).restart().start().resume(); r.m.idle(DailyRig.SETTLE)
        assertTrue(OFFER in r.texts())
    }
    @Test fun aWeekWithNoDrivesIsNotTheFirstDrive() {
        SettingsStore.get(app).update { Settings(spokenAlerts = false, demoData = false) }
        val r = DailyRig(MonkeyHarness(0).also { harnesses += it }).also { it.m.start("Trips") }
        val day = 86_400_000L; val then = System.currentTimeMillis() - 40 * day
        val d = androidx.lifecycle.ViewModelProvider(r.m.activity)[dev.kuntal.cockpit.CockpitViewModel::class.java].data.value
        d.trips.add(dev.kuntal.cockpit.data.TripRecord(then, then, then + 1_800_000, 12.0, 30.0, 70.0, null, null, emptyList(), emptyList()))
        r.m.idle(DailyRig.SETTLE)
        assertFalse("control: the old drive is there", "Your first drive" in r.texts())
        r.tapText("Week")
        assertFalse("one drive recorded, none this week", "Your first drive" in r.texts())
    }
```
