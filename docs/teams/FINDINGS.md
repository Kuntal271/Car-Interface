# Confirmed findings to fix

From the two review runs on 14 Dec: 15 breakers wrote failing tests, then a skeptic tried to refute each one; 15 architects each reviewed
the code through one lens, then a skeptic verified. Only findings that survived the skeptic are listed: 37 breaker and 39 architect.
The usage limit stopped the skeptics for the other areas (stores, cloud voice, Home layout, wake word, alerts, threads, stress,
vehicle; and the architects for resilience, voice harness, UI, driving UX, persistence, networking, security, testing, build,
structure, hacks). Those unverified findings are not listed here.

**They were found on the code before the team merges.** Check each one still reproduces on the integration head before fixing it;
several (the quick panel's Night dimmer, HOME closing the quick panel) are already fixed there. The failing tests the breakers wrote
live in their worktrees and are not in the repo: write the test again in your own suite from the description.

## meg (24)

- **[data-loss]** 'Tell Mom I got the oil changed' logs an oil change instead of sending the message  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt:55 (talk() tries ServicePhrases before MessagePhrases) + ServiceTalk.kt:62 (any done-word plus an item word anywhere in the sentence counts)  
  Fix idea: Try MessagePhrases (and MemoryPhrases.remember) before the Car/Service phrase books, or have ServicePhrases reject sentences that start with a message or remember verb  
  Test name used: `tellMomIGotTheOilChangedIsAMessageNotAServiceLog`

- **[data-loss]** A question ('Did you check the oil?') or a puncture ('I got a puncture, find a tyre shop') resets the service log  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt:62 (bag-of-words match: 'did'/'got'/'had' count as done and 'tyre' anywhere is the item; NOT_DONE lacks 'did you', 'puncture', 'find', and so on)  
  Fix idea: Match anchored patterns ('<item> (change )?done', 'got the <item> <past participle>'), and treat 'did you'/'do'/'find'/'puncture' as not-done  
  Test name used: `aQuestionAboutTheOilDoesNotLogAnOilChange / findATyreShopIGotAPunctureDoesNotLogATyreRotation`

- **[wrong-state]** 'Tell Rahul to fill 20 litres of petrol' logs a 20 L fill-up instead of messaging  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt:50-53 (fill() accepts a fuel word and 'N litres' anywhere) reached first via LocalGrammar.kt:55  
  Fix idea: Run MessagePhrases before CarPhrases, or reject fill() when the sentence starts with tell/message/remember  
  Test name used: `tellRahulToFillPetrolIsAMessageNotAFillUp`

- **[wrong-state]** A fill-up followed by 'and then navigate to the office' silently drops the navigation  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt:19 (controls(s), including the whole-sentence CarPhrases.fill and ServicePhrases, runs before multi(s))  
  Fix idea: Try multi() before the bag-of-words phrase books, or make fill()/ServicePhrases refuse sentences that contain a RX_JOIN followed by a STARTER  
  Test name used: `aFillUpAndThenNavigationKeepsTheNavigation`

- **[wrong-state]** 'mobile nahi, office' calls the mobile number  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/Planner.kt:184 (the first stored number whose type word appears anywhere in the answer wins; negation is ignored)  
  Fix idea: Drop type words followed by nahi/not/'not the' (or preceded by 'not'), and prefer the last type word mentioned  
  Test name used: `mobileNahiOfficeCallsTheOffice`

- **[minor]** 'Open Maps and open Spotify side by side' tries to open an app called 'open spotify'  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/SplitTalk.kt:19-24 (the second APP group has no optional OPEN verb)  
  Fix idea: Allow $OPEN before the second $APP too (or strip a leading open/show/launch from each name)  
  Test name used: `openTwoAppsSideBySideNamesTheApps`

- **[minor]** Trailing-filler stripping eats song words: 'Play Right Now' searches for 'right'  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt:91-94 with TRAILING at :272 ('now', 'na', 'yaar', 'meg' stripped from any utterance, song names included)  
  Fix idea: Strip only the politeness fillers (please/plz) globally, and drop 'now'/'na'/'yaar' only after a fixed-phrase command fails to match  
  Test name used: `playRightNowPlaysTheSong`

- **[minor]** 'Okay Meg' as an answer is not a yes (normalises to empty), while 'yes Meg' is  
  Where: app/src/main/java/dev/kuntal/cockpit/voice/core/LocalGrammar.kt:88 and :270 (LEADING contains 'ok meg'/'okay meg'/'hey'; the whole answer is stripped to empty and parseAnswer returns null at :66)  
  Fix idea: In parseAnswer, check the raw lower-cased answer (and the answer without the wake name) against YES/NO before full normalisation  
  Test name used: `okayMegIsAYes`

- **[wrong-state]** Mic allowed later in system settings: MegService is never started when the app comes back  
  Where: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt:77-93 and :119 (the service starts only from onCreate or onRequestPermissionsResult; onStart never checks again. Meg.arm in CockpitApp.kt:283 also runs only once.)  
  Fix idea: In onStart, if RECORD_AUDIO is granted, call MegService.start(this) (it is idempotent) and Meg.get(this).arm().  
  Test name used: `micAllowedLaterInSystemSettingsStartsMegOnReturn (control: controlMicGrantedAtLaunchStartsMeg passes)`

- **[low, State]** MegHost is assigned during composition, and its setter writes Compose state synchronously; host methods read snapshot state off the main thread  
  Where: `app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:309`  
  Fix: Invert the dependency. MegController emits navigation and media intents as a `SharedFlow<MegIntent>` (or a Channel) owned at process scope. CockpitApp collects it in a `LaunchedEffect` with `repeatOnLifecycle(STARTED)` and applies it to its own state. Car, fuel and service facts come from the hub and stores (process-scoped StateFlows), never from Compose State. Pending screen requests carry a timestamp and are dropped after a short TTL.

- **[high, State]** Meg's navigation session is a private in-memory guess that never learns when Google Maps' route ends  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt:122`  
  Fix: Derive navigation state from a single source. Expose a process-scoped `NavState` that combines NavWatch.guide (authoritative for "navigating or not") with Meg's last NavSession (destination and stops), and clear Meg's session when guide goes null for more than a few seconds, or after a TTL when notification access is missing. Persist the session with its start time so a restart mid-route can resume it.

- **[medium, Concurrency]** "Back to split" is a 6-second fire-and-forget postDelayed that brings Cockpit to the front no matter what happened in between  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt:368`  
  Fix: Base it on a signal, not a timer. After the hand-off, wait in the turn's coroutine for `withTimeoutOrNull(15.s) { NavWatch.guide.first { it != null } }` (Maps is actually navigating) and only then bring Cockpit back, and only if the turn is still current, no call is active (CallGate) and there was no user interaction in between. If it stays a Handler post, post with a token (`main.postDelayed(r, token, ms)`) and call `removeCallbacksAndMessages(token)` in close(), cancel(), shutdown() and whenever a new turn begins.

- **[low, Concurrency]** The wake-word capture thread also runs the full-model Vosk decode, with an AudioRecord buffer of exactly one 0.2 s read and default thread priority: audio is lost while it confirms  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/WakeMic.kt:61`  
  Fix: Split capture from recognition. Run a capture thread at `Process.THREAD_PRIORITY_URGENT_AUDIO` with an AudioRecord buffer of `max(getMinBufferSize * 4, 1 s)` that only copies into a lock-free ring or a bounded SPSC queue. Run a recognition thread that drains it. Run the confirming decode on a third worker using a ring snapshot, so capture never stops. Count overruns (a gap between frames read and expected, or `read` returning less than requested) into WakeCheck, so Settings can show whether audio was lost.

- **[low, Concurrency]** Disk I/O and store locks held during I/O on the main thread: Meg's notes and navigation log write files on main, and screens parse stores during composition  
  Where: `app/src/main/java/dev/kuntal/cockpit/data/MegMemory.kt:30`  
  Fix: Give the stores suspend or Flow APIs backed by a single-writer actor on `Dispatchers.IO.limitedParallelism(1)`: `val trips: StateFlow<List<TripRecord>>`, `suspend fun add(...)`. Do I/O outside the lock (load into a `Deferred` once, then publish). Composables collect the flows. Meg's effects call `scope.launch { memos.add(...) }` instead of writing inline. Turn on StrictMode (see the separate finding) to catch regressions.

- **[low, Concurrency]** Voice "split screen" scans the whole package manager (queryIntentActivities plus loadLabel of every app) on the main thread  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/SplitLauncher.kt:68`  
  Fix: Resolve the apps during the off-main planning phase: put an `apps` lambda in PlanContext, as is already done for contacts, so Planner returns `Effect.Split(leftPkg, rightPkg)` with packages already resolved, or reuse the InstalledApps cache. Keep only the startActivity calls on main. Mark each Effect handler @MainThread and keep anything slow out of handle().

- **[low, Concurrency]** Thread contracts exist only in comments: no StrictMode, no @MainThread/@WorkerThread annotations, no assertions  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/MegController.kt:90`  
  Fix: In the debug Application.onCreate: `StrictMode.setThreadPolicy(ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().detectCustomSlowCalls().penaltyLog().penaltyFlashScreen().build())` and `VmPolicy` with `detectLeakedClosableObjects().detectActivityLeaks().detectLeakedRegistrationObjects()`. Fail CI's emulator smoke run on violations. Annotate public entry points @MainThread, @WorkerThread or @AnyThread and enable lint WrongThread as an error. Add `checkMainThread()` debug assertions in MegController, SpeakQueue and CallWatch.

- **[low, Concurrency]** Tests and chaos tooling synchronise with wall-clock sleeps instead of controlled dispatchers or explicit conditions  
  Where: `app/src/test/java/dev/kuntal/cockpit/voice/android/MegControllerReplyTest.kt:39`  
  Fix: Inject dispatchers and executors (S4's DispatcherProvider) so the voice and Compose tests run on StandardTestDispatcher or `mainClock.advanceTimeBy` with advanceUntilIdle. In loopback tests, have the fake adapter count down a CountDownLatch when it receives ATE0 and await that. In the chaos scripts, replace sleeps with polling for a condition (logcat marker, `dumpsys activity top`, uiautomator wait-for-idle) with a timeout.

- **[medium, Platform]** Meg's hand-offs to other apps are silently blocked on the S24 demo, and Meg still says they worked  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/TaskLauncher.kt:121`  
  Fix: Make hand-offs BAL-aware and honest. (1) Calls: use `TelecomManager.placeCall(Uri.parse(tel), Bundle())`. It needs CALL_PHONE but does not start an activity, so BAL does not apply. (2) Music: when YouTube Music already has a session, send `MediaController.TransportControls.playFromSearch` (the path VOICE.md 4.7 already describes) before trying an activity. (3) Before any startActivity, compute `canStartUi = ProcessLifecycleOwner state >= STARTED || RoleManager.isRoleHeld(ROLE_HOME) || Settings.canDrawOverlays(ctx)`. If false, post a high-priority notification with an immutable PendingIntent action ("Start navigation to …"), return Handoff.NeedsTap, and have Meg say "tap the notification". (4) For the phone demo, offer SYSTEM_ALERT_WINDOW (Settings.ACTION_MANAGE_OVERLAY_PERMISSION), which is a documented BAL exemption, or implement a VoiceInteractionService and request ROLE_ASSISTANT, which is the supported way for an assistant to launch UI. (5) Add a Robolectric or instrumented test at API 34 where the app is not HOME and is in the background.

- **[medium, Platform]** The microphone foreground service can start from the background, so "Hey Meg" goes deaf whenever another app is in front  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/MegService.kt:46`  
  Fix: Promote the service every time the UI becomes visible. In `MainActivity.onStart` (gated on RECORD_AUDIO), call `ContextCompat.startForegroundService(...)`. In onStartCommand, call `ServiceCompat.startForeground(this, ID, n, FOREGROUND_SERVICE_TYPE_MICROPHONE)` inside a try/catch for ForegroundServiceStartNotAllowedException and SecurityException, and stopSelf on failure. Return START_NOT_STICKY, since a restart from the background cannot get the microphone anyway, and re-arm on the next foreground. Let the service own WakeWord, so the activity never opens the microphone outside a foreground service. Keep the 5 s delay for loading the model, but not for `startForeground`.

- **[medium, Platform]** The wake-word loop cannot tell when Android silences the microphone, so the status says "Listening" while nothing is heard  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/WakeMic.kt:88`  
  Fix: Call `rec.registerAudioRecordingCallback(executor, cb)` (API 29). In `onRecordingConfigChanged`, find this record's session and check `AudioRecordingConfiguration.isClientSilenced()`. When silenced, publish the status "mic silenced by another app", release the record and use WakeRetry. On API 31+, use `SensorPrivacyManager` / `OnSensorPrivacyChangedListener` to show "Microphone is blocked in Quick Settings". As a backstop, treat about 2 s of exact digital zeros as silenced, since a real microphone is never perfectly zero. Add these states to WakeCheck and test them.

- **[low, Platform]** VOICE.md says Meg's layer is an overlay above other apps; it is drawn inside the Activity  
  Where: `docs/VOICE.md:322`  
  Fix: Either build the overlay or fix the docs. To build it: declare SYSTEM_ALERT_WINDOW, ask with `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` plus the package URI, and gate on `Settings.canDrawOverlays`. From the service, add a ComposeView with `WindowManager.addView` using TYPE_APPLICATION_OVERLAY and FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL, giving it its own LifecycleOwner and SavedStateRegistryOwner, and show it only while MegUi is visible. This also grants the BAL exemption from the first finding. The alternative is a VoiceInteractionSession under ROLE_ASSISTANT.

- **[low, Platform]** Split and windowed launches rely on hidden-API reflection, force duplicate tasks of other apps, and compute bounds from the raw display  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/FreeformWindow.kt:52`  
  Fix: Use only public APIs. Use `ActivityOptions.setLaunchBounds` on displays that report `FEATURE_FREEFORM_WINDOW_MANAGEMENT`, and `FLAG_ACTIVITY_LAUNCH_ADJACENT` without MULTIPLE_TASK, from a visible activity, for system split screen on 12L+. Compute bounds from the canvas's real on-screen rectangle (`View.getLocationOnScreen` of the DesignCanvas host, or `WindowManager.currentWindowMetrics` plus insets), not the raw display. Treat developer settings as unsupported in production and say so in Settings.

- **[medium, Platform]** The 37 MB wake-word model downloads on a bare thread over any network, unverified, and can retry every minute indefinitely  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/WakeWord.kt:147`  
  Fix: Download with WorkManager (`OneTimeWorkRequest` with `Constraints(NetworkType.UNMETERED)`, or an explicit opt-in for metered networks, and BackoffPolicy.EXPONENTIAL), or with DownloadManager and `setAllowedOverMetered(false)`. Check that the response is 200 and that the Content-Length matches, resume with Range, verify a SHA-256 fixed in code before installing, and stop retrying after N failures with a visible status. Alternatively, bundle the model as an APK asset for sideloaded builds.

- **[low, Platform]** Audio focus is requested without a listener and its result is ignored; the engine sound never takes focus  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/MegSpeaker.kt:30`  
  Fix: Give the request `setOnAudioFocusChangeListener(listener, handler)`. If the result is FAILED, do not play audio: show the caption only or queue it. Request transient focus for the listening phase as well. Have EngineSoundPlayer request AUDIOFOCUS_GAIN (or GAIN_TRANSIENT_MAY_DUCK) with a listener that ducks on LOSS_TRANSIENT_CAN_DUCK and stops on LOSS or LOSS_TRANSIENT, and stop it whenever `AudioManager.mode` is in-call.

## maps (7)

- **[minor]** A corrupt or garbage cached tile is never deleted or fetched again, so that part of the map stays blank for good  
  Where: app/src/main/java/dev/kuntal/cockpit/source/TileCache.kt:49-54 (any HTTP 200 body is written to disk without checking it decodes; a disk file that fails to decode is kept and read again on every retry)  
  Fix idea: Decode before writing, write through a temp file plus rename, and delete the disk file when it fails to decode so the next retry fetches it.  
  Test name used: `corruptCachedTileIsDiscardedSoItCanBeFetchedAgain`

- **[minor]** Every TileCache leaks a thread pool that is never shut down  
  Where: app/src/main/java/dev/kuntal/cockpit/source/TileCache.kt:29 (newFixedThreadPool with core threads that never time out and no close), created per composition at CockpitApp.kt:221 (remember{}), so each activity recreation, such as a locale or font-scale change, adds up to 3 threads and a 96-tile memory cache  
  Fix idea: Make TileCache an app-wide singleton, or use a ThreadPoolExecutor with allowCoreThreadTimeOut(true) and shut it down from a DisposableEffect.  
  Test name used: `discardedTileCachesDoNotLeakThreads`

- **[ui]** Any other ongoing Google Maps notification replaces the turn, and its removal clears the turn card while Maps is still navigating  
  Where: app/src/main/java/dev/kuntal/cockpit/source/NavWatch.kt:51 (category == null is accepted as navigation) and :41-43 (a single `key`, so the last-posted notification wins and removing it clears everything)  
  Fix idea: Accept only CATEGORY_NAVIGATION, or the nav channel, and keep a map of live keys to guides so that a removal falls back to the remaining navigation notification.  
  Test name used: `secondOngoingMapsNotificationDoesNotHijackOrClearTheTurn`

- **[wrong-state]** Location switched on after the map opens is never followed  
  Where: app/src/main/java/dev/kuntal/cockpit/source/LocationFeed.kt:36-41 (registers only for providers enabled at that moment, yet sets running=true and returns true, so later start() calls are no-ops)  
  Fix idea: Request updates for GPS and NETWORK whenever the device has them, whether enabled or not (the listener receives onProviderEnabled), or re-run start on resume when no provider was registered.  
  Test name used: `gpsTurnedOnAfterStartIsFollowed (control gpsOnAtStartIsFollowed passes)`

- **[ui]** 'Arrive at …' (the last manoeuvre of every trip) is taken as the ETA line and the instruction shows the arrival time  
  Where: app/src/main/java/dev/kuntal/cockpit/data/NavGuide.kt:41 ('arrive' is in the ETA word list) and :24 (the first ETA-matching line wins, in title/text order)  
  Fix idea: Prefer a line with a clock time or 'min/hr' next to a number as the ETA, pick ETA lines from sub/last lines first, and drop the bare 'arrive' keyword.  
  Test name used: `arriveInstructionIsNotMistakenForEta`

- **[ui]** A street with a lone 'H' (H Block, Sector H) is read as an hours unit, so the turn is replaced by the ETA  
  Where: app/src/main/java/dev/kuntal/cockpit/data/NavGuide.kt:41 (`\b(?:...|h)\b` matches any standalone H/min/hr word, with no number required)  
  Fix idea: Require a number before the duration unit: \d+\s?(?:min|mins|h|hr|hrs)\b.  
  Test name used: `streetNamedHBlockIsAnInstruction`

- **[ui]** Hindi Maps notification: the distance becomes the instruction and the actual turn is dropped  
  Where: app/src/main/java/dev/kuntal/cockpit/data/NavGuide.kt:40 (DIST knows only Latin units) and :30 (instruction = first remaining line)  
  Fix idea: Treat a line that is only a number plus one short word as the distance in any script, or add Devanagari units (मी, मीटर, किमी), and prefer a line containing letters and no leading number as the instruction.  
  Test name used: `hindiNotificationKeepsTheTurn`

## media (7)

- **[wrong-state]** Shuffle chip can never turn shuffle off on a real player (state.shuffle is never reported)  
  Where: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt:69 (and data/MediaSource.kt:271-281: the snapshot always uses the default shuffle = false); MediaScreen.kt:200 calls setShuffle(!shuffle)  
  Fix idea: Track shuffleSent the same way repeatSent is tracked, and put it into the published MediaState so the chip shows it and toggles it  
  Test name used: `shuffle chip taps toggle shuffle on then off`

- **[ui]** Repeat chip always reads 'Repeat' (Off) while the player was told Repeat all or Repeat one  
  Where: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt:70-75 (repeatSent never reaches the state); data/MediaSource.kt:281 copies s.repeat, which is always Off  
  Fix idea: Overlay repeatSent (and shuffleSent) onto the state that publish() emits  
  Test name used: `repeat chip label follows the mode sent to the player`

- **[wrong-state]** Tapping the 'now playing' row skips to queue item 0 when the active item is past the 50-item cap or unknown  
  Where: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt:136 (queueId indexes the cached player queue, but when activeQueueIndex is -1, SessionMapping.toState at data/MediaSource.kt:273-274 shows a one-row queue [current]); MAX_QUEUE at :178/:200 truncates to 50, so a 5000-item queue drops the active item  
  Fix idea: In queueId, map the screen index through the same useQueue rule (return null when the shown queue is the single-track fallback), and keep a window of the queue around the active item instead of only the first 50  
  Test name used: `tapping the only queue row of a long queue does not jump to the start of the queue (also: queue with an unknown active item and a tap on the shown row)`

- **[minor]** Demo shuffle loops over a few tracks forever (deterministic next-index cycle)  
  Where: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt:121-124 (shuffled() is seeded only by index and queue size, so next(i) is a fixed function that falls into a short cycle)  
  Fix idea: Build a shuffled permutation once when shuffle turns on (stored in state) and step through it, or seed with a play counter  
  Test name used: `shuffle eventually reaches every track of the demo queue (also: shuffle never visits all tracks of a 5000 item queue)`

- **[minor]** Like picks the player's 'Unfavorite' action, which removes the like  
  Where: app/src/main/java/dev/kuntal/cockpit/data/MediaSource.kt:221 (the exclusion list has remove/undo/unlike but not unfavorite/unfavourite/unheart)  
  Fix idea: Exclude any action whose matched word has an 'un' prefix (unfavorite, unfavourite, unheart, unthumb), or match on word boundaries  
  Test name used: `like action does not pick an unfavourite action for a like`

- **[minor]** Library title clean strips ZWJ/ZWNJ, breaking emoji sequences and Devanagari joiners  
  Where: app/src/main/java/dev/kuntal/cockpit/data/MusicLibrary.kt:76 (every Character.FORMAT char is dropped, including U+200C and U+200D)  
  Fix idea: Keep U+200C and U+200D (and variation selectors); drop only bidi and other invisible FORMAT controls  
  Test name used: `library title clean keeps ZWJ emoji and Devanagari joiners`

- **[minor]** Repeat button cycles from the previous player's mode after the player changes  
  Where: app/src/main/java/dev/kuntal/cockpit/source/SessionMediaSource.kt:70 (repeatSent is not reset when pick() changes controller, at :159-165)  
  Fix idea: Reset repeatSent (and shuffleSent) to Off whenever the chosen session token changes  
  Test name used: `repeat cycle restarts for a new player`

## core (19)

- **[minor]** HOME (and BACK) leave the rear view while reversing, though BACK alone is blocked there  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:198 (LaunchedEffect(homePresses) sets screen = Home without the reverse guard used at :232)  
  Fix idea: Route HOME through the same guard as BACK: skip it when screen == Parking && reverse.value. The quick panel's 'All settings' and Meg's openScreen need the same check.  
  Test name used: `homeKeyKeepsTheRearViewWhileReversing`

- **[ui]** HOME key lands on Home with the quick panel still open over it  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:198  
  Fix idea: In LaunchedEffect(homePresses), also set quick = false (and cancel Meg), the same as the dock's Home tile does.  
  Test name used: `homeKeyClosesQuickPanel`

- **[minor]** Screen off / wake loses the Settings page the driver was on  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:397 (onDispose resets settingsPage when Standby replaces Settings) together with SettingsScreen.kt:84 (page is rememberSaveable inside a branch that leaves composition)  
  Fix idea: Hoist the selected page into CockpitApp's saveable state, or wrap the screens in a SaveableStateHolder so Standby/Boot do not dispose it. Do not reset the page on dispose when the screen went to Standby.  
  Test name used: `standbyRoundTripKeepsTheSettingsPage`

- **[minor]** The quick panel's Night dimming is lost when the activity is recreated  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:169 (var night by remember, not rememberSaveable)  
  Fix idea: Use rememberSaveable for night, or keep it in the ViewModel or Settings. fontScale and locale are not in the manifest's configChanges, so a system font or language change recreates the activity.  
  Test name used: `nightDimSurvivesRecreate`

- **[minor]** A notice asked for again (same text) vanishes early: its 2.5 s timer is not restarted  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:426 (LaunchedEffect(n) keyed on the text; setting the same string does not restart it)  
  Fix idea: Store the notice as (text, serial) and key the LaunchedEffect on the serial, or bump a counter on each post.  
  Test name used: `repeatedNoticeRestartsItsTimer`

- **[minor]** Dev launch extras `reset`/`set` are re-applied on every recreate and process restore, wiping the owner's later settings  
  Where: app/src/main/java/dev/kuntal/cockpit/MainActivity.kt:50 (applyDevSettings(dev) runs in every onCreate; only startMeg checks savedInstanceState)  
  Fix idea: Only call applyDevSettings when savedInstanceState == null, the same guard startMeg already uses for firstStart.  
  Test name used: `setExtraIsNotReappliedAfterProcessDeath)`

- **[ui]** Trips screen 'Today' stays fixed at the day the launcher started (nowMs is remembered once)  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:148 (val nowMs = remember { System.currentTimeMillis() }), passed to TripsScreen at :341 and used by TripFmt.title/isWeek  
  Fix idea: Pass clockNow(nowMs), i.e. the current time, to TripsScreen when it is composed (or per title), and keep the frozen nowMs only for snapshot mode.  
  Test name used: `tripDrivenTodayIsTitledTodayAfterTheLauncherRanPastMidnight`

- **[ui]** Quick panel's Night dimmer is lost on any configuration change  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:169 (var night by remember { mutableStateOf(false) })  
  Fix idea: Use rememberSaveable for night, or keep it in the ViewModel or Settings so it survives a recreate and a process restore.  
  Test name used: `nightDimmerSurvivesRecreate`

- **[ui]** HOME shows Home but leaves the quick panel open over it  
  Where: app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt:198 (LaunchedEffect(homePresses) only sets screen = Dest.Home; BACK closes quick and Meg first, HOME does not)  
  Fix idea: On a HOME press also set quick = false, and cancel Meg's layer if it should go too.  
  Test name used: `homeKeyClosesTheQuickPanel`

- **[medium, State]** Alert and routine engines live in composition, and the visual banners and spoken alerts are two separate state machines that disagree  
  Where: `app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt:109`  
  Fix: Create one `AlertEngine` in the VehicleHub/process scope. It consumes hub snapshots and fault reports and exposes `StateFlow<List<ActiveAlert>>`, with each alert carrying kind, severity, raisedAt and acknowledged. Banners render from that list. Meg's announcer subscribes to the same list for new entries. Persist only what has to survive restarts (seen DTCs, last reminder day) behind one AlertStateStore. Delete OverlayRules' separate episode logic and the composition-local `active`/`prev` vars.

- **[low, State]** Persisted stores are pull-only and screens fake reactivity with manual version counters  
  Where: `app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt:86`  
  Fix: Give each store a `val items: StateFlow<List<T>>` that is updated under the store's lock in add/delete and seeded from the one-time parse. Screens use `collectAsStateWithLifecycle()`, and derived figures (FuelStats, ServiceDue, home extras) become `combine(...).map{}.flowOn(Default)` in the ViewModel/hub. Remove every `version`/`fuelVersion` counter.

- **[low, State]** FileTripStore can write an older snapshot last, so disk and cache disagree and a trip disappears after restart  
  Where: `app/src/main/java/dev/kuntal/cockpit/data/Trips.kt:167`  
  Fix: Enqueue inside the critical section (`synchronized(lock) { val next = ...; cache = next; writer.execute { write(next) } }`), or stamp snapshots with a monotonically increasing version and have the writer skip any version older than the last one written. Write via temp file + atomic rename. Add a concurrency test with a deliberately delayed executor.

- **[low, State]** The installed-app list is a non-observable global cache that Home reads once and never refreshes  
  Where: `app/src/main/java/dev/kuntal/cockpit/ui/shell/InstalledApps.kt:20`  
  Fix: Create an `InstalledAppsRepository` (process scope) with `StateFlow<List<AppEntry>>`, loaded at start and refreshed on ACTION_PACKAGE_ADDED/REMOVED/CHANGED. Home, Apps, HomeSettings and the split tile collect it. Route every launch (Home, Apps, Meg) through one `launchApp()` that also updates recents, stored as a StateFlow in the same repository.

- **[low, State]** The lifecycle characterisation test and ARCHITECTURE.md describe a pipeline that no longer matches the ViewModel  
  Where: `app/src/test/java/dev/kuntal/cockpit/lifecycle/LauncherBackgroundingTest.kt:47`  
  Fix: Extract the operator chain into a plain class (for example `TelemetryPipeline(settings, perfMode, sources, scope)`) used by both the ViewModel and the test, so there is one implementation. Update ARCHITECTURE.md §4 to the actual behaviour. When the VehicleHub lands, invert the tests as the KDoc promises, and add a test asserting that consumers reject samples older than the freshness bound.

- **[low, Concurrency]** Trip, fuel and service stores compute the new snapshot under the lock but queue the write after releasing it: concurrent writers can save to disk out of order (lost trips, deleted trips come back)  
  Where: `app/src/main/java/dev/kuntal/cockpit/data/Trips.kt:168`  
  Fix: Use a single-writer, coalescing write-behind. Set `dirty = true` under the lock, and have the writer read the latest `cache` under the lock when it runs, so the last write always holds the newest state whatever order the tasks ran in. A simpler option is to queue while still holding the lock. Own the writer in a process-scoped container, flush it on ProcessLifecycleOwner ON_STOP and in onCleared (`shutdown()` + `awaitTermination`), and fsync (`FileOutputStream.fd.sync()`) before the rename. Longer term, use Room or DataStore, which give transactional writes. Add a test that runs add and delete from two threads with an executor that runs tasks in reverse order.

- **[medium, Concurrency]** The OBD polling loop, repository, trip tracker and gear estimator all run on the UI thread, and every PID exchange goes main -> GlobalScope IO -> main  
  Where: `app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt:58`  
  Fix: Do ADR-0008/S6 now. Create a process-scoped VehicleHub that owns `CoroutineScope(SupervisorJob() + vehicleDispatcher)`, where `vehicleDispatcher = Dispatchers.IO.limitedParallelism(1)` (or a dedicated single thread). Run source -> repository -> trip on it with `.flowOn(vehicleDispatcher)` before `stateIn`, and have the ViewModel only sample the hub's StateFlow. Replace cancellableBlocking's GlobalScope with a transport-owned scope cancelled in close(), or with `runInterruptible(ioDispatcher)` plus closing the socket in `invokeOnCancellation`. Replace the watchdog coroutine per BT exchange with one deadline per session (a reader thread feeding a bounded channel and `withTimeout` on receive).

- **[low, Platform]** targetSdk is frozen at 30 with the expiry lint switched off, and the code now depends on API-30-only behaviour  
  Where: `app/build.gradle.kts:23`  
  Fix: Raise targetSdk to 35 for all flavours now and fix each dependency on 30. Add `android:maxSdkVersion="30"` to BLUETOOTH and BLUETOOTH_ADMIN. Request BLUETOOTH_CONNECT at runtime on 31+ before listing or connecting, and remove the class-wide SuppressLint. Replace `callState` with `TelephonyCallback.CallStateListener` plus READ_PHONE_STATE, or use `AudioManager.mode` only. Use `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`, or RECEIVER_EXPORTED with the DUMP permission for the adb hook. Use `ServiceCompat.startForeground`. Drop the hidden-API reflection (see the freeform finding). Re-enable ExpiredTargetSdkVersion. Run the Robolectric suites at `sdk = [30, 34, 35]`. The Android 11 head unit is not affected by a higher target except where the app opts into newer behaviour.

- **[low, Platform]** Runtime permissions are requested in bulk with no context, re-asked on every process start, and there is no way back from a permanent denial  
  Where: `app/src/main/java/dev/kuntal/cockpit/MainActivity.kt:81`  
  Fix: Request each permission at its first use with `ActivityResultContracts.RequestPermission`: the microphone when Meg is first armed, contacts on the first "call X", and CALL_PHONE on the first call, using ACTION_DIAL until then. Show an in-app rationale driven by `shouldShowRequestPermissionRationale`. When the permission is permanently denied, show an "Open app settings" button (`Settings.ACTION_APPLICATION_DETAILS_SETTINGS` with `package:` URI). Re-check permissions in onStart, and promote the foreground service as soon as RECORD_AUDIO becomes granted.

- **[low, Platform]** Nothing keeps the screen on while driving, so the S24 demo turns off mid-drive and telemetry stops  
  Where: `app/src/main/java/dev/kuntal/cockpit/MainActivity.kt:128`  
  Fix: While a driving screen is shown and the link is Connected or Simulated, or the car is moving, add `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`, for example from a DisposableEffect in CockpitApp keyed on screen and link. Clear it in Standby and when parked, so the in-app standby timer, not the phone's timeout, decides when the panel sleeps.

## settings (5)

- **[minor]** Bluetooth name truncation splits an emoji surrogate pair, storing a lone high surrogate  
  Where: app/src/main/java/dev/kuntal/cockpit/data/Settings.kt:103 (take(64) counts UTF-16 units)  
  Fix idea: Cut by code points (or drop a trailing high surrogate after take), e.g. if (r.last().isHighSurrogate()) r.dropLast(1).  
  Test name used: `btNameCutNeverSplitsASurrogatePair`

- **[minor]** Settings > Meg 'Forget all' leaves behind notes Meg kept while the page was open  
  Where: app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt:59 (list = remember(notes, version) is a snapshot) and :64 (deletes only list.map{it.id})  
  Fix idea: Have 'Forget all' delete notes.all() at the time of the tap, or add a MemoStore.clear(). Also make the list observe the store (a StateFlow) rather than a remembered snapshot.  
  Test name used: `forgetAllForgetsNotesAddedWhileThePageIsOpen`

- **[wrong-state]** Settings > Meg note list goes stale: a note Meg keeps while the page is open never appears  
  Where: app/src/main/java/dev/kuntal/cockpit/ui/screens/MegSettings.kt:59  
  Fix idea: Expose the memos as a StateFlow from FileMemoStore (emit on add/delete) and collect it in NoteList.  
  Test name used: `noteListFollowsNewNotes`

- **[ui]** BACK with the Settings > Home slot chooser open leaves Settings instead of closing the chooser  
  Where: app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeSettings.kt:61 (editing has no BackHandler); the shell's BackHandler is at CockpitApp.kt:228  
  Fix idea: Add BackHandler(enabled = editing != null) { editing = null } in HomePage. The inner handler takes priority over the shell's.  
  Test name used: `backClosesTheHomeSlotChooser`

- **[ui]** BACK during Apps 'Side by side' picking leaves the Apps screen instead of cancelling the pick  
  Where: app/src/main/java/dev/kuntal/cockpit/ui/screens/AppsScreen.kt:69 (picking has no BackHandler)  
  Fix idea: Add BackHandler(enabled = picking) { picking = false; first = null } in AppsScreen.  
  Test name used: `backCancelsSideBySidePicking`

## car (3)

- **[low, State]** Four independent trip/drive integrators compute the same quantities differently  
  Where: `app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt:95`  
  Fix: Create a single `TripEngine` owned by the VehicleHub. It consumes every sample once and maintains Trip A, Trip B, the open TripRecord, 0-100 runs, the fuel-rate meter and smoothness/score, with one set of plausibility and gap rules, and publishes `StateFlow<TripSnapshot>`. DriveExtras becomes a pure read of that snapshot. Test the engine with FakeVehicleSource and virtual time.

- **[low, Concurrency]** Drive's 0-100 timer and history are fed by a 2 Hz polling loop, not by the samples, so launch timing is quantised and comes out up to 0.5 s slow  
  Where: `app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt:109`  
  Fix: Process every sample: `snapshotFlow { state.value.sample }.filterNotNull().collect { ... }`, or better, compute 0-100 in the repository on the vehicle dispatcher at source rate (TripTracker already tracks zeroTo100Best) and interpolate both crossings (1 km/h and 100 km/h). Downsample the history by sample timestamp (every 200 ms of tsMs), not by wall-clock delay, and derive the capacity from the stated window.

- **[medium, Platform]** The Wi-Fi OBD socket is not bound to the adapter's Wi-Fi, so it goes out over mobile data  
  Where: `vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/TcpTransport.kt:24`  
  Fix: Keep :vehicle pure JVM by injecting a `socketFactory: () -> Socket` (or a `bind: (Socket) -> Unit`) into TcpTransport. In :app/source, get the adapter's network with `ConnectivityManager.requestNetwork(NetworkRequest.Builder().addTransportType(TRANSPORT_WIFI).removeCapability(NET_CAPABILITY_INTERNET).build(), cb)`. On API 29+ you can use `WifiNetworkSpecifier` to join the adapter's SSID without leaving the user's Wi-Fi. Then create the socket with `network.socketFactory.createSocket()` or call `network.bindSocket(s)`. Declare ACCESS_NETWORK_STATE and CHANGE_NETWORK_STATE. Leave the process default network alone so cloud traffic stays on cellular. Show "adapter Wi-Fi not available" in the link diagnostics, and fix INSTALL.md.

## lead (11)

- **[high, Secrets]** Live third-party API keys are compiled into every APK, including the sideloaded phone demo  
  Where: `app/build.gradle.kts:26`  
  Fix: Do not ship long-lived vendor keys in any artifact. Production design: a thin token broker (a Cloudflare Worker or similar) holds the vendor keys and gives each device short-lived scoped credentials: ElevenLabs single-use tokens, and OpenRouter per-device keys from its provisioning API with their own credit limits. The device authenticates with a per-install key generated in the Android Keystore and registered once. If a backend is really out of scope for one car, provision keys onto each device at runtime (an adb or QR provisioning intent guarded by a signature permission), store them encrypted under a non-exportable Keystore key, and keep a remote revocation list. Either way the APK then contains no secret and can be shared.

- **[medium, Secrets]** .env parser silently corrupts keys: inline comments are glued into the key, and the sanitiser drops characters  
  Where: `app/build.gradle.kts:14`  
  Fix: Move parsing into a typed, tested build-logic class (buildSrc or an included build) with real dotenv semantics: strip inline ` #` comments, handle single and double quotes, handle `export`, and reject unknown key names. Never filter characters. Validate the value against each vendor's format (OpenRouter `^sk-or-v1-[0-9a-f]{64}$`, ElevenLabs `^sk_[0-9a-f]{48}$`) and fail the build with a message that names the key but not its value. Add JVM unit tests for the parser using the exact INSTALL.md example.

