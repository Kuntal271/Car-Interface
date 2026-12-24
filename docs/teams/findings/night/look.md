# Night review, 24 December 2026: look

Confirmed by the department leads, most valuable first. Two entries may describe one fault: fix it once. Read at `448e43b`.

## L1. The start-up picture ghosts instead of opening

Value 5, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Standby.kt

**Seen:** StandbyScreen.kt 226-228 draws the closed picture in a 500x350 box at y 60 and the open one in 500x370 at y 40, and both are see-through halfway. bootfade.png shows a doubled, pale picture. The image pairs share one canvas and line up, except Night Post (letter 750x550, envelope 704 wide; open 750x750, 717 wide).

**Do:** Draw both 370 wide with the bottom edge at y 410 (x 455, height from the image's own ratio), so Night Post needs no redrawing. The closed picture stays solid under the opening one and fades only in the last 40 %; the open one eases in from scale .94 to 1. Put the curves in BootAnim as pure functions with a test that one of the two is always solid. Leave script() for Ford and the Reduced path unchanged.

## L2. Give every world its own printed map: today all themes share the same two stock maps

Value 5, size L, idea (Maps and trips). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/source/MapLibreSurface.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/SplitScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/

**Seen:** Confirmed. MapLibreSurface has two fixed styles and nothing in a theme reaches land, water or roads. The offline sketch is a plain square grid (Maps@Dial+day.png). Trips@Konkan+day.png shows how complete a world looks elsewhere. The owner asked for themes that are less monotonous and richly detailed, and the map is the panel he looks at while driving.

**Do:** Add an optional MapPaint(land, green, water, building, road, roadMajor, roadEdge, label, labelHalo) to Skin, with a default derived from the palette. In the setStyle callback, before the route layers, recolour s.layers by type and sourceLayer; use the id only to tell major roads and casings apart. Hide the raster layer, leave shields and pattern layers alone, and let unknown layers keep their colour. The style URLs stay, so kept areas, cache and attribution still work and nothing new is downloaded. Do MapInks (the route colours finding) first, and let each world say whether its day map is light. Ship the engine with three worlds, look at them on a device, then add the rest: Konkan cream paper with laterite roads; Ukiyo Prussian water and snow; Neon Rain wet indigo; then Jantar, Shan Shui, Highway. All original art. Floors: roads 1.5:1 on land, labels 4.5:1, route 3:1 on roads.

## L3. Theme drawings are shrunk up to 6-8 times in one step: emblem, badges and Meg's creature look shredded, and full-size copies sit in memory

Value 5, size M, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMark.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Primitives.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt

**Seen:** Seen in the pictures: in Home@NightPost+day.png the moth's antennae are loose dots and the wing lines broken; in Drive@Jantar+day.png the creature on the Meg key is a speckled blob next to crisp lettering. Code: SkinArtCache.load decodes at full size and fitted() draws once with FilterQuality.Medium, which is plain bilinear. Sizes checked: emblem 360 px at 58 dp, Meg 240 px at 30 dp, badges 150 px at 40 dp, hero 780x906 at 278x323 dp. The files of one look decode to 20-27 MB (not the 40 MB in the comment).

**Do:** Do this first; the splash warm-up and trim items build on it. 1) Give Drawing() its box in px (onSizeChanged into a state) and pass it to rememberDrawing/load; CompanionMark, card corners and the needle pass theirs. 2) In load, read the bounds with inJustDecodeBounds and set inSampleSize to the largest power of two that keeps the picture at least as big as drawn, including the companion's scale of up to 1.25 and its bob. 3) Key the cache by (id, sample), since the emblem is used at several sizes; let of() return any sample already held that is large enough. 4) Leave the scene strip, tone and tach face at sample 1. 5) Do not rely on setHasMipMap: the factor left is under 2, which bilinear handles. Add it only if a render proves it helps. Tests: emblem at 58 dp on a 1.35x screen gives sample 4, hero gives sample 2. Re-render Home@NightPost and Drive@Jantar and compare the emblem and Meg key.

## L4. Cockpit Lite has no Drive screen, so its painted dials are never seen

Value 5, size L, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/ShellNav.kt, docs/adr/0017-cockpit-lite.md

