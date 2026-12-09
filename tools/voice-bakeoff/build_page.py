#!/usr/bin/env python3
"""Gather rendered clips into the listening page's site folder: site/clips/*.mp3 and the CLIPS JSON block in site/index.html.

    python3 tools/voice-bakeoff/build_page.py <site_dir>

Reads out/study/manifest.json (ElevenLabs) and out/deepgram/manifest.json if present. Voice names come from VOICE_NAMES; the
page shows them only in the results view, so the rounds stay blind.
"""
import json, shutil, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
VOICE_NAMES = {
    "sce9BB0TUnx4m2i24Ehr": "Rida M (Eleven, Hindi)", "h3az2R0fiWsvbIHS48c3": "Sakshi (Eleven, Hindi)",
    "vP4YcPOd8aNphx4gydLK": "Srishti J (Eleven, Hindi)", "cAH4YVTUer5jdQZqS1Pr": "Priya (Eleven, Indian English)",
    "j82rLDtCRC2ARXPn5CQB": "Shivani (Eleven, Indian English)", "pNXD1vufc2in9rfxSqyG": "Roopa (Eleven, Indian English)",
}


def main(site):
    site = Path(site)
    (site / "clips").mkdir(parents=True, exist_ok=True)
    voices = {}
    for sub in ("study", "deepgram"):
        mf = HERE / "out" / sub / "manifest.json"
        if mf.exists():
            entries = json.loads(mf.read_text(encoding="utf-8"))
        else:                                                 # a run still in progress: rebuild entries from the file names
            entries = []
            for f in sorted((HERE / "out" / sub).glob("*.mp3")):
                vendor, voice, line, *variant = f.stem.split("_")
                entries.append({"status": 200, "vendor": vendor, "voice": voice, "line": line, "variant": variant[0] if variant else "", "clip": f.name})
        for m in entries:
            if m["status"] != 200:
                continue
            key = m["vendor"] + ":" + m["voice"]
            v = voices.setdefault(key, {"key": key, "vendor": m["vendor"], "name": VOICE_NAMES.get(m["voice"], m["voice"]), "clips": {}})
            v["clips"].setdefault(m["line"], {})[m["variant"] or "tag"] = "clips/" + m["clip"]
            shutil.copy2(HERE / "out" / sub / m["clip"], site / "clips" / m["clip"])
    lines = json.loads((HERE / "lines.json").read_text(encoding="utf-8"))["lines"]
    data = {"voices": list(voices.values()), "lines": lines}
    blob = json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")
    page = (site / "index.html").read_text(encoding="utf-8")
    start, end = page.index('<script id="clips" type="application/json">'), page.index("</script>", page.index('<script id="clips"'))
    page = page[:start] + '<script id="clips" type="application/json">' + blob + page[end:]
    (site / "index.html").write_text(page, encoding="utf-8")
    print(len(voices), "voices,", sum(len(c) for v in voices.values() for c in v["clips"].values()), "clips")


if __name__ == "__main__":
    main(sys.argv[1])
