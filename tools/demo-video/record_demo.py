#!/usr/bin/env python3
"""
Records the Cockpit demo: a scripted four-minute drive on the real app, with Meg's commands, captioned.

Run it on a computer with adb and ffmpeg, with the head unit (or a hardware-accelerated Android Studio emulator, 1280x800) attached
and a debug build of Cockpit installed:

    python3 tools/demo-video/record_demo.py                  # -> cockpit-demo.mp4
    python3 tools/demo-video/record_demo.py --call "Aarav"   # also calls that contact for a few seconds (a real call!)

What it does:
  1. Reads the app's current data source, then switches to the simulator, which replays the scripted drive (make_drive.py).
  2. Starts recording: scrcpy when installed (smooth, and records Meg's voice on Android 11+), otherwise `adb shell screenrecord`
     (video only, restarted every 170 s because Android caps it at 3 minutes).
  3. Plays the timeline below: Meg's lines go in through the debug MEG_SAY broadcast, exactly as if they were heard.
  4. Puts the data source back, pulls the recording and burns in captions (an .srt is written next to the video either way).

Nothing here needs root. The replay hook, run-as and MEG_SAY only work on a debug (debuggable) build.
"""
import argparse, json, os, re, shutil, subprocess, sys, tempfile, time

PKG = "dev.kuntal.cockpit"
HERE = os.path.dirname(os.path.abspath(__file__))
CSV_NAME = "000001-session-demo.csv"
DESIGN_W, DESIGN_H = 1280, 800                      # the app's canvas; taps are given in it and scaled to the screen

# (seconds from launch, kind, text or action). "say" = what the driver says to Meg; "caption" = narration.
TIMELINE = [
    (2, "caption", "Parked. Cockpit is the car's home screen"),
    (10, "say", "Hey Meg, play Arijit Singh"),
    (24, "key", "KEYCODE_HOME"),
    (28, "caption", "Pulling away: speed, rpm, gear and boost come live from the car"),
    (32, "say", "open the drive screen"),
    (44, "say", "volume twenty"),
    (54, "say", "next song"),
    (64, "say", "like this song"),
    (74, "say", "forward 30 seconds"),
    (84, "say", "shuffle karo"),
    (96, "call", None),                              # only with --call NAME
    (122, "caption", "Highway: the coolant climbs past 105 °C and Cockpit asks the driver to acknowledge it"),
    (134, "tap", (560, 645)),                        # the warning's OK button
    (136, "caption", "Acknowledged: it stays as a reminder at the top until the engine cools"),
    (146, "say", "find a petrol pump"),
    (162, "key", "KEYCODE_HOME"),
    (166, "caption", "Slowing down"),
    (176, "say", "show the video"),
    (190, "key", "KEYCODE_HOME"),
    (200, "caption", "Parked"),
    (204, "say", "mute"),
    (214, "say", "unmute"),
    (224, "tap", (225, 720)),                        # Home: the parking sensors tile
    (226, "caption", "Parking sensors"),
    (238, "caption", "End of the drive"),
]
TOTAL = 244
SCREENRECORD_SEG = 170


def run(cmd, check=False, **kw):
    return subprocess.run(cmd, capture_output=True, text=True, check=check, **kw)