**Seen:** Drive is on the list of screens that need the car, so Lite's dock leaves it out, and a touch on the speed goes to Trips. All the painted dials are in the app but unreachable.

**Do:** Give Lite its own Drive screen: the look's dial and needle showing GPS speed in the driver's unit, with trip distance, time and average beside it, and a dash when there is no GPS fix. No rpm, gear or boost, not even estimated. The dial today clamps its scale to 1,000 to 20,000 and numbers it for rpm, so it needs a real scale object (0 to 180 km/h or 0 to 110 mph); shortening the number is not enough. Update ADR-0017, which now says Lite leaves Drive out, and DailyLiteTest.

## L5. Speed and big figures shuffle sideways in the drawn worlds, and the speed changes size at 99/100

Value 4, size M, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Primitives.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt

**Seen:** Seven world fonts have no tabular figures and unequal digit widths, read from the font files: Bangers .320-.518, Yatra .394-.613, Philosopher .323-.606, Londrina .366-.513, Righteous .318-.642, Carter One .337-.795, Zen Maru .416-.508. The tnum setting does nothing for them. DriveScreen.kt switches the speed's size with the third digit.

**Do:** In Txt, when tnum is asked for and the skin font has no tabular digits, give each digit an equal cell through letterSpacing spans from a cached width table. Three-digit size from 100 up, back to the large size only under 95. Check that 188 at size 176 clears the 1 and 6 on the dial (M PLUS and Young Serif are already 343 wide). Test equal widths per skin.

## L6. The standby picture is cut by a straight line in mid-screen on the S24

Value 4, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** DesignCanvas clips to 1280x800, which leaves 306 screen px of plain bar to the right. Ten of the thirteen standby drawings reach their right image edge (opaque share of the last column: Ukiyo 97 %, Neon Rain 94, Highway 82, Timberline 78, Starlite 63, Arcana 47, Four Colour 46, Shan Shui 43, Natsu 21, Monsoon 14). Visible in the Highway standby picture and in a sheet of all thirteen drawings.

**Do:** Solve it in code, not by redrawing. DesignCanvas passes on the width of the side bar and does not clip on Standby; StandbyScreen moves the bleeding figures right by that amount so they meet the glass edge. Framed or free-standing ones (Konkan, Jantar, Night Post) may stay. Hide the corner texture behind the figure, fade the bottom 40 px, keep the slow drift.

## L7. Boost wears a picture of a car battery

Value 4, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Badges.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Icons.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/TripsScreen.kt, app/src/main/res/raw

**Seen:** Badges.kt line 21 gives Ic.Bolt the battery badge, and DriveScreen.kt line 75 uses Ic.Bolt for Boost.

**Do:** Ic.Bolt gives no badge. Add Ic.Turbo and use it for Boost on Drive and for peak boost in Trips, with a drawing in each of the thirteen icon sets (the line icon is the fallback). Test that Boost never resolves to the battery badge.

## L8. Past the redline the dial stays calm

Value 4, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/SegBar.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt

**Seen:** Tach.kt: litColor (about lines 85 and 122) is never used, and TachArc is not given redRpm, so the lit arc keeps its normal colour above the redline.

**Do:** Lit arc cyan up to the redline, then warn; the unlit red zone at 45 % so it is visible beforehand; the shift bar turns warn at the redline and the coolant bar when hot. Draw phase only, no recomposition. Test the colour choice as a pure function.

## L9. Meg's creature freezes while she thinks and never shows "your turn"

Value 4, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMark.kt, app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMotion.kt

**Seen:** CompanionMark in MegMark.kt reads only the energy value, and the target for Thinking is 0, so a thinking Meg stands still. The pose is also empty until its picture has been decoded.

**Do:** Thinking: a slow rock. Your turn: a gentle swell. Keep the last pose until the next one is decoded. All of it stands still under Reduced motion. Extend MegMarkTest.

## L10. Night Post's 7 looks close to a 1 in small figures

Value 4, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/NightPost.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Primitives.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt

**Seen:** In the enlarged Night Post picture 17.2, 47.0 and the red 7 on the dial are doubtful, because the 7's bar is weak in Bangers. At speed size the 7 is recognisable.

