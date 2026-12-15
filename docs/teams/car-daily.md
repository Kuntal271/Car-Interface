# Car: what a driver does with the car every day, and the test that walks it

The owner's set-up: Samsung S24, the demo build, Meg by voice. The phone has no OBD adapter, so the car side is either the demo's
simulated drive and mock Canbox (Demo data on, the default) or nothing at all (Demo data off). Each journey is walked end to end as
far as the JVM goes: Meg's words as speech recognition hands them over → Meg's real controller (`LocalGrammar` → `Planner` →
`MegEffects`) → the app's own car host (`CarHost` in `MegCar.kt`, what CockpitApp registers, so the test runs the app's code and not a
copy) → the real readings and stores. A tap journey goes through the real screen in Robolectric. Unless named otherwise, the tests
are in `voice/android/CarDailyTest.kt`.

The rule under all of them: what Meg says is what was read or stored, in the numbers and units the screen shows for the same state;
"Logged" only when a fill reached the fuel log; a reading she has not got is said as missing, never made up by the chat model.

| # | What the driver does | Device state | Test |
|---|---|---|---|
| 1 | "How much fuel", "petrol kitna hai", "umm what's my fuel level please", "Hey Meg, how much petrol do I have?" | Demo on, on Drive | `how much fuel, said four ways, is the percent the Drive screen shows and never goes to the chat` |
| 2 | "How much fuel", "how's the car", "kitna chalegi", "battery voltage", "is the engine hot" | Demo off, no OBD (the phone) | `on the phone with no OBD at all, fuel and car questions say the adapter is not connected` |
| 3 | "Umm hey Meg how's the car please" in °F | Demo on (demo fault codes) | `how's the car with fillers and in Fahrenheit says the coolant the screen shows` |
| 4 | "Check tyre pressure" in psi, one tyre low | Canbox tyres | `tyre pressure is read from the Canbox in the unit the Car screen shows, low ones first` |
| 5 | "Tyre pressure" | no Canbox | `tyre pressure with no Canbox says so, without the chat making one up` |
| 6 | "What's my range", "how far can I go" | no fills, then two fills with odometers | `range comes from the owner's own mileage, and without it she says what she needs` |
| 7 | "Filled forty litres for four thousand" (numbers as words) | Demo off | `filled forty litres for four thousand, in words, is logged as 40 L and 4,000 and the mileage counts it` |
| 8 | "Filled thirty two point five litres for three thousand" | | `thirty two point five litres is 32,5 not 5` |
| 9 | "Petrol bharwaya 30 litre 3200 ka" (Hinglish) | | `a Hinglish fill-up at the pump is logged and answered in Hinglish` |
| 10 | "Filled … (pause) … 30 litres for 3200" | | `a fill-up said with a pause after filled waits for the rest and is logged whole` |
| 11 | A fill-up right after a cold start, clock not set | clock at 1970 | `with the unit's clock not set, nothing is logged and she says why` |
| 12 | A fill-up said without the odometer | Canbox sends the odometer | `the odometer the Canbox sends is kept with a fill-up said without one` |
| 13 | "Mileage kitna hai" | two fills | `what's my mileage says the figure the fuel log shows` |
| 14 | "Oil change ho gaya", then "what's due" | Demo on, Canbox odometer | `oil change done is recorded today at the Canbox odometer, and what's due then agrees` |
| 15 | "How was my drive" | Demo trips | `how was my drive is the score on the Trips pill` |
| 16 | A car question the grammar does not know ("can I reach Mysore without stopping for petrol") | chat on | `a question the grammar does not know goes to the chat with the same readings the screen shows` |
| 17 | The chat says "Logged 25 litres." without calling act | chat on | `the chat claiming a fill-up it never logged is not taken as done` |
| 18 | The chat logs a fill-up through act | chat on | `the chat logging a fill-up through act stores it` |
| 19 | "Fuel kitna hai" with no chat key, offline | no key | `no chat key and offline, a car question still has its answer on the unit` |
| 20 | Every daily car phrase, and the ones that must stay something else ("find a petrol pump") | grammar | `the grammar reads every daily car phrase as its command` |
| 21 | A fault code, then the app starts again the next morning | stored codes in the app's preferences | `a fault code is announced once, and not again after the app restarts the next morning` |
| 22 | The app is started several times a day | | `the service reminder comes once a day however often the app starts` |
| 23 | An hour of driving on reserve with a flaky fuel PID | low fuel, readings missing now and then | `low fuel with a flaky fuel reading is said once in an hour of driving, not every quarter` |
| 24 | The adapter drops: the last readings said low fuel | link Lost | `no alert is said about a car that is not connected` |
| 25 | "Filled 30 litres" with Trips open; a trip ends with Trips open | Trips on screen | `ui/car/CarDailyScreenTest`: `a fill-up Meg logs and a trip the recorder saves show on the open Trips screen` |
| 26 | The phone kills the app twenty minutes into a drive, then it starts again | adapter connected, real trips file | `data/CarDailyStateTest`: `the app killed twenty minutes into a drive keeps the trip so far...`, `a checkpoint is replaced by the finished trip, never listed twice` |

Drive, Trips, Diagnostics, Car, Parking and Standby with no vehicle, with Demo data and with damaged readings are walked by the
monkey (`ui/car/CarScreensMonkeyTest`, from the first round): every screen rebuilt 600+ times on missing and absurd readings.

## Real formats

The OBD replies and Canbox frames the car side reads are recorded shapes already: `vehicle/src/test` (ELM327 replies with echo,
spaces, `SEARCHING...`, `NO DATA`, `CAN ERROR`, multi-frame DTC replies) and `CanboxTest` / `CanboxHostileTest` (Raise Ford frames).
This round added no new external format; the phone has no adapter to record more from.
