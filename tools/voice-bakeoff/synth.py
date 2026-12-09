#!/usr/bin/env python3
"""Meg voice bake-off: render the test replies with each cloud voice, ready for the blind listening page.

    python3 tools/voice-bakeoff/synth.py voices                     # list candidate voices per vendor -> out/voices.json
    python3 tools/voice-bakeoff/synth.py audition                   # 3 voices x 4 vendors x 2 lines -> out/audition/
    python3 tools/voice-bakeoff/synth.py bakeoff --picks picks.json # the 20 lines with each vendor's chosen voice -> out/bakeoff/
    python3 tools/voice-bakeoff/synth.py eleven-study --voices id1,id2 # Eleven only: every line with and without its mood tag,
                                                                      # plus Hinglish from Latin script, per voice -> out/study/
    add --only eleven,gemini to limit vendors, --dry-run to print requests without sending them.

Keys come from ELEVENLABS_API_KEY, GEMINI_API_KEY, SARVAM_API_KEY, CARTESIA_API_KEY. In a Claude cloud session the network proxy
injects saved credentials, so an unset key is sent as a placeholder and replaced on the way out. Every clip is loudness-normalised
(EBU R128, -16 LUFS) and converted to the same MP3 format, so no vendor wins by being louder. Standard library + ffmpeg only.
"""
import argparse, base64, json, os, subprocess, sys, tempfile, time, urllib.error, urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "out"
LINES = json.loads((HERE / "lines.json").read_text(encoding="utf-8"))

# Meg's moods, as each engine understands them. Eleven v4 reads free-form audio tags; Gemini takes a spoken instruction;
# Cartesia takes an emotion field (English only per third-party reports; a 400 falls back to none); Bulbul has no emotion control.
ELEVEN_TAG = {"warm": "[warmly]", "cheerful": "[cheerfully]", "calm": "[calmly]", "concerned": "[concerned]",
              "apologetic": "[apologetically]", "playful": "[playfully]"}
GEMINI_STYLE = {"warm": "Say this warmly, like a friendly co-driver", "cheerful": "Say this cheerfully, with a smile",
                "calm": "Say this calmly and evenly", "concerned": "Say this with calm concern, serious but not alarmed",
                "apologetic": "Say this apologetically and gently", "playful": "Say this playfully, with a light laugh"}
CARTESIA_EMOTION = {"warm": "content", "cheerful": "happy", "calm": "calm", "concerned": "worried",
                    "apologetic": "apologetic", "playful": "excited"}

GEMINI_VOICES = ["Kore", "Aoede", "Leda"]           # prebuilt voices; Google has no API to list them, so names are fixed here
SARVAM_VOICES = ["priya", "ritu", "neha"]           # bulbul:v3 speakers (lowercase); a 400 retries without a speaker
CARTESIA_VERSION = "2026-03-01"


def key(env):
    return os.environ.get(env) or "proxy-injected"


def http(method, url, headers, body=None, dry=False):
    """Returns (status, bytes, first_byte_ms, total_ms). Never raises for HTTP errors."""
    data = json.dumps(body).encode() if body is not None else None
    if dry:
        print("DRY", method, url, json.dumps(body, ensure_ascii=False)[:300] if body else "")
        return 0, b"", 0, 0
    req = urllib.request.Request(url, data=data, method=method, headers={**headers, "Content-Type": "application/json"})
    t0 = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            first = r.read(1)
            t1 = time.monotonic()
            rest = r.read()
            return r.status, first + rest, round((t1 - t0) * 1000), round((time.monotonic() - t0) * 1000)
    except urllib.error.HTTPError as e:
        return e.code, e.read(), 0, round((time.monotonic() - t0) * 1000)
    except (urllib.error.URLError, TimeoutError) as e:
        return -1, str(e).encode(), 0, round((time.monotonic() - t0) * 1000)


def lang2(line):
    return "en" if line["lang"] == "en" else "hi"


# ---- vendors: each render() returns (status, audio bytes, input format for ffmpeg or None, timing dict, notes) ----