class Device:
    def __init__(self, serial):
        self.base = ["adb"] + (["-s", serial] if serial else [])

    def sh(self, *a, check=False):
        return run(self.base + ["shell", *a], check=check)

    def bg(self, *a):
        subprocess.Popen(self.base + ["shell", *a], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def size(self):
        m = re.findall(r"(\d+)x(\d+)", self.sh("wm", "size").stdout)
        return (int(m[-1][0]), int(m[-1][1])) if m else (DESIGN_W, DESIGN_H)


def current_source(dev):
    xml = dev.sh("run-as", PKG, "cat", "shared_prefs/cockpit_settings.xml").stdout
    m = re.search(r'name="source">([^<]+)<', xml)
    return m.group(1) if m else "Simulator"


def install_drive(dev, tmp):
    csv = os.path.join(tmp, CSV_NAME)
    run([sys.executable, os.path.join(HERE, "make_drive.py"), csv], check=True)
    run(dev.base + ["push", csv, "/data/local/tmp/" + CSV_NAME], check=True)
    # adb shell joins its arguments into one command line, so the inner script is quoted as one word for the device's shell
    r = dev.sh("run-as", PKG, "sh", "-c", f"'mkdir -p files/sessions && cp /data/local/tmp/{CSV_NAME} files/sessions/{CSV_NAME}'")
    if r.returncode != 0:
        sys.exit("Could not copy the drive into the app (is a debug build of Cockpit installed?): " + r.stderr.strip())


class Recorder:
    """scrcpy when available (smooth, with audio on Android 11+), else screenrecord in 170 s pieces."""

    def __init__(self, dev, out_dir, force):
        self.dev, self.out_dir, self.parts, self.proc = dev, out_dir, [], None
        self.kind = "scrcpy" if force != "screenrecord" and shutil.which("scrcpy") else "screenrecord"
        self.seg = 0

    def start(self):
        if self.kind == "scrcpy":
            f = os.path.join(self.out_dir, "rec.mkv")
            flags = run(["scrcpy", "--help"]).stdout
            quiet = "--no-playback" if "--no-playback" in flags else "--no-display"
            cmd = ["scrcpy", quiet, "--record=" + f, "--max-fps=30"]
            if self.dev.base[1:]:
                cmd += ["--serial=" + self.dev.base[2]]
            self.proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            self.parts.append(f)
        else:
            self._screenrecord()

    def _screenrecord(self):
        name = f"/sdcard/cockpit-demo-{self.seg}.mp4"
        self.proc = subprocess.Popen(self.dev.base + ["shell", "screenrecord", "--bit-rate", "12000000",
                                                      "--time-limit", str(SCREENRECORD_SEG + 5), name],
                                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self.parts.append(name); self.seg += 1

    def tick(self, t):
        if self.kind == "screenrecord" and t >= self.seg * SCREENRECORD_SEG:
            self.dev.sh("pkill", "-INT", "screenrecord"); time.sleep(0.5); self._screenrecord()

    def stop(self):
        if self.kind == "scrcpy":
            self.proc.terminate()
            try: self.proc.wait(timeout=20)
            except subprocess.TimeoutExpired: self.proc.kill()
            return self.parts
        self.dev.sh("pkill", "-INT", "screenrecord"); time.sleep(3)
        local = []
        for p in self.parts:
            f = os.path.join(self.out_dir, os.path.basename(p))
            run(self.dev.base + ["pull", p, f]); self.dev.sh("rm", p)
            if os.path.exists(f) and os.path.getsize(f) > 0: local.append(f)
        return local


def srt_time(t):
    ms = int(round(t * 1000)); h, ms = divmod(ms, 3_600_000); m, ms = divmod(ms, 60_000); s, ms = divmod(ms, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def write_srt(events, path):
    """Narration stays up 6 s, a driver's line 4 s; each line ends early if the next one starts."""
    rows = [(e["t"], (f"You: “{e['text']}”" if e["kind"] == "say" else e["text"]), 4.0 if e["kind"] == "say" else 6.0)
            for e in events if e["kind"] in ("say", "caption")]
    with open(path, "w") as f:
        for i, (t, text, dur) in enumerate(rows):
            end = min(t + dur, rows[i + 1][0] - 0.1) if i + 1 < len(rows) else t + dur
            f.write(f"{i + 1}\n{srt_time(t)} --> {srt_time(end)}\n{text}\n\n")


def finish(parts, srt, out, offset):
    tmp = os.path.dirname(srt)
    joined = os.path.join(tmp, "joined.mp4")
    if len(parts) == 1:
        run(["ffmpeg", "-y", "-v", "error", "-i", parts[0], "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p",
             "-c:a", "aac", joined], check=True)
    else:
        lst = os.path.join(tmp, "list.txt")
        with open(lst, "w") as f:
            f.writelines(f"file '{p}'\n" for p in parts)
        run(["ffmpeg", "-y", "-v", "error", "-f", "concat", "-safe", "0", "-i", lst, "-c:v", "libx264", "-preset", "veryfast",
             "-crf", "20", "-pix_fmt", "yuv420p", joined], check=True)
    shifted = os.path.join(tmp, "captions.srt")
    with open(srt) as f_in, open(shifted, "w") as f_out:          # the recording starts a little after launch
        def shift(m):
            parts_ = [int(x) for x in re.split("[:,]", m.group(0))]
            t = max(0.0, parts_[0] * 3600 + parts_[1] * 60 + parts_[2] + parts_[3] / 1000 - offset)
            return srt_time(t)
        f_out.write(re.sub(r"\d\d:\d\d:\d\d,\d\d\d", shift, f_in.read()))
    sidecar = os.path.splitext(out)[0] + ".srt"
    shutil.copy(shifted, sidecar)
    style = "FontName=Sans,FontSize=22,PrimaryColour=&H00FFFFFF,BackColour=&H90000000,BorderStyle=4,Outline=0,MarginV=24"
    burn = run(["ffmpeg", "-y", "-v", "error", "-i", joined, "-vf", f"subtitles={shifted}:force_style='{style}'",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p", "-c:a", "copy", out])
    if burn.returncode != 0:
        shutil.copy(joined, out)
        print("Captions could not be burned in (this ffmpeg has no libass); they are in", sidecar)
    print("Wrote", out)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("-o", "--out", default="cockpit-demo.mp4")
    ap.add_argument("-s", "--serial", help="adb serial, when more than one device is attached")
    ap.add_argument("--call", metavar="NAME", help="include the phone scene: Meg calls this contact, hung up after 8 s")
    ap.add_argument("--recorder", choices=["auto", "screenrecord"], default="auto")
    ap.add_argument("--limit", type=float, default=TOTAL, help="stop after this many seconds (for a quick test)")
    a = ap.parse_args()
    for tool in ("adb", "ffmpeg"):
        if not shutil.which(tool): sys.exit(f"{tool} is not on PATH")

    dev = Device(a.serial)
    if "1" not in dev.sh("getprop", "sys.boot_completed").stdout:
        sys.exit("No booted device on adb.")
    w, h = dev.size()
    sx, sy = w / DESIGN_W, h / DESIGN_H
    tmp = tempfile.mkdtemp(prefix="cockpit-demo-")
    original = current_source(dev)
    print(f"Screen {w}x{h}; data source now {original}; recorder:", end=" ")
    install_drive(dev, tmp)

    dev.sh("svc", "power", "stayon", "true"); dev.sh("input", "keyevent", "KEYCODE_WAKEUP")
    dev.sh("am", "force-stop", PKG)
    rec = Recorder(dev, tmp, a.recorder); print(rec.kind)
    events = []
    t0 = time.time()
    rec.start()
    rec_started = time.time() - t0
    dev.sh("am", "start", "-n", f"{PKG}/.MainActivity", "--es", "replay", CSV_NAME, "--ez", "noboot", "true",
           "--es", "set", "source=Simulator")
    try:
        for t, kind, what in TIMELINE:
            if t > a.limit: break
            while time.time() - t0 < t:
                rec.tick(time.time() - t0); time.sleep(0.1)
            now = time.time() - t0
            if kind == "say":
                dev.bg("am", "broadcast", "-a", f"{PKG}.MEG_SAY", "--es", "text", f"'{what}'")
            elif kind == "key":
                dev.bg("input", "keyevent", what)
            elif kind == "tap":
                dev.bg("input", "tap", str(round(what[0] * sx)), str(round(what[1] * sy)))
            elif kind == "call":
                if not a.call: continue
                dev.bg("am", "broadcast", "-a", f"{PKG}.MEG_SAY", "--es", "text", f"'call {a.call}'")
                events.append({"t": now, "kind": "say", "text": f"call {a.call}"})
                time.sleep(14); dev.bg("input", "keyevent", "KEYCODE_ENDCALL"); time.sleep(2); dev.bg("input", "keyevent", "KEYCODE_HOME")
                continue
            if kind in ("say", "caption"):
                events.append({"t": now, "kind": kind, "text": what})
            print(f"{now:6.1f}s {kind}: {what}", flush=True)
        while time.time() - t0 < min(TOTAL, a.limit):
            rec.tick(time.time() - t0); time.sleep(0.2)
    finally:
        parts = rec.stop()
        dev.sh("am", "force-stop", PKG)                       # launch extras are read in onCreate: a fresh start applies them
        dev.sh("am", "start", "-n", f"{PKG}/.MainActivity", "--es", "set", f"source={original}")
        dev.sh("svc", "power", "stayon", "false")
        print("Data source back to", original)
    if not parts: sys.exit("The recording is empty.")
    srt = os.path.join(tmp, "events.srt")
    write_srt(events, srt)
    with open(os.path.join(tmp, "timeline.json"), "w") as f:
        json.dump(events, f, indent=1)
    finish(parts, srt, os.path.abspath(a.out), rec_started)


if __name__ == "__main__":
    main()
