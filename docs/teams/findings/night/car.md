# Night review, 24 December 2026: car

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## C1. With the OBD adapter, the parked spot can be where the drive began, not where it ended

Value 5, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Parking.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveWeekThreeRulesTest.kt

**Seen:** Confirmed in code. Parking.spot is driving ?: fresh ?: stopped, and DrivingFix keeps the last fix above 10 km/h with no age. With an adapter nothing holds the GPS except START_FIX (up to 60 s once a trip opens) and STOP_FIX. A cold GPS often gives its first fix once the car is already above 10 km/h, so the start fix becomes the driving fix and beats the good stop fix 40 minutes later. Driver: Meg says kilometres instead of metres, and 'walk there' leads back towards home.

**Do:** DrivingFix also counts the metres driven since its fix: moved(kmh, dtMs), fed from hub.states, only while above DRIVE_KMH. note() resets it. take() returns null when more than 250 m were driven after the fix (as TripPlaces.NEAR_M), so spot() falls to the fresh or the stop fix. Test: one fix at 25 km/h in the first minute, 20 minutes at 40 km/h with none, then a stop fix gives the stop fix. The basement ramp and office walk tests stay green.

## C2. With a real OBD adapter connected, the app still shows invented fault codes and hides the car's own

Value 5, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/CockpitData.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt

**Seen:** Checked. CockpitData.kt: diag = if (demo) MockDiagSource() else ObdDiagSource(). It follows Settings.demoData alone, which defaults to true (Settings.kt:57). Choosing an adapter changes only `source` (SettingsScreen ConnectionsPage, CockpitApp onSimulator). So the 03/07 reads reach FaultHub and nothing shows or announces them. The switch is labelled only 'Doors, climate and media' (SettingsScreen.kt:296). Shell.kt:151 shows 'Demo data' with a live dot whenever demoData is on, so a lost adapter never shows in the bar. Demo trips, fills and service records also mix with the real car.

**Do:** Separate car demo from Canbox demo. Make CockpitCore.dataFor take (demoData, source == Simulator) and cache on both. With a real source, CockpitData uses ObdDiagSource and no mock trips, fills or service records. Only the Canbox, audio, cruise and media stand-ins stay, each with its own demo mark. Drive CarFeed.datas and the ViewModel's data flow from that pair with distinctUntilChanged. MegCar.realOdo must keep refusing the mock Canbox odometer, so give CockpitData a separate canboxDemo flag for it. In Shell.LinkRow show 'OBD' with its real on/lost state whenever the source is not the simulator. Lite already forces demoData off. Tests: Settings(ObdBluetooth, demoData = true) gives diag.demo == false, no demo trips or fills, realOdo == null, and the bar shows OBD on Link.Lost.

## C3. A one-second OBD dropout while moving cuts the drive in two and moves the parked spot

Value 5, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/VehicleRepository.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/test/java/dev/kuntal/cockpit/data/TripCheckpointTest.kt

**Seen:** Checked. VehicleHub.accept (VehicleRepository.kt, else branch) calls recorder.flush() and save() on the first Link.Lost, whatever the speed. The recorder's own 30 s allowance (Trips.kt AWAY_MS) therefore never applies to an adapter. Lost follows one reply over 4 s (BluetoothTransport watchdog) or 5 silent cycles (ElmClient). save() also runs onTripSaved, which takes the driving fix and stamps the parked spot (CockpitViewModel.kt), and nameTrip, which uses up the start fix. A part under 0.3 km is dropped.

**Do:** In accept, on Link.Lost with the last sample at or above TripRecorder.MOVE_KMH, do not flush: note when it happened and write the checkpoint with the trip still open. Give the adapter's TripRecorder awayMs of 2 min, so the next sample goes on with the same trip without integrating the gap. Flush once Lost has lasted 2 min; the retry states wake accept() at least every 15 s or so, so no timer is needed. A drop at standstill must still close at once: the unit may lose power seconds later, and a trip closed at the next start clears the parked spot (Parking.LATE_MS). Link.Off still closes at once. Treat a carried trip the same way. Tests: 3 s drop at 60 km/h gives one trip and one onTripSaved; drop at 0 km/h closes at once; drop at 40 km/h that never returns closes after the wait. The test 'the engine goes off' drops at 40 km/h, so make it stop first.

## C4. Overheat and oil-pressure fault codes are announced as 'powertrain fault', behind low fuel, and only the first code is named

Value 5, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Diagnostics.kt, app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/DiagnosticsTest.kt, app/src/test/java/dev/kuntal/cockpit/data/CarAlertsTest.kt

**Seen:** Checked. DtcText.TITLES (Diagnostics.kt) has no P0217, P1285, P1299 or P0524, so title() gives 'Powertrain fault' and family() adds 'check a Ford code list'. AlertKind puts NewFault fifth of six, below FuelLow and BatteryLow. CarAlerts.faults() describes only fresh.first(), so P1299 behind P0456 is never named. The code meanings are from the reviewers' and my own knowledge, not from the repo. Faults are read on connect and every 5 minutes, so the coolant alert stays the faster warning.

**Do:** Add titles for P1285, P1299, P0217, P0524, P0522, P0116, P0087, P0480, P0013, P0014, P0015, P0017 and P0351 to P0353. Add DtcText.urgency(code): StopNow = P0217, P1285, P1299, P0524; CanWait = pending codes and P0442, P0455, P0456; all others Soon. In faults(), sort fresh codes by urgency and name the most urgent. Give StopNow its own AlertKind placed next to EngineHot at the top: 'Stop when it's safe and switch the engine off. Fault code P1299: cylinder head overheating.' Never use it for demo codes. Sort Diagnostics' fault list the same way. Change the unknown Ford text to 'Ford code this app does not know. Note it for the workshop.' Test P1299 listed second behind P0456, and fuel low plus P1299 in the queue.

## C5. The overheat warning says to leave the engine idling, never gets stronger, and can be spoken after the engine has cooled