- **[low, Secrets]** The same production keys go into debug, release, demo and unit-test builds; there is no per-environment separation  
  Where: `app/build.gradle.kts:20`  
  Fix: Issue a separate vendor key per environment (dev, demo, car), each with its own spend cap. Map them in Gradle per build type (`buildTypes.debug { buildConfigField(... devKey) }`), or better, give debug and test builds no key at all and point them at a fake or recorded endpoint. Unit tests must compile against an empty or fake key so a test can never reach a paid API.

- **[high, Secrets]** The secret scanner misses every key format the app actually uses, and skips whole directories  
  Where: `tools/security/scan-secrets.sh:9`  
  Fix: Replace the hand-written regex with gitleaks or trufflehog (pinned by digest) and a custom rule file for `sk-or-v1-[0-9a-f]{64}`, `sk_[0-9a-f]{48}` and 40-hex next to `DEEPGRAM`. Add an entropy rule for any `*_API_KEY=` assignment. Drop the blanket directory exclusions in favour of a reviewed allowlist of specific findings. Run it as a pre-commit hook, and enable GitHub push protection, which SECURITY.md already lists as a to-do.

- **[medium, Secrets]** Documented CI env override plus a public CI APK artifact is a ready-made key leak  
  Where: `docs/INSTALL.md:290`  
  Fix: Delete the "handy in CI" advice. In Gradle, refuse to compile keys when `CI=true` unless a dedicated `-PembedKeys` is set in a protected release workflow that has no artifact upload. Add a CI step that asserts the built APK contains no key-shaped strings (`unzip -p app-debug.apk classes*.dex | strings | grep -E 'sk-or-v1-|sk_[0-9a-f]{48}'` must be empty).

