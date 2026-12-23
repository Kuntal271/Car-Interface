# Probes behind health.md

The tests that showed the breaks in `health.md`, run on `f52e47a`. They are red on purpose (all but the control), so they are kept here and
not in the test tree. Whoever fixes an item pastes its test into the named class, whose helpers (`say`, `over`, `settle`, `started`...) it
uses, and drops the `PROBE` prints. Robolectric hands started activities back newest first: check before and after, not the order.

## Into MegDailyTest (items 2, 4, 5, 7 and the pop-up note)

`music(on)` and `toCockpit` are in that class already; `toCockpit()` below is the same as a function.

```kotlin
private fun toGoogle() = started.filter { it.`package` == TaskSpecs.GOOGLE_MAPS }

    private class Acting(val base: Host) : MegHost by base {
        val acts = mutableListOf<dev.kuntal.cockpit.voice.core.CockpitAct>()
        override fun cockpit(act: dev.kuntal.cockpit.voice.core.CockpitAct): dev.kuntal.cockpit.voice.core.CockpitDid { acts += act; return dev.kuntal.cockpit.voice.core.CockpitDid.Done() }
    }
    /** An app in a pop-up window was closed with its own X: Cockpit never stopped, so nothing tells OpenedApps. */
    @Test fun goBackAfterAPopUpWasClosedIsCockpitsBack() {
        val hh = Acting(h); meg.host = hh; h.inFront = true
        OpenedApps.opened("com.google.android.youtube")
        val s = try { say("go back") } finally { OpenedApps.backInFront() }
        println("PROBE popup: '$s' acts=${hh.acts} started=$started")
        assertEquals(1, hh.acts.size)
    }
    /** Cancelled while the map looks the place up; the map then finds nothing. */
    @Test fun cancelledRouteMustNotOpenGoogleMaps() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        meg.cancel(); idle()
        h.map!!.unanswered!!(false); idle(1_000)
        println("PROBE cancel: ui=$ui said=${mouth.said} started=${started.map { it.dataString }} map=${h.map!!.did}")
        assertTrue("cancelled, yet Google Maps opened", toGoogle().isEmpty())
    }
    @Test fun cancelledRouteMustStopTheLookUp() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        meg.cancel(); idle()
        assertTrue("the look-up goes on: ${h.map!!.did}", "stop" in h.map!!.did)
    }
    @Test fun aMapNoticeOfAClosedTurnIsNotTheNextAnswer() {
        h.map!!.finds = null
        meg.begin(); ears.hear("navigate to nandi hills")
        settle { h.map!!.unanswered != null }
        idle(MegController.MAP_WAIT_MS + 1); over()                       // "still looking it up"
        meg.begin(); idle()                                              // a new turn is open when the map answers
        h.map!!.unanswered!!(false); idle()
        meg.cancel(); idle(10 * 60_000L)
        val s = say("volume 12")
        println("PROBE stale: $s")
        assertEquals("Volume 12.", s)
    }
    @Test fun aSongDoesNotCoverAnAppOpenedByTouch() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true); music(false)
        say("play kesariya"); over()
        h.inFront = false
        app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))  // what the dock does
        assertTrue("control: not back before the song plays", toCockpit().isEmpty())
        music(true); idle(5_000)
        assertTrue("Cockpit covers the app the driver opened", toCockpit().isEmpty())
    }
    @Test fun backToSplitDoesNotCoverTheNextThingAsked() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        h.shown = "split"; h.map!!.finds = false
        say("navigate to nandi hills"); over()
        println("PROBE split started=${started.map { it.dataString }}")
        h.inFront = false
        say("play lofi on youtube")
        assertTrue("control: YouTube asked", started.any { it.action == Intent.ACTION_SEARCH })
        assertTrue("control: Cockpit not started yet", toCockpit().isEmpty())
        mouth.finish(); idle(7_000)
        println("PROBE split2 started=${started.map { it.toString() }}")
        assertTrue("Cockpit covers YouTube", toCockpit().isEmpty())
    }
    private class Sighted(val base: Host) : MegHost by base {
        var sight: dev.kuntal.cockpit.voice.core.MapsSight = dev.kuntal.cockpit.voice.core.MapsSight.Idle()
        override val mapsSight get() = sight
    }
    @Test fun mapsGuidesEndsWhenGoogleMapsEnds() {
        val hh = Sighted(h); meg.host = hh
        h.map!!.finds = false
        say("navigate to nandi hills"); over()
        h.map!!.routing = null
        idle(60_000); Thread.sleep(5)
        hh.sight = dev.kuntal.cockpit.voice.core.MapsSight.Idle(System.currentTimeMillis())       // arrived: Maps took its notification down
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        println("PROBE where: " + say("how much time is left")); over()
        h.did.clear(); h.inFront = false; music(false)
        started; seen.clear()
        say("play kesariya"); over(); music(true); idle(3_000)
        println("PROBE song after arrival: started=$started did=${h.did}")
        val st = say("stop navigation")
        println("PROBE stop after arrival: '$st' did=${h.did}")
        assertFalse(st, "End navigation in Maps" in st)
    }
    @Test fun aShortCallIsNotSaidToHaveFailed() {
        var calling = false
        val m = MegController(app, MegParts(MegTurnTest.FakeEars(), mouth, wake, seeing, online = { true }, inCall = { calling })).also { it.host = h }
        m.inject("call mom"); settle { calls.isNotEmpty() }
        idle(1_000); calling = true; idle(3_000); calling = false            // rang, and was hung up within 8 s
        mouth.finish(); idle(MegController.CALL_CHECK_MS)
        println("PROBE call said=${mouth.said}")
        assertFalse(mouth.said.toString(), mouth.said.any { "didn't go through" in it })
    }
```