Value 5, size M, risk (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/data/Overlays.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, docs/VOICE.md, app/src/test/java/dev/kuntal/cockpit/data/CarAlertsTest.kt

**Seen:** Checked. CarAlerts.hot() says 'let it idle with the AC off', while the banner says 'Reduce load. Stop safely when possible.' (OverlayHost SafetyLane). One threshold, 105 C; the kind stays active until under 100 C, so nothing more is said at 115 or 125, and the banner words never change. hot() ignores whether the engine runs. The spoken sentence is built when the alert is queued, and AlertQueue only drops items older than 10 minutes, so after a call Meg can say 'running hot, 105 degrees' about a cooled engine. Low fuel after a refill and 'start the engine soon' with the engine running have the same fault.

**Do:** One wording in voice, card and banner, in two steps. At 105 C: 'The engine is running hot, 106 degrees. Turn the AC off, ease off, and stop when it's safe.' At 115 C (one named constant OverlayRules.COOLANT_STOP_C, cleared under 108, to be checked against a recorded hot-traffic drive): a new first AlertKind.EngineStop, no cooldown, 'Stop now and switch the engine off. Don't open the coolant cap until it's cold.' At that step the existing banner reads 'Stop now. Switch the engine off.' and pulses like the door banner; no new overlay. EngineStop skips the turn hold but still waits for a call. Say neither with rpm under 400. Add CarAlerts.holds(kind); in AlertTicker.tick drop queued EngineHot, NotCharging, FuelLow and BatteryLow items that no longer hold, and rebuild the words from the current sample. Tests: hot then cooled during a call says nothing; 106 then 116 speaks twice; jitter 114 to 116 speaks the second step once; engine off says nothing. Update docs/VOICE.md 4.3a.

## C6. A finished trip is a table; none of the worlds appear on it

Value 5, size L, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt

**Seen:** TripsScreen.kt never uses the look's drawings. The detail panel opens on the score, so the trip's events sit behind the Score pill.

**Do:** Add a story view of the selected trip: the look's scene as a strip, a road drawn from the trip's own points, and three or four stops along it with time and real words (left home, longest stop, top speed, arrived). Missing data leaves a stop out; nothing is invented. Do not put the switch in the heading, where it runs into the Score pill at (924,96). Shorten Export CSV in the bottom row and put a "Story" / "Figures" button beside it. Build it after the chart fix and the trip names.

## C7. A fill-up bought by rupees ('2,000 ka petrol') cannot be logged correctly by touch or by voice

Value 4, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/FuelPanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/FuelReplies.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ActForms.kt

**Seen:** Confirmed. In FuelPanel.kt litres is a whole number; changing Litres updates Paid, but changing Paid never changes the litres. CarTalk.fill returns null without a word for litres. The last price per litre is already known (FuelStats.lastPerLitre).

**Do:** Let the two rows follow whichever the driver touched last: Paid first sets litres = paid / last price to one decimal, marked 'about', until Litres is touched. Hold litres as a Double in the form; onSave and the notice text in TripsScreen must take a Double too. By voice, a fill word with only a price and a known last price asks 'About 19 litres at 105 a litre. Log it?' and logs only on a yes, because the litres are worked out and not read; with no known price she asks for the litres. 'Find petrol' stays a search and wishes ('bharwana hai') stay unlogged. Add LocalGrammar tests in both languages and an ActForms line.

## C8. A fault code never says what it means or whether to keep driving

Value 4, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/Diagnostics.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt

**Seen:** Confirmed. MegCar passes only the codes, so Meg says 'there's a fault code, P0420' or 'there are 3 fault codes' (CarTalk.kt, faults()). On screen the titles are workshop terms and the note talks about Mode 03 and Mode 07. The one useful hint, a loose fuel cap, exists only for the demo code.

**Do:** In DtcText add plain(code) for every code already in TITLES: everyday words plus one of three urgencies: 'Can wait for the next service', 'Get it checked this week', 'Drive gently, go to a garage now'. Keep the advice on the careful side. An unknown code says 'I don't know this one. Show it to a garage.', with no guess. On screen the detail area has room for two lines (y 566 to about 620, the freeze frame starts at 622), so show one short plain line and the status, and keep the code and technical title for the mechanic. Replace the Mode 03/07 note with 'Read from the car. Cockpit never clears codes.' Give CarFacts the plain text beside each code, so Meg says the most urgent one in words and then the count, in English and Hinglish. Test that every code in TITLES has a plain line that fits.

## C9. The 200-trip limit silently breaks service reminders, mileage and the Month total

Value 4, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Confirmed in code. MAX_TRIPS = 200 in data/Trips.kt drops the oldest trip. Service's driven(), FuelLog's mileage and the Month tab all add up that same list. At four 12 km trips a day the list never holds more than about 2,400 km, so without an odometer (always so in Lite) the 10,000 km oil reminder cannot come by distance.

**Do:** Keep the light record and drop only the heavy part: speed points and events for the newest 200 trips, older ones with empty points, up to 5,000 trips. decode() already accepts empty points. Where a trip over 0.3 km has none, say 'Chart kept for the last 200 trips'. Use the new cap in CockpitCopyIo too. Tests: 1,000 trips of 12 km since an oil change give 12,000 km and the item is due; a Month of 300 trips totals 300; the file stays under about 2 MB and reading it stays off the main thread.

## C10. An OBD adapter blip at speed cuts one drive into two trips

Value 4, size M, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/VehicleRepository.kt, app/src/test/java/dev/kuntal/cockpit/data/TripCheckpointTest.kt

**Seen:** Confirmed. VehicleHub.accept flushes and saves on any state without a sample, Link.Lost included; ElmClient throws after 5 silent cycles and the repository emits Lost. TripRecorder's own 30 s rule never gets a turn. The joining code (carry, TripJoin) is used only after a process restart. Driver: 'Home to Work' becomes two trips, and the parked spot is saved in mid-road until the second part ends.

**Do:** On Link.Lost with the last speed at or above MOVE_KMH, do not save: put the named, joined record into carry with carrySavedMs = wallNow() and carryJoined = false. The existing code then joins the next part or saves it after 10 minutes. It must also work for a second blip in the same drive. Lost while standing, and Link.Off, save at once as now. No onTripSaved for a carried part. Tests: a drop at 60 km/h with a return in 3 s, once and twice, gives one trip; a drop at 0 saves at once. TripCheckpointTest 'the engine goes off' must stop the car first.

## C11. 'Fuel est.' and 'Avg est.' are always a dash on every real trip

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/TripCheckpoint.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Confirmed. TripRecorder.finish passes a literal null for fuelL and nothing else fills it, so two of the six large figures and the CSV column are always empty off the demo. Trips@Konkan+day.png shows 2.9 L and 6.8 L/100 km, which no real drive gets. FuelEstimate.litresPerHour exists and is used only live, by Cruise.

**Do:** In accept, beside the km line, add litresPerHour(rpm, mapKpa, intakeC) x dt to a litres counter and count the time that had a figure. litresPerHour is null under 300 rpm: when rpm is known and that low, count it as 0 litres, not as missing. finish() gives litres only with at least 90% covered, else null; clear both in reset(). TripJoin gives null when either part has none. With no figure, show the TimeRow cells (Driving time, Started, Arrived) in place of the dashes. Test: steady readings for 10 minutes give litresPerHour / 6.

## C12. One fill-up without an odometer throws away the readings on both sides of it

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/test/java/dev/kuntal/cockpit/data/FuelOdometerTest.kt

**Seen:** Confirmed. FuelStats.of works on neighbouring fills and odo(a,b) needs a reading on both. 50,000 km, a fill with no reading, then 50,900 km falls back to trips, or to a dash with none. OdoRule.before already adds litres across such fills. FuelPanel's own hint ('Or say: Hey Meg, filled 30 litres for 3,200') makes exactly that fill. Matters most in Lite, where drives go unrecorded.

**Do:** Build spans: two fills with rising odometers and only unread fills between become one span (km = the difference, litres = every fill after the first up to the last). Fills outside spans keep today's trip pairs. Apply the 'no tank could drive' filter per span, and take kmPerL, cost and MileageFrom from spans. Tests: the example gives 15.0 from the odometer; two readings with nothing between are unchanged; a lower middle reading still falls back. Do it together with the missing price finding: same function.

## C13. One fill-up without a price blanks 'Cost per km' for good

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt

**Seen:** Confirmed. rupeesPerKm needs paid.size == pairs.size over the whole log (up to 500 fills). A price is optional by voice and by form, only the newest fill can be deleted and none can be edited. The month line also reads priced rupees against all litres. Driver: forgets the price once, and the figure is a dash from the next fill on with no reason given.

**Do:** Cost = rupees over km of the priced pairs only, still needing 20 km among them. If spans are built first, a span counts only when every fill in it after the first has a price. Add monthPricedLitres to FuelStats and FuelFacts and use it in her 'rupees for litres' sentence. Test: three pairs with the middle one unpriced give the cost of the other two; aMissingPriceHidesTheCostRatherThanLoweringIt still passes.

## C14. In Lite, a walk of 300 m or more is saved as a trip and moves the parked spot to where you stopped

Value 4, size S, bug (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/data/Parking.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveWeekThreeRulesTest.kt

**Seen:** Confirmed in code. TripRecorder starts at 3 km/h and keeps a trip from 0.3 km, GpsSpeed passes 3 km/h and up, and HubHolds holds the GPS while Cockpit is in front and for 10 minutes after. A separate walk has no driving fix, so Parking.spot takes the fresh fix, which is the walker. The earlier fix covers only a walk that continues the drive's own trip. Driver: walks to the car with 'walk there', stops for chai, and the real spot is gone.

**Do:** In onTripSaved still call drivingFix.take(). Then, with source Gps and t.topKmh <= DrivingFix.DRIVE_KMH, leave the store alone. Put the rule in Parking.saved as a parameter so it is a JVM test. Test: a drive, 4 minutes still, a 500 m walk at 5 km/h, 4 minutes still; the spot is still the car.

## C15. Meg speaks invented faults and overdue papers as if they were the car's own

Value 4, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/ServiceTalk.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/MegHarness.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeLayout.kt, app/src/test/java/dev/kuntal/cockpit/data/CarAlertsTest.kt

**Seen:** Checked. CarAlerts.faults uses DEMO_PREFIX only as a memory key; the spoken line stays 'The engine computer has 3 new fault codes...'. The daily reminder includes MockServiceLog's lapsed PUC. MegHarness.car() and MegCockpit.car() give the chat model bare demo codes although CarFacts.demoFaults exists. In Diagnostics@Dial+day.png the Service tile says an amber '1 due, PUC certificate' with no mark, beside a Faults tile that says 'Demo codes'. VOICE.md 3.6 says 'Demo data is always said'. INSTALL.md documents that the demo announces both, so the speaking is wanted; the missing word 'demo' is the bug.

**Do:** Correction: do not silence the demo lines, name them. In faults() with the demo prefix say '3 demo fault codes are on the Diagnostics screen. They are invented, not your car's.' Put a demo flag on ServiceLine, filled from ServiceRecord.demo. The start-up reminder leaves out demo items once the owner has any record of his own, and otherwise begins 'Demo service reminder:'. In MegHarness.car and MegCockpit.car write 'N invented demo fault codes, not the car's'. ServiceTile and Home's Service tile show 'Demo records' and keep p.text when the first urgent row is demo. Update CarAlertsTest and INSTALL.md.

## C16. The driver's own fill-ups are averaged with two invented ones and quoted as his

Value 4, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/data/HomeLayout.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/FuelPanel.kt

**Seen:** Checked. CompositeFuelLog.all() always adds MockFuelLog's 38 L / Rs 4,028 and 6.1 L / Rs 647. FuelStats.of never looks at FuelFill.demo. FuelFacts has no demo field, so fuelReport says the mixed mileage and month total plainly, and Home's Mileage tile says 'From 2 fill-ups'. CompositeServiceLog already lets the owner's records replace the invented ones.

**Do:** In CompositeFuelLog.all() return only the real fills once there is one, and the demo pair only while the real log is empty. In MegCar.stats, with real fills pass only trips where !demo. Add demo: Boolean to FuelStats and FuelFacts; then fuelReport starts 'From the demo fill-ups:', Home's tile says 'Demo fill-ups' and FuelPanel uses stats.demo for its label. Tests: one real fill gives fills == 1, kmPerL == null and that fill's rupees; an empty log's report contains 'demo'. If the real-adapter finding lands first, this still matters on the S24 with the simulator.

## C17. Oil and tyre kilometres ignore the odometer the driver types at each fill-up

Value 4, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/test/java/dev/kuntal/cockpit/data/ServiceTest.kt

**Seen:** Checked. ServiceDue.driven uses an odometer only when the record has one and the Canbox gives one now; otherwise it sums recorded trips. MegCar.service and CockpitApp's rows never pass data.fuel, and Lite passes rows(null). A back-dated job never keeps an odometer. There is no Canbox yet, so in practice every distance is recorded trips only, which Lite undercounts whenever the app was closed. Backlog 28 and 38 do not mention service.

**Do:** Add a fills parameter to ServiceDue.lines, rows, line and driven. Use odometer readings of fills that are not demo and are plausible by OdoRule's rule. With two readings since the job: km = newest reading minus the first at or after doneMs, plus trips from doneMs to that first fill, plus trips after the newest one. Start from the record's own odoKm when it has one. Take the larger of this and the plain trip sum. The Canbox path stays first when both ends have it. Pass data.fuel.all() from MegCar.service and both CockpitApp call sites. Tests: two fills and no trips; one mistyped 528,000 ignored; a back-dated job; demo fills ignored; no fills gives today's result.

## C18. The app knows why the car is not connected and never says it

Value 4, size M, ux (The car). Files: vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/ElmClient.kt, vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/Transport.kt, app/src/main/java/dev/kuntal/cockpit/source/BluetoothTransport.kt, app/src/main/java/dev/kuntal/cockpit/data/VehicleRepository.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SettingsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt

**Seen:** Checked. BluetoothTransport.open throws 'Bluetooth is off' and ElmClient throws 'the vehicle did not report rpm or speed' and 'the vehicle stopped answering'. VehicleRepository's catch drops every IOException and emits plain Link.Lost. Settings then says 'Connection lost, retrying' even if it never connected, and Diagnostics says 'Lost'. Home says 'Tap to connect the OBD adapter' for an adapter already chosen and being retried, and its 'Reconnecting' memory is a plain remember, so it is lost on leaving the screen. Drive never reads the link; docs/teams/findings/drive.md item 22 already named that half.

**Do:** Add enum LinkFault { NoBluetooth, NoAdapter, CarSilent, AdapterSilent } and LinkException(fault, msg) : IOException in :vehicle, thrown at those places, from a failed open() and from a reply timeout. Keep `fault` and `answered` in VehicleUiState through the retry states, and clear the fault on the first sample. One shared wording function for Settings, Home, Diagnostics and Drive: 'Bluetooth is off'; 'Adapter not answering. Is it plugged in? Another phone may be using it'; 'Adapter found. Turn the ignition on'; 'Reconnecting...' once it has answered in this process. Keep 'Tap to connect' for no adapter chosen. On Drive the line stands in place of 'rpm x 1000' while there is no sample, so nothing is covered. One test per fault, plus Home > Drive > Home during a drop.

## C19. One missed reply while connecting hides fuel, boost and battery for the whole session

Value 4, size S, bug (The car). Files: vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/ElmClient.kt, vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/ElmParser.kt, vehicle/src/test/kotlin/dev/kuntal/cockpit/vehicle/ElmClientRobustnessTest.kt

**Seen:** Checked. ElmClient.connect asks 0100, 0120, 0140 and 0160 once each and breaks on any unreadable reply. `supported` is set nowhere else until a reconnect. If 0120 is missed, fuel, baro (so boost), battery voltage, outside and oil temperature are never polled, and the low-fuel and battery alerts stay silent, while the link reads Connected. ElmParser.bytesAfter returns only the first matching line, so a second computer's bitmap is ignored. How often a real adapter does this is not known.

**Do:** Add ElmParser.parseBitmaps(base, raw): List<IntArray> with every valid 41xx line and OR them in connect(). Ask each range the previous bitmap promised up to 3 times, 150 ms apart. If a promised range (base > 0) still gives nothing, go on with what was found, ask again in samples() about every 30 s, and rebuild PollSchedule when it answers. Do not add guessed PIDs: each unsupported one costs a slow NO DATA on every turn. 0100 must still fail the connect. Tests: 0120 fails once and then works; 0120 fails three times and recovers a minute later without a reconnect; 0100 answered by two computers, the gearbox first.

## C20. Speed and rev needle stall every tenth polling cycle on a slow adapter

Value 4, size S, bug (The car). Files: vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/PollSchedule.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, vehicle/src/test/kotlin/dev/kuntal/cockpit/vehicle/ElmClientTest.kt

**Seen:** Checked. PollSchedule puts all seven slow PIDs into the same cycle (n % 10 == 0) and ElmClient emits one sample only after the whole cycle. A normal cycle is 2 requests, cycle 10 is 9 and cycle 30 is 12. At an estimated 60 to 100 ms per request that holds speed and rpm back 0.5 to 1.2 s every few seconds. The simulator sends whole samples, so no demo shows it. Not measured on a real adapter.

**Do:** Keep cycle 0 as it is, so the screen fills at once. For n > 0 return FAST plus at most one other PID, alternating MEDIUM and SLOW round-robin over the supported lists, with MAP every second medium turn so boost stays lively. No cycle is then longer than 3 requests, so a second emit inside the cycle is not needed. Add PollSchedule.share(pid) and use it in DiagnosticsScreen.rateFor so the Hz column stays true. Update ElmClientTest.scheduleGroupsByRate and add a test with 80 ms per reply: no gap over 300 ms between samples after the first cycle.

## C21. A dead alternator while driving leaves no mark on any screen

Value 4, size M, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/data/Overlays.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/Shell.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** Checked. OverlayRules.lowBattery needs rpm under 400, so 11.4 V at 2,000 rpm raises nothing. NotCharging is one spoken line, and none at all with 'Car alerts' off. The voltage is plain p.text in the status bar (Shell StatusReadout), Home's Battery vital (no hot argument) and Diagnostics. Diagnostics' Coolant tile is plain too, while Home turns coolant amber at 105. VOICE.md says the screen overlays stay either way, which is not true for this condition.

**Do:** Add one pure BatteryState.of(volts, running) = Unknown, Ok, Low or NotCharging with the existing limits (11.8 engine off, 12.6 running, clear at 13.2) and the 30 s hold. CarAlerts and CarTalk use the same constants. Read it in a derivedStateOf and use p.warn for the figure in the status bar, Home's Battery vital, Diagnostics and Standby. Under the Diagnostics Battery and Coolant figures add a word, 'Not charging', 'Low' or 'Hot', so it is not colour alone. It must not depend on 'Car alerts'. Correction: no new bottom banner. It would lie over Home's shortcuts, against the backlog's rule that nothing added covers the screen.

## C22. Real fault codes have no explanation; only the demo codes do

Value 4, size M, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Diagnostics.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/DiagnosticsTest.kt

**Seen:** Checked. MockDiagSource's codes carry advice ('Often a loose fuel cap.'). ObdDiagSource.dtc() gives only 'Confirmed by the engine computer and stored. Generic code.', and FaultList then prints 'Freeze frame not read (Mode 02 is not used)'. A real P0456 therefore loses the hint that the demo one has.

**Do:** Add DtcText.advice(code): String? with an offline entry for every titled code, at most two short sentences: can I drive, then what to check first. Build the detail as advice, then 'Confirmed' or 'Not confirmed yet'; use family() only when there is no advice. MockDiagSource uses the same table. In FaultList leave out the Mode 02 line for real codes so the text has the space from y 626. Label the advice general, not a diagnosis, and have a mechanic read the table once: it comes from general knowledge. Tests: every key in TITLES has advice, and the longest text fits; update the 'Generic' assertion in DiagnosticsTest.

## C23. Cockpit Lite counts hard stops that never happened when a GPS fix comes late

Value 4, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/GpsSpeed.kt, app/src/test/java/dev/kuntal/cockpit/data/GpsSpeedTest.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveScoreTest.kt

**Seen:** Checked. GpsSpeed polls once a second and stamps every sample now(), although it has the fix's age. Until OLD_MS (3.5 s) an old fix repeats the old speed as new, then two or three seconds of change land in one 1 s step, which HabitCounter reads against 12.5 km/h per second. Each false stop costs 6 points per 10 km. The coach's figures (16 false stops in an hour with 2% of fixes missing) come from his own model, not from a unit.

**Do:** Stamp each sample with the fix's time: tsMs = now() - age. When the poll sees the same fix again (age grew by the elapsed time, within 50 ms) reuse the exact earlier stamp. TripTracker returns on dt == 0 and HabitCounter on a span under 1 s, so the change spreads over the real 2 to 3 s. Keep the null-speed samples past OLD_MS and the lost rule as they are, and never let a stamp go backwards. Tests: fixes at 0, 1 and 4 s going 60, 60, 38 km/h give 0 hard stops; a true 20 km/h per second stop still gives 1; Trip A's distance and the 180 s standstill end are unchanged.

## C24. Idling points punish red lights and jams, never a truly long idle

Value 4, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveScore.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/DriveTalk.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveScoreTest.kt, docs/INSTALL.md

**Seen:** Checked. HabitCounter adds every standstill, however short, once the car moves again, and DriveScore charges a point per percent beyond a tenth of the trip, up to 20. TripRecorder ends the trip after 180 s standing and that stop is never counted, so only stops under 3 minutes can cost points. The advice still reads 'Switch off on long stops'. 42 stops of 30 s in an hour cost the full 20 points.

**Do:** Correction: counting only the part beyond 90 s while keeping the free tenth would make idling almost never cost anything. Instead count a stop in full, but only when it lasted 90 s or more: idleMs += stopMs if stopMs >= LONG_STOP_MS, else 0. Keep the free tenth, so stored trips keep their scores. Then 42 stops of 30 s cost 0, and five of 170 s in an hour cost about 14. Rename the column 'Long stops' and the tip 'Switch off when a stop looks long. N min cost P points.', and give Meg the same sense in both languages. Test through TripRecorder; update DriveScoreTest's 55..65 s expectation and INSTALL.md. LiteIdleScoreTest's 480 s expectation still holds.

## C25. In the full and demo builds, our own map's guidance gets no GPS while another app is in front

Value 4, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/source/VehicleService.kt, app/src/main/java/dev/kuntal/cockpit/data/HubHold.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt, app/src/main/java/dev/kuntal/cockpit/source/OpenMaps.kt

**Seen:** VehicleService.type() uses the location type only for HubHold.Gps, which HubHolds emits only for the GPS source (Lite). With an adapter the service is connectedDevice only; with the simulator HubHold is None, so there is no service. MegService is microphone only, and there is no background-location permission. Android 10+ then gives a hidden app no position, although CockpitApp.kt promises that navigation carries on behind other apps. docs/teams/maps.md lists fixes behind other apps as never verified on a device. Lite is not affected. Read in the code, not run.

**Do:** 1) Publish `routed` from OpenMaps through a process-level StateFlow, without starting the engine to read it, and add it to HubHolds.of as a hold of its own that also applies to the simulator. This is an exception to "never for the simulator": write it into ADR-0008. 2) In type(), add FOREGROUND_SERVICE_TYPE_LOCATION to every hold when location is allowed; the manifest already declares both. 3) Call VehicleService.hold again when a route starts and in onStart while one runs, since the right counts only when it is taken on screen. 4) Notice: "Guiding to <place>". 5) HubHoldsTest and VehicleServiceTest cases. 6) Check on the S24 with a route and YouTube Music in front.

