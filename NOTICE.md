# Notices

The MIT licence in `LICENSE` covers the code and documentation written for this project. It does **not** cover the items below.

## Trademarks (not licensed)

Ford, the Ford Blue Oval and related marks are registered trademarks of Ford Motor Company. Blaupunkt, Palm Bay, Android, Android Auto and Apple CarPlay are trademarks of their respective owners.

This is an independent, non-commercial personal project. It is **not affiliated with, authorised by or endorsed by** Ford Motor Company, Blaupunkt or any other manufacturer. The Blue Oval appears only so the interface can be seen as it looks on the author's own car (`docs/design/site/assets/brand/`, `docs/design/site/assets/brand.js` and the screenshots in `docs/design/site/shots/`). No trademark right is granted by this repository. If you hold rights in any of these marks and want them removed, open an issue and they will be removed.

The logo file is the flat vector `Ford_logo_flat.svg` from Wikimedia Commons; its navy is lifted slightly so it reads on a dark screen.

## Fonts (SIL Open Font License 1.1)

Barlow, Barlow Condensed, Big Shoulders Display, JetBrains Mono and Space Grotesk are bundled in `docs/design/site/assets/fonts/`, each with its licence text (`OFL-*.txt`). Ford's own typeface (FordAntenna) is proprietary and is not included; Barlow stands in for it.

The app itself is set in Fira Sans Condensed and Fira Sans Extra Condensed, and the Night Post theme's large lettering in Bangers. Their files are in `app/src/main/res/font/` and their licences in `app/src/main/assets/licenses/`.

## Night Post drawings

The characters, emblem, icons and scenery of the Night Post theme (`art/nightpost/`, `app/src/main/res/drawable-nodpi/np_*.webp`, `app/src/main/res/raw/ink_icons.txt`) are original work made for this project and are covered by its licence. Pictures a driver chooses for "Your pictures" stay on their unit and are no part of it.

## Third-party tools

The ELM327 emulator used for the integration test (`tools/elm-emu.sh`) is the open-source `ELM327-emulator` Python package, installed on demand into `tools/.venv` and not committed.

## Safety

Experimental software for a car head unit, provided without warranty. It is read-only toward the vehicle (ELM327 `AT` configuration commands and OBD-II Mode 01 reads only, enforced in code and tests). It is not safety-certified: do not operate the display while driving.
