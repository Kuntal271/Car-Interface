# The night round of 24 December 2026: who builds what

A hundred roles read the app at `448e43b`; ten department leads checked what they found. 354 findings stayed, one file per area here.
Every finding names the files, what was seen and what to do. Two entries may describe one fault: fix it once, name both in the commit.

| Team | Takes |
|---|---|
| car | car.md C4 C5 C7 C8 C12 C13 C15-C18 C21 C22 C27 C30 C31 C37-C40 C44-C46 C49 |
| core | car.md C1-C3 C9-C11 C14 C19 C20 C23-C26 C28 C32 C34-C36 C41-C43 C47; shell.md S11 S16 |
| home | shell.md S2-S5 S12 S15 S17 S21-S24 S32-S38 S41 S42 S51 S54 S56; car.md C29 C33 |
| settings | shell.md S6 S13 S19 S20 S25-S27 S39 S43-S47 S49 S50 S52 S53 S55 S57 S58; meg-android.md M14 M15 M36 M37 |
| maps | maps.md, all |
| media | media.md, all; meg-android.md M25 M27 |
| meg | meg-core.md M1-M7 M9-M13 M15 M17 M19-M23 M25 M28 M29 M32 |
| phrases | meg-core.md M14 M16 M18 M24 M26 M27 M33-M47 M52 |
| speech | meg-android.md M1 M3-M5 M11 M16 M24 M28 M29 M31-M34 |
| guard | meg-core.md M8 M30 M31 M48-M51; meg-android.md M2 M6-M10 M12 M13 M17-M23 M26 M30 M35 M38 |
| design | look.md, all but what touches `ui/theme/`; shell.md S28 S29 S31 S46 S48 |
| lead | everything in `ui/theme/`, the drawings, shell.md S1 S7-S10 S14 S18 S30, car.md C6 C48 |

Rules of the round
- Branch `claude/team-<team>` from `claude/intelligent-hamilton-yxm348`. Value 5 first, then 4, then 3. One commit per finding or small group,
  pushed as soon as it is green: the lead merges as they come, so a half-done list is worth something.
- Not yours: `ui/theme/`, `art/`, `res/drawable-nodpi/`, `res/raw/*_icons.txt`, other teams' findings. When a shared file must change
  (CockpitApp.kt, Settings.kt, LocalGrammar.kt), change as few lines as you can.
- A finding you cannot confirm in today's code, or whose cure costs more than it gives: leave it and say why in one line.
- Every fix gets a test that fails without it. Run the tests of what you touched, compile and detekt; the lead runs the full gate.
- No live call to any paid service, no key, no new permission, no new place the driver's data goes. Meg's network answers are mocked in tests.
- Nothing may cover the screen or Meg. English and Hinglish, offline first. No invented figure is ever shown as real.
- Owner's calls stay the owner's: removing the demo's stand-in screens, reading messages aloud, a paid map or traffic provider.