## C26. Only 200 trips are kept, so the service countdown by distance can never run out without an odometer

Value 4, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitCopyIo.kt, app/src/test/java/dev/kuntal/cockpit/settings/CopyFullHistoryTest.kt

**Seen:** FileTripStore.MAX_TRIPS = 200 and add() drops the oldest. ServiceDue.driven sums the recorded trips when there is no odometer at both ends, which is the usual case in Lite and for any job dated in the past. The intervals are 10,000 and 20,000 km; at 12 km a trip, 200 trips are 2,400 km. everyMonths has no value for tyres, so that reminder never comes at all.

**Do:** Keep the chart points for the newest 200 trips only. Beyond that keep the record with empty points, up to 5,000 records; the line format already allows an empty points cell. Never thin the trip just added, nor one dated 1970. In Trips, a thinned trip says "Chart kept for the last 200 drives" instead of "Too short to chart". Move CopyMerge's cap in CockpitCopyIo too. Tests: 900 trips of 12 km since an oil change read Due with no odometer; trip 201 keeps km, score and place names; the file stays under 2 MB and add() stays off the UI thread.

## C27. Meg's caption covers the OK button of the engine-hot card

Value 4, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/data/Overlays.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/test/java/dev/kuntal/cockpit/ui/shell/OverlayPlacementTest.kt