class Eleven:
    name, base = "eleven", "https://api.elevenlabs.io"
    hdr = property(lambda self: {"xi-api-key": key("ELEVENLABS_API_KEY")})

    def __init__(self, dry):
        self.dry, self.model = dry, None

    def pick_model(self):
        st, b, *_ = http("GET", self.base + "/v1/models", self.hdr, dry=self.dry)
        ids = [m.get("model_id", "") for m in json.loads(b)] if st == 200 else []
        for want in ("eleven_v4_turbo", "eleven_v4", "eleven_v3"):
            if want in ids or not ids:
                return want
        turbo = [i for i in ids if "v4" in i]
        return turbo[0] if turbo else ids[0]

    def voices(self):
        st, b, *_ = http("GET", self.base + "/v1/voices", self.hdr, dry=self.dry)
        if st != 200:
            return []
        out = []
        for v in json.loads(b).get("voices", []):
            lab = v.get("labels") or {}
            out.append({"id": v["voice_id"], "name": v.get("name"), "gender": lab.get("gender"), "accent": lab.get("accent"),
                        "language": lab.get("language")})
        out.sort(key=lambda v: (v["gender"] != "female", "india" not in str(v["accent"]).lower() and v["language"] != "hi"))
        return out

    def render(self, line, voice, text, tag=True):
        self.model = self.model or self.pick_model()
        spoken = f"{ELEVEN_TAG[line['mood']]} {text}" if tag else text
        body = {"text": spoken, "model_id": self.model, "language_code": lang2(line)}
        url = f"{self.base}/v1/text-to-speech/{voice}/stream?output_format=mp3_44100_128"
        st, b, fb, tot = http("POST", url, self.hdr, body, self.dry)
        notes = [f"model {self.model}", "tag " + ELEVEN_TAG[line["mood"]] if tag else "no tag"]
        if st == 400:
            body.pop("language_code")
            st, b, fb, tot = http("POST", url, self.hdr, body, self.dry)
            notes.append("no language_code")
        return st, b, "mp3", {"first_byte_ms": fb, "total_ms": tot}, notes


class Gemini:
    name, model = "gemini", "gemini-3.1-flash-tts-preview"
    url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-tts-preview:generateContent"

    def __init__(self, dry):
        self.dry = dry

    def voices(self):
        return [{"id": v, "name": v} for v in GEMINI_VOICES]

    def render(self, line, voice, text):
        prompt = f"{GEMINI_STYLE[line['mood']]}: {text}"
        body = {"contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {"responseModalities": ["AUDIO"],
                                     "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": voice}}}}}
        st, b, fb, tot = http("POST", self.url, {"x-goog-api-key": key("GEMINI_API_KEY")}, body, self.dry)
        audio = b
        if st == 200:
            part = json.loads(b)["candidates"][0]["content"]["parts"][0]["inlineData"]
            audio = base64.b64decode(part["data"])          # 24 kHz signed 16-bit mono PCM
        return st, audio, "s16le", {"first_byte_ms": fb, "total_ms": tot, "streamed": False}, [f"model {self.model}", "style: " + GEMINI_STYLE[line["mood"]]]


class Sarvam:
    name, url, model = "sarvam", "https://api.sarvam.ai/text-to-speech", "bulbul:v3"

    def __init__(self, dry):
        self.dry = dry

    def voices(self):
        return [{"id": v, "name": v} for v in SARVAM_VOICES]

    def render(self, line, voice, text):
        body = {"text": text, "target_language_code": "en-IN" if line["lang"] == "en" else "hi-IN", "speaker": voice,
                "model": self.model, "pace": 1.0}
        h = {"api-subscription-key": key("SARVAM_API_KEY")}
        st, b, fb, tot = http("POST", self.url, h, body, self.dry)
        notes = [f"model {self.model}", "no emotion control"]
        if st == 400:
            body.pop("speaker")
            st, b, fb, tot = http("POST", self.url, h, body, self.dry)
            notes.append("speaker refused, default voice")
        audio = base64.b64decode(json.loads(b)["audios"][0]) if st == 200 else b
        return st, audio, None, {"first_byte_ms": fb, "total_ms": tot, "streamed": False}, notes


class Cartesia:
    name, base, model = "cartesia", "https://api.cartesia.ai", "sonic-3.6"
    hdr = property(lambda self: {"X-API-Key": key("CARTESIA_API_KEY"), "Cartesia-Version": CARTESIA_VERSION})

    def __init__(self, dry):
        self.dry = dry

    def voices(self):
        st, b, *_ = http("GET", self.base + "/voices?limit=100", self.hdr, dry=self.dry)
        if st != 200:
            return []
        data = json.loads(b)
        items = data.get("data", data) if isinstance(data, dict) else data
        out = [{"id": v["id"], "name": v.get("name"), "gender": v.get("gender"), "language": v.get("language")} for v in items]
        out.sort(key=lambda v: (str(v["gender"]).lower() not in ("feminine", "female"), v["language"] != "hi"))
        return out

    def render(self, line, voice, text):
        body = {"model_id": self.model, "transcript": text, "voice": {"mode": "id", "id": voice}, "language": lang2(line),
                "output_format": {"container": "mp3", "sample_rate": 44100, "bit_rate": 128000},
                "generation_config": {"emotion": CARTESIA_EMOTION[line["mood"]]}}
        url = self.base + "/tts/bytes"
        st, b, fb, tot = http("POST", url, self.hdr, body, self.dry)
        notes = [f"model {self.model}", "emotion " + CARTESIA_EMOTION[line["mood"]]]
        if st == 400:
            body.pop("generation_config")
            st, b, fb, tot = http("POST", url, self.hdr, body, self.dry)
            notes[-1] = "emotion refused, none"
        return st, b, "mp3", {"first_byte_ms": fb, "total_ms": tot}, notes


VENDORS = {c.name: c for c in (Eleven, Gemini, Sarvam, Cartesia)}