- **[medium, Secrets]** Release signing silently falls back to the debug key, and the demo is always debug-signed  
  Where: `app/build.gradle.kts:47`  
  Fix: Make release-key absence a hard Gradle failure for release (`gradle.taskGraph.whenReady` or a `doFirst` on `packageRelease` that throws without COCKPIT_KEYSTORE), with an explicit `-PallowDebugSigning` escape hatch for local smoke tests that also gives the build a different applicationIdSuffix. Sign the demo with its own release key. Read the keystore coordinates through `providers.environmentVariable(...)` so they are configuration-cache-correct, validate that the alias and passwords are present together, and record the signer SHA-256 in docs/INSTALL.md as ADR-0006 already promises.

- **[medium, Secrets]** versionCode is frozen at 1 for every build and every release  
  Where: `app/build.gradle.kts:24`  
  Fix: Derive versionCode from CI or git (`git rev-list --count HEAD`, or a timestamp-based code in a release workflow) and versionName from `git describe --tags --dirty`. Add a `BuildConfig.GIT_SHA` field and show it in Settings > About. Have tools/release.sh refuse to build from a dirty tree.

- **[low, Secrets]** An unused Deepgram key is compiled into every APK  
  Where: `app/src/main/java/dev/kuntal/cockpit/config/ApiKeys.kt:25`  
  Fix: Remove Deepgram from apiKeyNames, the enum and .env.example until a client uses it. Add a unit or architecture test that every `ApiKey` entry is referenced by at least one client, and a Gradle check that rejects .env names with no consumer.

