# Night round, 25 December 2026: monkey

Long storms on the merged night version (`86a1e85`), the short ones and the neighbours' tests again on `0f8c626`. Themes and pictures first. Every AI, speech, map and weather call was off or mocked.
"Drawings held" is what `SkinArtCache` keeps (each bitmap's own bytes). It was measured on this machine, not on a unit.

## Fixed here, each with a test that failed first

### N1. Going down the trip list keeps the pictures of every look: over 200 MB. High

Each postcard shows the look its drive was made in, and `ui/theme/SkinArtCache.kt` kept what it read until another look was put on. With
"each day" on, the history holds many looks: 208 MB of bitmaps after all of them, on a unit with little memory where Cockpit is Home.
Now the look that is on keeps its own drawings and other looks share 28 MB, the oldest going first: 39 MB for the same walk. A read that
finishes after its look was taken off again no longer stays either. When Android is short of memory the other looks' pictures go at once
(`later.md` L31).
Tests: `monkey/PictureFindingsTest.thePicturesOfOtherLooksOnPostcardsAreLetGo`, `everyLookTwiceHoldsNoMoreThanOne`

### N2. A picture shared to a Cockpit that was not running makes the driver's other pictures disappear. High

Share > Cockpit can start the process. `OwnPictures.put` then took the new picture for the only one, and `load` never read the files: the
other places were empty and "My picture" was Home without its picture until the process was started again. The files were not lost.
Another team fixed `put` the same way in the meantime (kept as theirs); added here: removing one before the first read hides nothing.
Tests: `aPictureSharedIntoANewProcessLeavesTheOthersWhereTheyWere`, `removingOneInANewProcessLeavesTheOthersWhereTheyWere`

### N3. A slow disk does keep a look from being put on. Medium

`ready()` in `SkinArtCache.kt` promises to wait 600 ms at most. The wait stood round the read itself, and a read that has begun cannot be
broken off, so the old look stayed for as long as the disk took. Now the read runs beside the wait.
Test: `aDiskThatDoesNotAnswerDoesNotKeepALookFromBeingPutOn`

### N4. Lite, Home with the ring: "Drive score" is printed over "100", and in Arcana "Mileage" over "28.8". Low

Sun Crest, Arcana, Shan Shui, Pearl Dragon and Vitrail. `ui/screens/SceneParts.kt`, `SceneReading`: the column beside the ring is 246 wide.
Now the figures there are one size smaller and the name is "Score", as on the postcard.
Test: `monkey/SceneHomeStormTest` (it measures the letters of every text on the picture Homes)

## Left

None known. The seven of round five (25 to 31 in `../monkey.md`) are green on this version, 27 with the clock at 1970.

## What held

- Another look every one to four frames, with drags, the quick panel, Meg, volume keys, calls, rotation, restarts and process death:
  2,000 steps full and 2,000 in Lite (seed 21), 1,500 each (seeds 11, 12), 150 with the clock at 1970. At most 43 MB of drawings held.
- Every screen in all 35 looks, by day, after dark and in Lite: 34,510 controls, each on the display, none under another, none missing
  that the plain look has. This was at the head unit's size, with the design's fixed values.
- All looks put on twice, with every drawing they have: at most 58 MB (Ukiyo), and no more the second time round.
- Own pictures of 1 x 1, 8000 x 1, 1 x 8000 and the shapes about the wide / upright border, see-through ones, files cut at any length, a
  damaged or missing kept file. Over 64 Mpx is refused (`GuardPictureShareTest`). Animated pictures were not tried.
- The picture Homes with 300 letters, Devanagari, emoji or nothing in the song and the tiles: no text runs into another.
- Postcards of damaged drives. A speed that is no number never gets that far: `TripRecord.decode` drops the trip.
- Picture search with `&#?%`, Devanagari, emoji and 10,000 letters: one whole address to the same site. Nothing was sent.
- The invariant storms, now changing looks too: 900 steps full and Lite (seed 71). Ears, louder, damaged files, copies.

## Not checked

- Gradle cannot download its parts in this container, so the full gate, lint and detekt did not run here. The code was compiled with the
  same Kotlin version and the tests were run with JUnit directly.
- `SceneryContrastTest` could not start here (it asks for an Android version this container does not have).
- The microphone Meg opens by herself after a question, while looks change; the ear storm ran on its own.
- The sharpness and speed of the pictures on a real unit; the memory of the graphics chip is not in the figures above.