## Into SettingsDailyTest (items 1 and 6)

```kotlin
    @Test fun samePageTwice() {
        open("Home")
        say("open wake phrases"); settle { "“Hey girl”" in text }
        assertTrue("first time", "“Hey girl”" in text)
        Meg.get(app).cancel(); m!!.idle(400)
        m!!.tapDesign(200f, 120f); m!!.idle(400)                       // Display
        assertFalse("on Display now", "“Hey girl”" in text)
        val s = say("open wake phrases")
        settle { "“Hey girl”" in text }
        println("PROBE settings: $s -> wake page shown=${"“Hey girl”" in text}")
        assertTrue("she said '$s'", "“Hey girl”" in text)
    }
    @Test fun whatIsPlaying() {
        store.update { it.copy(demoData = true) }
        open("Home")
        val host = Meg.get(app).host!!
        println("PROBE host: chat=${host.playing()} facts=${host.playingFacts()} car=${host.car()} clock=${host.clockSet()}")
        assertTrue("the app's host hands on the player's facts", host.playingFacts() != null)
    }
```

## Into ShellDailyTest (item 3)

```kotlin
    @Test fun controlNightInFront() {
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        SettingsStore.get(app).update { Settings(spokenAlerts = false, nightLook = dev.kuntal.cockpit.data.NightLook.Never) }
        val r = rig("Home", noBoot = true)
        r.say("turn on night mode"); r.meg.cancel(); r.idle(400)
        val b = r.say("turn off night mode")
        println("PROBE night in front: '$b'")
        assertEquals(dev.kuntal.cockpit.data.NightLook.Never, SettingsStore.get(app).flow.value.nightLook)
    }
    @Test fun nightOnThenOffBehindMaps() {
        shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        SettingsStore.get(app).update { Settings(spokenAlerts = false, nightLook = dev.kuntal.cockpit.data.NightLook.Never) }
        val r = rig("Home", noBoot = true)
        r.toBackground()
        val a = r.say("turn on night mode"); val s1 = SettingsStore.get(app).flow.value.nightLook
        r.meg.cancel(); r.idle(400)
        val b = r.say("turn off night mode"); val s2 = SettingsStore.get(app).flow.value.nightLook
        println("PROBE night: '$a' -> $s1; '$b' -> $s2")
        assertEquals("he said '$b'", dev.kuntal.cockpit.data.NightLook.Never, s2)
    }
```
