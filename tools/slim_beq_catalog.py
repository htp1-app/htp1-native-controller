#!/usr/bin/env python3
"""Slim the upstream BEQ catalogue into the app's bundled snapshot.

Usage:
    python tools/slim_beq_catalog.py [input.json] [output.json]

Input defaults to downloading https://beqcatalogue.readthedocs.io/en/latest/database.json;
output defaults to androidApp/src/main/assets/beq-catalog.json (the iOS app bundles the
same file).

Keeps exactly the fields the app renders and applies. Entries containing any
filter type the HTP-1 can't represent are dropped WHOLE — never ship a
partially understood curve. The `count` field on filters is preserved and
expanded at parse time on-device.
"""

import json
import sys
import urllib.request
from pathlib import Path

UPSTREAM = "https://beqcatalogue.readthedocs.io/en/latest/database.json"
KNOWN_FILTER_TYPES = {"PeakingEQ", "LowShelf", "HighShelf"}

KEEP = [
    "digest", "title", "sortTitle", "year", "content_type", "season", "episode",
    "edition", "author", "audioTypes", "language", "source", "mv", "warning",
    "images", "overview", "rating", "genres", "runtime", "catalogue_url",
]


def slim_entry(e: dict) -> dict | None:
    filters = e.get("filters") or []
    if not filters:
        return None
    slim_filters = []
    for f in filters:
        if f.get("type") not in KNOWN_FILTER_TYPES:
            return None  # drop the whole entry
        sf = {"type": f["type"], "freq": f["freq"], "gain": f["gain"], "q": f["q"]}
        if f.get("count", 1) not in (None, 1):
            sf["count"] = f["count"]
        slim_filters.append(sf)
    out = {k: e[k] for k in KEEP if e.get(k) not in (None, "", [])}
    out["filters"] = slim_filters
    return out


def main() -> None:
    src = sys.argv[1] if len(sys.argv) > 1 else None
    dst = Path(sys.argv[2] if len(sys.argv) > 2 else "androidApp/src/main/assets/beq-catalog.json")

    if src:
        raw = json.loads(Path(src).read_text(encoding="utf-8"))
    else:
        print(f"downloading {UPSTREAM} ...")
        with urllib.request.urlopen(UPSTREAM, timeout=120) as r:
            raw = json.load(r)

    slimmed = [s for e in raw if (s := slim_entry(e)) is not None]
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(json.dumps(slimmed, separators=(",", ":"), ensure_ascii=False), encoding="utf-8")
    print(f"{len(raw)} entries in, {len(slimmed)} kept -> {dst} ({dst.stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