def normalise(audio, fmt, dest):
    """Any input -> mono 44.1 kHz MP3 at -16 LUFS."""
    with tempfile.NamedTemporaryFile(suffix=".raw", delete=False) as f:
        f.write(audio)
        src = f.name
    inp = ["-f", "s16le", "-ar", "24000", "-ac", "1"] if fmt == "s16le" else []
    cmd = ["ffmpeg", "-y", "-loglevel", "error", *inp, "-i", src, "-af", "loudnorm=I=-16:TP=-1.5:LRA=11", "-ar", "44100", "-ac", "1",
           "-b:a", "96k", str(dest)]
    try:
        subprocess.run(cmd, check=True)
    finally:
        os.unlink(src)


def run(jobs, outdir, dry):
    outdir.mkdir(parents=True, exist_ok=True)
    manifest = []
    for vendor, voice, line, variant, text in jobs:
        clip = f"{vendor.name}_{voice}_{line['id']}{'_' + variant if variant else ''}.mp3".replace("/", "-")
        if (outdir / clip).exists():
            print("skip", clip)
            continue
        st, audio, fmt, timing, notes = (vendor.render(line, voice, text, tag=variant != "plain") if variant == "plain"
                                         else vendor.render(line, voice, text))
        entry = {"clip": clip, "vendor": vendor.name, "voice": voice, "line": line["id"], "lang": line["lang"], "mood": line["mood"],
                 "variant": variant or "", "text": text, "status": st, "notes": notes, **timing}
        if st == 200:
            normalise(audio, fmt, outdir / clip)
        elif not dry:
            entry["error"] = audio[:300].decode("utf-8", "replace")
            print(f"FAIL {clip}: {st} {entry['error'][:160]}", file=sys.stderr)
        print(f"{st} {clip} first byte {timing.get('first_byte_ms')} ms, total {timing.get('total_ms')} ms")
        manifest.append(entry)
    mf = outdir / "manifest.json"
    if mf.exists():                                                   # a re-run only adds the clips that were missing
        old = [m for m in json.loads(mf.read_text(encoding="utf-8")) if m["clip"] not in {e["clip"] for e in manifest}]
        manifest = old + manifest
    mf.write_text(json.dumps(manifest, ensure_ascii=False, indent=1), encoding="utf-8")
    ok = sum(1 for m in manifest if m["status"] == 200)
    print(f"{ok}/{len(manifest)} clips in {outdir}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("mode", choices=["voices", "audition", "bakeoff", "eleven-study"])
    ap.add_argument("--voices", default="", help="comma-separated ElevenLabs voice ids for eleven-study")
    ap.add_argument("--only", default="")
    ap.add_argument("--picks", help="JSON {vendor: voice_id} for bakeoff")
    ap.add_argument("--per-vendor", type=int, default=3)
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()
    names = [n for n in VENDORS if not a.only or n in a.only.split(",")]
    vendors = [VENDORS[n](a.dry_run) for n in names]
    by_id = {l["id"]: l for l in LINES["lines"]}

    if a.mode == "voices":
        allv = {v.name: v.voices() for v in vendors}
        OUT.mkdir(exist_ok=True)
        (OUT / "voices.json").write_text(json.dumps(allv, ensure_ascii=False, indent=1), encoding="utf-8")
        for n, vs in allv.items():
            print(n, len(vs), [x.get("name") for x in vs[:8]])
        return

    if a.mode == "audition":
        saved = json.loads((OUT / "voices.json").read_text()) if (OUT / "voices.json").exists() else {}
        jobs = []
        for v in vendors:
            cands = (saved.get(v.name) or v.voices())[: a.per_vendor]
            for c in cands:
                for lid in LINES["audition"]:
                    jobs.append((v, c["id"], by_id[lid], "", by_id[lid]["text"]))
        run(jobs, OUT / "audition", a.dry_run)
        return

    if a.mode == "eleven-study":
        ev = Eleven(a.dry_run)
        jobs = []
        for voice in a.voices.split(","):
            for line in LINES["lines"]:
                jobs.append((ev, voice, line, "", line["text"]))          # with the mood tag
                jobs.append((ev, voice, line, "plain", line["text"]))     # same text, no tag: does the tag change anything?
                if line["lang"] == "hi-en":
                    jobs.append((ev, voice, line, "latin", line["latin"]))  # Hinglish in Latin script, with the tag
        run(jobs, OUT / "study", a.dry_run)
        return

    picks = json.loads(Path(a.picks).read_text())
    jobs = []
    for v in vendors:
        voice = picks[v.name]
        for line in LINES["lines"]:
            jobs.append((v, voice, line, "", line["text"]))          # every voice reads the Devanagari copy for hi and hi-en
        if v.name == "eleven":                                        # script round: can Eleven read Hinglish in Latin script?
            for line in LINES["lines"]:
                if line["lang"] == "hi-en":
                    jobs.append((v, voice, line, "latin", line["latin"]))
    run(jobs, OUT / "bakeoff", a.dry_run)


if __name__ == "__main__":
    main()
