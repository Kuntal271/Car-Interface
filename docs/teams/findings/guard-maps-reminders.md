# Guard: offline maps, stops, traffic, drive times and reminders

Read 23 December 2026: `1783a87`..`23a8789`, for privacy, security and speed, and what the lead branch
added up to `fe72c51`. The numbers come from JVM tests. Nothing was tried on the
unit or a phone.

## Fixed in claude/team-guard, each with a test that failed before unless said

| # | harm | what was wrong | now |
|---|---|---|---|
| R-1 | HIGH | `reminders.tsv` was rewritten on the main thread at every 15 s look (5,760 times a day), also with no reminder set, and not through a temporary file: an engine cut in the middle could lose every reminder | written only when something changed, whole or not at all. Team meg fixed this and R-3 at the same time; theirs is kept, as it also writes off the main thread |
| R-2 | HIGH | Deleting an area while it downloads could crash Cockpit: MapLibre still delivers a status it had queued, and `area()` took the first of an empty list. Read in MapLibre's code; **no test**, as it needs the native library | a status for a deleted area is dropped |
| R-3 | MEDIUM | With the storage full, a due reminder was said again every 15 s, without end | said once |
| R-4 | MEDIUM | The new HTTP client asked for 5 map tiles at once where MapLibre's own asks for 20: the map being drawn was slowed too, not only downloads | 20 again |
| R-5 | MEDIUM | "Save this map area" asked on Wi-Fi and answered after a switch to mobile data downloaded on mobile data without asking | nothing starts, and she says the connection changed |
| R-6 | MEDIUM | The same words with the map never opened started MapLibre off the main thread. MapLibre refuses that with an exception in debuggable builds | the engine is not touched with no map on screen |
| R-7 | MEDIUM | Settings > Maps said "0 drives kept", with no Forget, until the map had been opened since the start, while the file held them | read at the start, on its own thread |
| R-8 | LOW | The chat model could cancel a reminder nobody spoke of (from a song title, say). Notes already asked | asked first, unless the driver spoke of a reminder |
| R-9 | LOW | A carriage return in a reminder's words cut it short after a restart | kept as a space |
| R-10 | LOW | Since `34fdb99` a reminder with no Cockpit screen is a notification, with its words. Usual trips there name a place | with sensitive content hidden, a lock screen shows only the title. If Android is set to show everything, it shows the words |

## Left for the teams, by harm

1. **MEDIUM, privacy: places can't be erased.** `meg-navigations.tsv` (places navigated to, with times) and the 5 recent places have no
   delete in the app. Suggested: "Forget recent places" in Settings > Maps, clearing both.
2. **LOW, privacy: "Forget all" on Meg's notes leaves the reminders** listed on the same page. Either it takes them too or its label says
   "Forget all notes".
3. **LOW, privacy: Delete on a kept area may leave its tiles** in MapLibre's database until it needs the room. Someone with the unit's
   files could see roughly which area it was. To be checked on a device.
4. **LOW: "save a copy" leaves out reminders and drive times.** Right for privacy. A driver moving to a new unit loses open reminders
   without being told: one line on that page would do.
5. **LOW: setting or cancelling a reminder waits for the disk** on the main thread. It must, to say truthfully whether it was kept.
   With the storage full, a cancelled reminder comes back, and she has said "Cancelled".

6. **LOW, privacy: a finished drive's route can stay in `nav-route.json`** (new in `27a464dc`). Ending the drive deletes the file, but a
   route request still on its way writes it again when it comes back: `OpenNav.route()` saves it before it looks whether the drive is
   still on. It is never guided on by mistake, but the line from the car to the destination stays on the unit until the next drive. Found
   by reading, not tested.

## Looked at and fine

- **Map User-Agent:** the app's name and a fixed version. MapLibre's own would also have told the Android version and the processor.
- **Routes with stops:** one request, sent to the same server as before, now with the stops. They are kept only while the drive is on.
- **Traffic:** the link goes to the Google Maps app only, never a browser. Its centre is the position Android already had; Cockpit sends
  nothing itself.
- **Reminders in the car:** they are spoken, and shown in her panel over other apps, so passengers hear and see them.
- **Network callback:** one, registered only while an area downloads, waits or is paused, and let go after. An area paused for Wi-Fi
  holds it for as long as it waits; it costs a glance at the list per change.
- **The 1 s tick:** the rule takes 0.02 us and the turn check 0.6 us on this machine. The unit is slower, but not enough to matter.
- **Learned arrival times:** 18 us with all 400 drives, worked out once a minute on the map.
- **`drive-times.tsv`:** times only, no places; written off the main thread.
- **OkHttp 4.12.0:** the version MapLibre already brought, so no new code in the app. OSV lists nothing for it or for Okio 3.6.0.