- **[medium, Secrets]** Security and install docs describe a key-storage design that no longer exists  
  Where: `docs/VOICE.md:22`  
  Fix: Make one authoritative "Secrets and configuration" section (in SECURITY.md) that states where each secret lives per build type, how it is rotated, and the accepted risk. Have VOICE.md and INSTALL.md link to it instead of restating it. Add a docs check in tools/design-check.py or CI that fails on the stale phrases ("clipboard", "KeyStoreVault", "never in the APK").

- **[low, Secrets]** Wake-word model artifact is configured by URL only, with no pinned checksum or size  
  Where: `app/src/main/java/dev/kuntal/cockpit/voice/android/WakeWord.kt:158`  
  Fix: Pin the artifact in config: URL, expected SHA-256 and byte length as constants (or in the per-build config). Verify the hash before unzipping, enforce a maximum size, and refuse mismatches with a clear status in Settings > Meg. Better, mirror the zip to a location the owner controls.

- **[high, Platform]** The demo build removes the NotificationListener but still uses the session media source, so Media and Split are stuck on "Allow access"  
  Where: `app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt:67`  
  Fix: Make listener support a fact the code can check. Either add `buildConfigField("boolean", "NOTIFICATION_LISTENER", ...)` per flavour, or check at runtime with `packageManager.queryIntentServices(Intent(NotificationListenerService.SERVICE_INTERFACE).setPackage(packageName), 0)` or `getServiceInfo(ComponentName(...), 0)`, catching NameNotFoundException. When the listener is absent, pass `realMedia = null` so MockMediaSource is used (labelled as demo), and hide the grant button and the turn card. Add a test of the merged demo manifest together with the ViewModel wiring.