**Do:** Add a Skin value for the size from which the world's font may draw figures (Night Post 100). Smaller figures use slanted Fira, in Txt, Tach and rememberFit. The palette now sits in worlds/NightPost.kt.

## L11. At night the words dim but drawings, covers and own pictures stay at day brightness

Value 4, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt

**Seen:** Confirmed. My own measurement of Home@Konkan+night.png: the hero box has mean luminance 0.248 against 0.071 for the whole screen; it is 6.5 % of the area and 22.6 % of the light. In code dimmedForNight() keeps the skin unchanged, and Konkan's night art keeps the day hero, wide, standby, badges, boot and companion. The only colour filter in the app is the turn arrow's tint.

**Do:** Add pictureLight (default 1f) to Palette, about .62 in dimmedForNight() and Konkan night. Draw pictures through a multiply ColorFilter (setToScale), remembered per palette and null at 1f, so day costs nothing. Use a multiply, not alpha. Pass it as an optional parameter to fitted, filling, corners and BorderStrip, to the drawings in Tach.kt and to the two cover images. Use a gentler .8 for Meg's companion and the needle. Leave the already dark *_night files at 1f, and do not dim the backdrop scene twice (it is already drawn at .4 alpha). The art files are not changed. The palettes now live in ui/theme/worlds/, so set it there. Test: with each art theme at night, no picture pixel on Home is brighter than p.text.

## L12. 'Screen off' does not make it dark: it shows a huge lit clock, a picture and four figures

Value 4, size M, ux (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitShell.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt, app/src/main/java/dev/kuntal/cockpit/ui/shell/QuickControls.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/QuickPanel.kt

**Seen:** Confirmed. The tile only calls sleep(), which is Dest.Standby. Meg promises 'Say screen off if you want it dark' (CockpitReplies.kt:129-130). StandbyScreen draws a 205 to 340 sp clock, the theme's picture and four facts, and never touches brightness. The clock's night dim starts at a fixed 20:00, not at the app's own sunset.

**Do:** Add a dark mode to Standby, used by the Screen off tile and Meg's screen-off words; the idle timer and 'Standby clock' keep today's clock. In dark mode draw a plain black Standby screen and lower the brightness to .01f. Correction: set and restore it through the existing Brightness class, not on the window directly, or the driver's own level is lost. The driver asked for this screen, so it is not a cover; any touch wakes to returnTo, and Meg, a safety banner, reverse, an incoming call and a near turn must bring the screen and brightness back before they draw. Let the clock use the app's own night value. Do it with the standby date finding (same file) and before the brightness finding (same class). Tests: black frame, brightness restored after a tap, an open door while moving and reverse both end it.

## L13. Theme scenery pushes labels below the app's own contrast floor, and no test catches it

Value 4, size M, bug (Everyday driving). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/NightPost.kt, app/src/test/java/dev/kuntal/cockpit/ui/theme/PaletteContrastTest.kt

**Seen:** Confirmed. In Home@Konkan+night.png I measured 'Coolant' on the moon at 3.52:1. Night Post's label colour on its lit road works out at 3.97:1; I took that road colour from the finding and did not hit it in my own sample. The app's floor is 4.5:1, but the scene is drawn at one fixed alpha of .4 and the floors are worked out against flat colours only.

**Do:** Add sceneAlpha (default .4f) to SkinArt.Scenery and use it in SkinBackdrop instead of the fixed value. By calculation, Konkan night at .27 gives 4.90:1 (.30 gives 4.54:1, too tight). Lower Night Post until its road passes. Set it per world in ui/theme/worlds/. Add a test beside PaletteContrastTest that, for every theme with art, day and night, composites the scene over the background and samples the areas behind unboxed readings (Drive's trip strip x 48-1120, y 696-776; Home's right column x 752-1120, y 520-776), and fails when more than about 1 % of the pixels leave p.dim under 4.5:1. New worlds are then checked automatically. The art files stay as they are.

## L14. The album cover ignores the world: a plain rounded square over Home's cut corners and ornament

Value 4, size M, ux (Music and phone). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Extras.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaParts.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt

**Seen:** HomeScreen draws the cover at (24,132), 310 px, exactly on the card's top left corner, clipped to Radius.Card. The world's card is another shape (Jantar scoops 19 px), and Modifier.card draws the corner ornament behind its content, so the cover hides it whenever a song plays. Home@Konkan+night.png shows the ornament that disappears. Media clips its cover to 22 px round corners in every world. PictureFrame already gives the driver's own pictures the world's frame through SkinShape.page().

**Do:** Add Modifier.cutToLook(corner) in PictureFrame.kt: with a skin shape, build page() once in drawWithCache, clip the content to it and stroke the same path with p.hair at 2 px; without a shape, today's RoundedCornerShape. Use it in Cover, HomeCover and AlbumArt, with HomeCover calling the shared Cover drawing. On Home, when the skin has a shape, inset the cover to (38,146) at 282 px so the card's edge shows all round, and draw the corner ornament again over its top left corner. Looks without a shape stay exactly as they are.

## L15. In looks with a cast, Meg blinks out when she changes pose and stands frozen while she thinks

Value 4, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMark.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt

**Seen:** CompanionMark (MegMark.kt) asks rememberDrawing for another id per state. That starts at null when the pose is not cached and decodes off-thread, so nothing is drawn until it is ready. It reads only motion.energy, whose target for Thinking is 0 (MegMotion.kt), so she stands still while the frame loop runs. YourTurn and Listening are drawn the same. MegPanel (over other apps) and ScreenRunLayer show only this mark, without the light line.

**Do:** 1) Load all four poses off the main thread as soon as the look is worn (in SkinBackdrop, or the warm-up item). 2) CompanionMark keeps the last non-null pose until the next is ready. 3) Use motion.time: Thinking rocks about the feet by about 6 degrees on a 1.2 s sine; YourTurn draws the closing ring of the plain mark around her; Alert draws the outgoing ring in p.warn. Keep the rings inside the mark's box so they never reach the words beside her. Tests: two Thinking frames 300 ms apart differ; with a held IO dispatcher a pose change never gives an empty frame.