**Seen:** The card's OK is at y 620 to 700. Meg speaks the same alert in a band about 184 px high from the bottom, so from y 616, and MegLayer is drawn after OverlayLayer. Full app only; Lite has no coolant reading.

**Do:** Corrected: the proposed size does not hold the content (326 px needed, 300 there). Make the card y 148 to 596, below the safety banner, with the temperature at 84 and OK inside at the bottom (about 444 of 448). Extend OverlayPlacementTest with Meg's alert band. Hold the bottom lane while Meg is up for the fuel and battery cards. No automatic folding.

## C28. The trip chart is squeezed by the parking minutes at its end

Value 4, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/TripPlaces.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** When a trip ends after a standstill, TripRecorder shortens the end time by the stop but saves every point, those of the parked minutes too. The chart spreads all points over the full width while its axis uses the shorter driving time, so peaks sit under the wrong minute.

**Do:** Save only the points up to the trimmed end, and for trips already stored drop the points past durationSec when drawing (one pure drivenPoints function for both, next to the gap handling in TripPlaces.kt). Test: a 20 minute drive with 3 minutes parked puts its top speed at the right minute, and an old saved trip does as well.

## C29. The Boost and Cruise screens cannot be found from Drive

Value 4, size S, ux (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Settings.kt

**Seen:** On the main Drive screen the only ways in are an unmarked touch area and a swipe. The tabs appear only once you are already on Boost or Cruise. The Drive pictures for Konkan and Dial show nothing that hints at them.

**Do:** Write "Boost ›" on the existing touch area and give it a button role and a spoken label. Add a "Cruise" key at (48,632), 150 by 56; that corner is free in both pictures I checked, but check every world. Remember the last view in Settings, so Drive opens where it was left.

## C30. Fuel form: a low tap changes the row below, and "Leave out" is 23 px high

Value 3, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/FuelPanel.kt, app/src/test/java/dev/kuntal/cockpit/ui/components/ComponentBreakerTest.kt

**Seen:** FuelPanel.kt: the rows sit at 392, 452 and 512, which is 60 apart, but the stepper touch boxes are 76 high, so neighbours overlap.

**Do:** Give these three steppers a 60 px touch height (above the 56 floor) and "Leave out" a 110x56 box that clears the minus button. Test that no two touch boxes in the form overlap.

## C31. Parking sensor levels differ by colour only, and in the wrong order in some looks

Value 3, size S, risk (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ParkingScreen.kt

**Seen:** ParkingScreen.kt uses sky, then cyan, then warn. Sky against cyan is 1.00:1 in Night Post, 1.14-1.15 in Jantar and Monsoon, 1.36 in Highway and 1.40 in Dial, and in those four worlds sky is the brighter one. The distance in metres is written above, so the reading is not lost.

**Do:** Show nearness by bar height as well (8, 16, 24 px), use cyan and then warn, and add a spoken description of the nearest sensor.

## C32. In Dial, Reset and Fuel log look like labels

Value 3, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Dial's cyan against its text colour is 1.10:1 and its night cyan against the label colour 1.05:1, so on Trips the two actions look like plain words.

**Do:** Only these two become small pills; their touch boxes stay as they are. Links that already carry a chevron stay unchanged.

## C33. Fuel use is L/100 km on Trips and Cruise, but km/L everywhere else

Value 3, size S, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Estimates.kt

**Seen:** Confirmed: Trips@Dial+day.png reads '6.8 L/100 km', while the Fuel log, Home and Meg use km per litre. Lowered from 5: TripRecorder.finish always saves the fuel as null, so a real recorded trip shows a dash. The unit appears on demo trips and live on the Cruise face.

**Do:** Show km/L on both screens through one pure function kmPerL(lPer100) = 100 / lPer100, null for null, zero, a non-finite or an absurd result. Relabel 'Avg · est.' as 'Mileage · est.' and Cruise's 'Average' as 'Mileage'. Keep the arithmetic and the stored fields. Tests: 6.8 gives 14.7, null gives a dash, and no driver-facing string contains 'L/100'.

## C34. Three minutes at a level crossing or in a jam cuts one drive into two trips

Value 3, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/data/VehicleRepository.kt, app/src/main/java/dev/kuntal/cockpit/data/TripCheckpoint.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/CockpitViewModel.kt

**Seen:** Confirmed. STOP_END_SEC = 180 closes the trip after three minutes under 3 km/h (Trips.kt:267 and 324). The 10 minute join (RESUME_MS with TripJoin) runs only after the app restarts.

**Do:** Corrected: do not reuse the live 'carry'. It would hold the trip and the GPS open longer, and in Lite join the walk after parking to the drive. Join when saving instead. When a trip finishes, look at the one before it. Join them with TripJoin under the first one's id if that one was closed by standstill (not by a lost link), ended at most 10 minutes before this one began, and did not end at Home, Work or an arrival, and if the new part went faster than 10 km/h. Remove the second part's checkpoint row and set LongestStop from the gap. Do the 'walk after parking' finding first. Tests: 4 minutes standing gives one trip, 11 minutes two; a stop at Home gives two; a walk is never joined; the parked spot stays right.

## C35. 'Export CSV' saves one trip; exporting the week or month was written but never connected

Value 3, size S, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** Confirmed. TripsScreen.kt passes onExportAll into Detail and the parameter is never used; both button rows get only the single-trip export. Trips@Dial+day.png says only 'Export CSV', with nothing to say it means one trip.

**Do:** Split the wide Export button into two of about 224 px, 64 high: 'This trip' and one named after the list, such as 'All 34', 'Week 12' or 'Month 48', wired to onExportAll. Hide the second when the list holds one trip. Test: with Month chosen and three trips listed, the second button exports exactly those three and the first exports one.

## C36. Export CSV saves only the selected trip; the 'export all' wiring has no button

Value 3, size S, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/TripExport.kt

**Seen:** Confirmed. Detail takes onExportAll and never uses it; both exits call Buttons(armed, onExport, onDelete) with listOf(cur). The button reads only 'Export CSV' (Trips@Konkan+day.png). The full history goes out only by voice. Driver: taps Month, then Export CSV, and gets one line.

**Do:** Split the 461 px button into two 64 px keys: 'Export CSV' for this trip, words kept because tests look for them, and 'All 12 trips' ('Week, 12 trips', 'Month, 12 trips') calling onExportAll. Only the first with one trip listed. Put the period in TripExport.fileName. Check both labels fit at about 225 px. Test: with Month chosen the second key hands over every listed trip.

## C37. The fuel form cannot take what the pump shows: whole litres, 50-rupee steps, one tap at a time

Value 3, size M, ux (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/FuelPanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt

**Seen:** Confirmed. onSave takes litres: Int from a fixed 30 in steps of 1, and Paid moves by 50 from a rounded guess, so an 8 L top-up is 22 taps. The odometer beside it already opens a number pad on a tap. Voice takes decimals into the same log. Driver: cannot enter 28.47 L for 3,187.

**Do:** Tapping the Litres or Paid figure opens the same pad in the same place with its own title and unit. Litres: a '.' key where 'Leave out' sits, two decimals, 1 to 100 L. Paid: whole rupees up to 20,000. Litres become a Double through FuelForm, onSave and loggedNotice (the store already is). Start from the last real fill's litres. Keep the steppers. Test: 28.47 L and 3,187 are stored exactly and give 111.9 a litre.

## C38. Fault codes are forgotten after a half-failed read, then announced again as new, and marked as told before they are spoken

Value 3, size M, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Diagnostics.kt, app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DiagnosticsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/CarAlertsTest.kt

**Seen:** Checked. readFaults can return null for one half. ObdDiagSource.toDtcs turns stored=[] with pending=null into an empty list, and stored=null with pending=[X] into only [X]. CarAlerts.faults then forgets every code not in that list, so the next good read 5 minutes later announces old codes as new. The tile says 'None, Stored + pending' although pending was not read. faults() also saves the codes as seen before the alert is queued, so a process that dies in the first seconds, or an alert dropped after 10 minutes of call, loses that code for good. That second half is narrower. With 'Car alerts' off, not telling later is the owner's own choice.

**Do:** In FaultHub.publish fill an unread half from the report already shown (r.stored ?: cur?.stored, r.pending ?: cur?.pending) inside the update block, after the readAtMs check. For a first report with a null half, faults(codes, prefix, complete = false) only adds codes and forgets none. Tile subtitle 'Stored only' when pending is null. Keep the queued codes in memory and write SeenCodes only when tick hands the alert to the voice, or when alerts are off; a dropped alert is offered again at the next read. Update the FaultHub comment ('from the same read'). Tests: [P0171 pending], then pending=null, then [P0171 pending] gives one alert; a restart before speaking announces it. The ordering tests in NewFeaturesHostileTest and the once-only tests must stay green.

## C39. 'Done' on insurance or PUC throws away the paper's date and guesses the next one, with PUC fixed at six months

Value 3, size S, ux (The car). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/MegCar.kt, app/src/test/java/dev/kuntal/cockpit/ui/car/ServiceDateScreenTest.kt

**Seen:** Checked. MegCar.markServiced stores ServiceRecord(item, now, odoKm) without untilMs, replacing the typed expiry, and ServiceDue.line then counts from today. A policy renewed 14 days early is shown running out 14 days too soon. PUC is one constant of 6 months with no setting, and a row with a date still says 'renewed every 6 months'. That a 2015 BS-IV car normally gets a 12-month PUC is general knowledge; the certificate decides.

**Do:** For items where ServiceDates.byExpiry is true, label the button 'Renewed' and let one tap open the existing DateEditor, prefilled with the later of today and untilMs, plus the period. Save through onDate, which already stores an expiry. For PUC add two pills, '6 months' and '1 year', that set the date from the same start. A row with untilMs shows only 'Runs out <date>'. Nothing is stored before Save. Make Meg's 'PUC renewed' keep an unexpired date the same way, or ask for the new one. Tests: Renewed on an unexpired policy proposes old expiry plus one year; Cancel keeps the old date; other items keep Done / Confirm.

## C40. The low-battery banner has no hold, so a cranking dip can raise it

Value 3, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/Overlays.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/test/java/dev/kuntal/cockpit/data/OverlayLanesTest.kt

**Seen:** Checked. OverlayWatch.battery raises on the first reading under 11.8 V with rpm under 400, which also describes a healthy battery while the starter turns. CarAlerts holds the same rule for 30 s for exactly that reason. Once raised, lowBatteryHeld ignores rpm. In practice it clears within a second or two, at the next voltage reading over 12.2 V, so the wrong text is a flash and not a lasting banner. It needs the adapter connected before cranking and a voltage poll inside the crank. Not seen on a car.

**Do:** Give OverlayWatch.battery the same 30 s hold (CarAlerts.HOLD_MS): remember when low was first seen, show after the hold, and clear at once at rpm >= 400. The collector in OverlayHost uses distinctUntilChanged, so a steady low voltage never calls again: use collectLatest, then delay the hold and call battery once more. Keep the hold start out of saved(). Tests: 10.2 V at 250 rpm for 2 s then 14.1 V at 900 rpm shows nothing; 11.6 V at 0 rpm shows at 30 s and not at 29 s; engine running at 12.0 V clears it. Adjust OverlayLanesTest.

## C41. Moving the car 300 m replaces the real drive's score and weighs as much as a 60 km drive

Value 3, size S, bug (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveScore.kt, app/src/main/java/dev/kuntal/cockpit/data/TripTotals.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveScoreTest.kt, app/src/test/java/dev/kuntal/cockpit/data/TripTotalsTest.kt

**Seen:** Checked. Trips are saved from 0.3 km and DriveScore.of(t) scores any trip with counts. Home's tile and DriveScore.facts take the newest scored trip whatever its length. week() and TripTotals.of are plain averages per trip. One hard stop in a 0.3 km hop scores 88 (the 5 km floor gives 12 points).

**Do:** Add MIN_SCORED_KM = 2.0 and return null from DriveScore.of(t) below it, so the tile, Meg and the averages skip the hop. In the Trips header show 'Too short to score' for such a trip with counts. Add DriveScore.average(trips), weighted by distance, and use it in week() and TripTotals.of. Tests: a hop after a 20 km drive leaves the tile and Meg on the 20 km drive; 60 km at 100 plus 3 km at 88 averages 99.

## C42. Say what went better than your own usual, in place of the line that repeats the four columns

Value 3, size M, idea (The car). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveScore.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/DriveTalk.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/test/java/dev/kuntal/cockpit/data/DriveScoreTest.kt, app/src/test/java/dev/kuntal/cockpit/voice/DriveTalkTest.kt

**Seen:** Checked in Trips@Dial+day.png: a drive scored 91 'Smooth' shows three amber minuses and one correction, and its last line, 'Based on braking, pull-aways, idling and speed.', repeats the four column headings above it. DriveReplies adds the worst habit even after a 94. Nothing compares a drive with the driver's earlier ones, though up to 200 trips keep their counts.

**Do:** Add a pure DriveScore.better(trip, earlier): the 10 scored trips before this one, at least 5 needed; compare hard stops and starts per 10 km with their median, scaled to this trip. Return the biggest improvement of at least one whole event and 25%, else 'Your best score in 10 drives' when true, else null. Never a 'worse than usual' line, and never mix demo trips with real ones. Show it in the basis row (y 671, 578 px, one line); keep the basis line when there is no praise or idling was not read. Pass it through DriveFacts so Meg says it before the tip in English and Hinglish, and skip her tip at 90 or more when there is praise. Do it after the idling and short-hop fixes, which change the scores it compares.

## C43. Trips in Lite promises recording while location is not allowed

Value 3, size S, ux (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/GpsWaiting.kt, app/src/test/java/dev/kuntal/cockpit/daily/DailyLiteTest.kt

**Seen:** The Lite pictures contradict each other: Home says to allow location, Trips says a drive records by itself. The Trips text is chosen by carData alone.

**Do:** Pass GpsWait and Home's action into TripsScreen, with words and a button for each state; keep the present words for Searching. Extend DailyLiteTest.

## C44. One failed read of a record file wipes that history on the next save

Value 3, size M, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/data/TextFiles.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/data/FuelLog.kt, app/src/main/java/dev/kuntal/cockpit/data/Service.kt, app/src/main/java/dev/kuntal/cockpit/data/MegMemory.kt, app/src/main/java/dev/kuntal/cockpit/data/TripCheckpoint.kt, app/src/main/java/dev/kuntal/cockpit/voice/android/MegReminders.kt

**Seen:** TextFiles treats an unreadable file the same as a missing one, so a store starts empty and the next save overwrites the full file. A read error is rare, but the loss of trips, fuel or notes is final.

**Do:** Tell missing from unreadable, rename an unreadable file to .unread before writing, drop the in-place writeText fallback, and rename a bad trip checkpoint instead of deleting it. Test with an injected reader that fails once.

## C45. Overheating is spoken once at 105 degrees, never gets firmer, and asking what to do gets no advice

Value 3, size M, ux (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/data/CarAlerts.kt, app/src/main/java/dev/kuntal/cockpit/CarWatch.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/OverlayHost.kt, app/src/main/java/dev/kuntal/cockpit/voice/core/CarTalk.kt

**Seen:** CarAlerts.hot is one episode from 105 C until under 100 C, so 118 C says nothing new. The card and banner in OverlayHost.kt always read "Reduce load. Stop safely when possible.". During a call the line waits and is dropped after 10 minutes. "engine garam ho raha hai kya karun" parses to CarQuery(Engine) (confirmed by running it), which gives only the temperature; in Lite it gives the "doesn't read the car" line.

**Do:** Add an alert kind EngineVeryHot, ranked first, at 115 C with its own episode: "118 degrees. Stop now and switch the engine off. Don't open the coolant cap.". If a call is on when either heat alert is raised, also post it at once through CarNotice, which is silent. Change the existing card and banner words only, with no new layer. Moving: "AC off, stop when it is safe". Standing under 115: "Idle with the AC off". At 115 or more: "Switch off. Don't open the cap". Append the same advice in CarReplies.topic(Engine) at 105 or more. In Lite, and only for a hot-engine sentence, give general steps instead of noCar. English and Hinglish. Tests: 105 then 116 gives two alerts; 116 held for a minute gives no third.

## C46. Four "Confirm" buttons stay armed for as long as the page is open

Value 3, size S, bug (Safety and trust). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/FuelPanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/ServicePanel.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/OfflineMapsUi.kt

**Seen:** The armed state has no timeout in TripsScreen.kt (armedId), FuelPanel.kt (armedId), ServicePanel.kt (armed) and OfflineMapsUi.kt OfflineMapsPage (armed). The same app stands down elsewhere: Trip A Reset, Forget all notes, and ForgetRow in the same OfflineMapsUi file. A deleted trip or fill-up has no undo, and a wrong service Done resets the reminder's date.

**Do:** Add one helper, rememberArmed<T>(ms = 4_000), whose LaunchedEffect(armed) clears it, and use it in all four places. Key it on the armed id, so arming another row restarts the time. Keep TwoTapDelete as it is. Test each: tap, advance 5 s, tap, and nothing is deleted or marked.

## C47. No lifetime total, and old kilometres are lost when the history is full

Value 3, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** TripsScreen.kt shows no totals under "All". The history keeps 200 trips (MAX_TRIPS in Trips.kt) and drops the oldest, distance included.

**Do:** First keep a small running sum of the trips that were trimmed (count, km, since when), so nothing more is lost. A trip the driver deletes is taken out of the total. Then show "1,240 km together since 3 October" under All, and mark round numbers (1,000, 5,000, 10,000 km) once with a stamp in the look's style. Demo trips never count. State it as distance recorded by Cockpit, not the odometer.

## C48. Each drive could keep the look it was driven in

Value 3, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt

**Seen:** TripRecord has no field for the look, so a Konkan drive and a Natsu drive look the same in the history.

**Do:** Save the look's name at the end of the stored line, as habits and places were added, so older files still load and older trips simply have none. Show that look's emblem on the row, and its scene in the story card. An unknown name shows nothing. Build it after the story card.

## C49. Cruise's Smoothness figure stays near 100 after a hard stop

Value 3, size M, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/data/DriveVariants.kt, app/src/main/java/dev/kuntal/cockpit/data/DriveScore.kt, app/src/main/java/dev/kuntal/cockpit/data/Trips.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveVariantsScreen.kt

**Seen:** The figure in DriveVariants.kt is 100 minus 30 times the average change over the last 60 samples. One emergency-hard stop leaves about 96, and standing still gives 100. The trip score, by contrast, takes points off for hard braking.

**Do:** Use the hard stop and hard start limits that DriveScore already has, show the count and the kilometres since the last one, and show a dash until the car has moved. Keep the counting beside the trip counters, which always run. The sampler behind the Cruise screen runs only while Drive is open, so it would miss a hard stop made with Maps in front.
