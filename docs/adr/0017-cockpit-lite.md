# ADR-0017: Cockpit Lite, the same app without car data

Status: Accepted (owner request, 2026-12-22: "one more app without OBD adapter data")

## Context
Half of Cockpit needs hardware the owner does not have yet: the OBD adapter (gauges, engine, fuel level, fault codes) and the Canbox
(doors, climate, radar). Until then those screens show a simulated drive or "No data". The owner wants a second app that has only what
works on its own: music, maps, phone, apps, Meg, and what a GPS can tell.

## Decision
- One code base, one switch. Build type `lite` sets `BuildConfig.CAR_DATA` to false; `SettingsStore` puts it into `Settings.carData`
  and everything reads it there, so tests flip it without another build. It is never stored, and `Settings.sanitized()` enforces it:
  no simulator, no demo data, no engine sound, no adapter, whatever a file or a change says.
- The speed comes from the GPS as one more `VehicleSource` (`GpsSpeed`, `SourceKind.Gps`). Trip A, the trip history, the drive score
  and "while moving" rules work from the speed alone, so they run unchanged. No rpm, fuel or temperature is ever estimated from it.
- What only the car could fill is left out, not greyed: the Drive, Car, Parking and Sound screens, the Climate tile, Connections,
  Simulator, boost and fuel in Trips. Diagnostics becomes Service (the dates). Meg says that this app does not read the car.
- The vehicle service holds the GPS (type `location`) while Cockpit is on screen, while a trip is open, and ten minutes after, so a
  drive is recorded behind Maps without asking for location "all the time".
- It installs beside Cockpit (`dev.kuntal.cockpit.lite`), with its own settings and trips.

## Consequences
+ Everything on screen is real from the first drive, with nothing to buy or pair.
+ A fix in a shared screen reaches both apps; `DailyLiteTest` fails if a Lite screen names the adapter, the engine or a demo.
- A new screen that needs the car must be added to the lists in `Dest`, `HomeTile` and `HomeLink`.
- GPS speed lags a second or two, is missing in tunnels and basements, and a drive is recorded only if Cockpit was opened for it.
- With both apps open, both listen for "Hey Meg": keep one closed.