## L16. The splash plays 3.85 s but loads nothing for Home, so a drawn world's hero, emblem, badges and Meg pop in after it

Value 4, size S, bug (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/CockpitApp.kt

**Seen:** BootScreen only animates (TOTAL_MS 3600 plus 250 ms). Home's drawings start at null in rememberDrawing and are decoded only once Home composes. The veil covers a fraction of a second. How long the empty stretch lasts on a device is not measured.

**Do:** Add SkinArtCache.warmHome(ctx, skin) on Dispatchers.IO: icon text, border, corner, emblem, hero, idle Meg and the three Home badges, at the same sample size Home will ask for, or it decodes twice. So it comes after the decode-at-size item. Start it from a LaunchedEffect(p.skin) in BootScreen, after the two boot drawings, because entered() clears the cache when the look is put on. With no splash, start it beside DesignCanvas. Drop the two boot pictures when the splash leaves. Test: after BootScreen, the hero and emblem are in the cache.

## L17. The splash's clock runs before its drawing is there, Welcome is in the plain font, and every world says EcoSport 1.0 EcoBoost

Value 4, size S, ux (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt

**Seen:** StandbyScreen.kt BootScreen: t0 is taken at the first frame while the closed drawing (visible only 0 to about 1.9 s) is still decoding. Welcome is set in CockpitFonts.Condensed at 68 although displayFont(68) gives the look's lettering. The line "EcoSport · 1.0 EcoBoost" has no p.fordMark check, which docs/teams/design.md:106 asked for.

**Do:** When the look has boot art, load both pictures first and wait for them before taking t0, under withTimeoutOrNull(500) so a bad file never holds the start; a touch still skips. Set Welcome in displayFont(68), smaller for p.skin.wide as Standby does. Show the EcoSport line only when p.fordMark, else the skin's name. Test with a held dispatcher: time stays 0 until the art arrives, and goes on without it after 500 ms.

## L18. Konkan and Natsu keep the blazing noon picture at night

Value 4, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Natsu.kt

**Seen:** The night skins in Konkan.kt and Natsu.kt use the same hero and wide drawings as the day ones. The Konkan night picture of Home shows a bright yellow sun on a dark card. kk_standby (moonlit lighthouse) and na_standby (dusk with fireflies) are the same 780x906 size, so they fit.

**Do:** In the night Figures use kk_standby and na_standby for hero, wide and standby; Konkan keeps framed = true. No new art is needed. Test that night and day ids differ, and render Home and Media at night.

## L19. The painted dial never does a needle sweep when Drive first opens

Value 4, size S, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Smoothed.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/DriveScreen.kt

**Seen:** smoothed() in Smoothed.kt starts at the target value, and TachArc in Tach.kt uses one rpm for both the arc and the needle. The dial is simply there when the screen opens.

**Do:** Give TachArc a separate needle value and sweep it to full scale and back once per process, only when the car stands still or the drive is simulated. The numbers and the arc keep showing the real rpm throughout. Any touch ends the sweep, and Reduced motion skips it.

## L20. The start-up screen says "Welcome" on Christmas and on every other day

Value 4, size S, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeParts.kt

**Seen:** The word is fixed in BootScreen (StandbyScreen.kt), and HomeParts.greeting knows only the hour. No code knows a festival.

**Do:** Add a small pure table of greetings by date. Ship only the fixed days now: 1 January, 26 January, 15 August and 25 December. Leave the table for moving festivals (Diwali, Holi, Eid) empty until someone has checked the dates against an official list; never guess one. Use it on the start-up screen and in Home's greeting, with a small drawn mark from the current look. Nothing when the unit's clock is not set. Add a switch in Settings.

## L21. Standby has an empty band where the week's drives could be collected as stamps

Value 4, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/data/Standby.kt, app/src/main/java/dev/kuntal/cockpit/data/DriveScore.kt

**Seen:** Below the row of facts on standby nothing is drawn: the dividers end at y 710 of 800.

**Do:** Seven small stamps, one per day, inked in the look's own style when that day had a scored drive, with the day's letter below. Use about 38 dp from y 716: the proposed 44 dp at y 726 plus a letter reaches 792 and leaves the screen when standby drifts. A day without a drive is just an outline, with no streak lost and no scolding. Demo trips get no stamp. Plan it together with the Lite standby strip.

## L22. At night the big pictures stay in full daylight

Value 4, size S, bug (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Natsu.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/HomeScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/screens/MediaScreen.kt

**Seen:** Home at night in Konkan shows a bright yellow sun over a moonlit scene, and in Natsu a blazing noon sky with white clouds on a navy screen. Both looks have night versions of the scene, dial and border, but reuse the daytime hero and wide pictures, and Drawing has no night setting.

**Do:** Give a look an optional light colour for its figures at night, and draw hero, wide and road pictures with it multiplied in. I tried a blue-violet (7F8CC8) on both heroes: they read as dusk and stop glaring, though Konkan's sun turns brownish, so each world needs its own tint judged by eye. Leave out Meg's companion, the needle, the warning badges and the standby pictures, which are already night scenes. Proper night drawings can replace the tint later.

## L23. Scenery behind the readings drops them under 4.5:1 in several worlds, worst with the Konkan night moon

Value 3, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Konkan.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Natsu.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/worlds/Ukiyo.kt, app/src/test/java/dev/kuntal/cockpit/ui/theme/PaletteContrastTest.kt

**Seen:** In the Home@Konkan+night picture the moon sits behind Fuel and Coolant; dim text on it measures 3.5:1. A calculation at the current .4 strength over the 752-1120 column finds pixels under 4.5:1 in most worlds: Natsu day 5.4 % of the area, Ukiyo 3.0 %, Konkan night 2.5 %, the others about 1 % or less. Whether text falls on those pixels was only seen in Konkan.

**Do:** Add a strength to Scenery, about .22 for Konkan night, and set Natsu day and Ukiyo by the same measure. Add a contrast test over all worlds that checks dim text against the scenery where readings are drawn.

## L24. The drawn needle hides the numeral it points at

Value 3, size S, ux (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Tach.kt

**Seen:** Tach.kt: numerals sit at radius 238 and the drawn needles run from 344 down to 174-224; Dial's own needle stops at 244. A mock-up of all thirteen needles at 4000 rpm shows the 4 crossed in every world, and hard to read in Highway, Jantar, Timberline and Starlite.

**Do:** Redraw the numeral nearest the needle on top of it, with a thin halo in the background colour, in the draw phase and from the already measured text.

## L25. Maps, Last trip and Trip A share one badge

Value 3, size S, bug (Look and craft). Files: app/src/main/java/dev/kuntal/cockpit/ui/components/Badges.kt

**Seen:** Badges.kt maps several icons to the same route badge, so three different things carry the same drawing.

**Do:** badges.route for Ic.Nav only and badges.camera for Ic.Camera only; the others fall back to their own icon. Test that no two entries on one screen share a badge.

## L26. The first icon of a drawn look reads and parses the whole icon family on the main thread

Value 3, size S, risk (Engineering). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/Icons.kt

**Seen:** drawnIcon (Icons.kt) calls SkinArtCache.icon inside remember, during composition. icons() then runs PathParser on every line of the family's file (21 to 104 KB) before returning one icon. It happens at a cold start in a drawn look and at the first tap on each look in the gallery. The time was not measured.

**Do:** Keep two maps: per family, name to path text (split lines only), and (set, name) to parsed Path, filled the first time that icon is asked for. Read the text map of the look being worn off the main thread from SkinBackdrop or the splash warm-up, and keep the synchronous fallback so no icon is ever blank. Tests: asking for one icon parses exactly one path, and every Ic name resolves in every family.

## L27. Meg's figure vanishes for a moment at each new pose and after a theme change

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/voice/MegMark.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/SkinArtCache.kt

**Seen:** CompanionMark draws only `pose?.let`, rememberDrawing is null until the new pose is decoded, and SkinArtCache.entered clears the store on a theme change. Nothing stands in meanwhile. How long it lasts was not measured.

**Do:** Keep the last pose until the new one is ready, show the plain glyph while nothing is loaded, preload the look's four poses, and keep drawings shared by a look's day and night. Test.

## L28. A see-through picture gets a black box after the next start

Value 3, size S, bug (Breaking it). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/OwnPictures.kt, app/src/main/java/dev/kuntal/cockpit/ui/components/PictureFrame.kt, app/src/test/java/dev/kuntal/cockpit/ui/theme/OwnPicturesTest.kt

**Seen:** OwnPictures.put saves every picture with CompressFormat.JPEG, which has no transparency, but shows the in-memory bitmap. It looks right until the restart. Still so in today's uncommitted version.

**Do:** Save as PNG when b.hasAlpha(). PictureFrame fills the page with p.s2 first. Test a round trip through the file. Coordinate with the uncommitted change in the same file.

## L29. The scenery behind the screens has no dawn or dusk

Value 3, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/theme/Theme.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt

**Seen:** SkinBackdrop in Theme.kt draws the scene at a fixed strength on a flat background and never looks at the time.

**Do:** Around sunrise and sunset, lay a soft band of the look's own warm colour behind the hills, stepped in the style of the drawing rather than a smooth gradient. The upper third of the scene pictures is nearly clear, so the band shows. Use half strength in night colours, change it at most once a minute, and test that text keeps 4.5 to 1 at the strongest point. Nothing without a known place. The three plain looks stay flat, as their design notes ask.

## L30. Standby could show tonight's real moon

Value 3, size M, idea (Product and future). Files: app/src/main/java/dev/kuntal/cockpit/ui/screens/StandbyScreen.kt, app/src/main/java/dev/kuntal/cockpit/ui/theme/Skin.kt, art/konkan/standby.svg

**Seen:** Every standby picture is a fixed drawing. I looked at the twelve hand-made ones: most show a full moon every night, Natsu and Timberline a thin crescent every night, and Ukiyo has no moon at all.

**Do:** One shaded disc for all will not work. In Four Colours, Starlite and Arcana something stands in front of the moon, in Monsoon and Shan Shui clouds cross it, and Natsu and Timberline are already crescents. Start with Highway, Konkan and Neon Rain, where the disc is nearly free: work out the phase from the date and lay a shadow in the look's night colour over the drawn circle, taking the circle from the source drawing. The other worlds need the moon redrawn on its own layer. Nothing when the clock is not set.
