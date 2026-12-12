#!/usr/bin/env python3
"""
The scripted drive the demo video replays (record_demo.py pushes it to the app's sessions/ folder): 20 s parked, pull away through
the gears, city, highway where the coolant climbs past 105 °C and the fuel drops under 12 %, slow down, park. Usage:
    python3 make_drive.py out.csv
Columns are SessionCsv's (vehicle/src/main/kotlin/dev/kuntal/cockpit/vehicle/SessionCsv.kt), one sample every 250 ms.
"""
import math, sys
RATIO = [150, 80, 55, 42, 33, 28]; UP = [30, 55, 80, 105, 130]
PREFIX = 20.0                      # parked while the app finishes starting
def speed(t):                      # km/h at drive time t (s)
    pts = [(0, 0), (6, 18), (14, 38), (24, 52), (40, 60), (55, 48), (62, 55), (80, 95), (92, 112), (140, 116),
           (160, 70), (175, 40), (188, 12), (195, 0), (400, 0)]
    for (a, va), (b, vb) in zip(pts, pts[1:]):
        if a <= t <= b:
            x = (t - a) / (b - a); x = x * x * (3 - 2 * x)
            return va + (vb - va) * x
    return 0.0
def gear(v): return 1 + sum(1 for u in UP if v >= u)
def coolant(t):                    # warms up, runs hot on the highway (warning at 105), recovers when slowing
    if t < 85: return 82 + 10 * min(1, (t + PREFIX) / 90)
    if t < 112: return 92 + 16 * (t - 85) / 27
    if t < 150: return 108 - 14 * (t - 112) / 38
    return 94
def fuel(t): return max(10.5, 13.6 - 2.6 * max(0, t - 60) / 90)       # crosses 12 % (low fuel) on the highway
out = ["tsMs,rpm,speedKmh,coolantC,intakeC,ambientC,oilC,mapKpa,baroKpa,throttlePct,loadPct,fuelPct,batteryV"]
dt = 0.25; T = PREFIX + 260
prev = 0.0
for i in range(int(T / dt) + 1):
    ts = i * dt; t = ts - PREFIX
    v = speed(t) if t >= 0 else 0.0
    acc = (v - prev) / dt; prev = v
    rpm = 820 + 20 * math.sin(ts * 3) if v < 3 else max(1100, v * RATIO[gear(v) - 1])
    thr = 12 if v < 3 else max(5, min(95, 18 + acc * 9))
    load = 20 if v < 3 else max(10, min(98, 25 + acc * 10 + v * 0.2))
    mapk = 33 + thr * 1.6 if thr > 30 else 35 + thr
    out.append(",".join(str(round(x, 2)) if isinstance(x, float) else str(x) for x in [
        int(ts * 1000), round(rpm), round(v, 2), round(coolant(t), 1), 41.0 + v * 0.05, 31.0, round(coolant(t) + 6, 1),
        round(mapk, 1), 100.0, round(thr, 1), round(load, 1), round(fuel(t), 2), 14.1 if v > 3 else 13.9]))
open(sys.argv[1], "w").write("\n".join(out) + "\n")
print(len(out) - 1, "samples,", T, "s")
