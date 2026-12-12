#!/usr/bin/env python3
"""
NASH FLAG CI & Profile Validator
Validates bundled Vivo Y17s / Vivo Y36 hardware profiles and Free Fire targets
before GitHub Actions builds the APK.
"""
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PROFILES_PATH = ROOT / "app" / "src" / "main" / "assets" / "device_profiles.json"
MANIFEST_PATH = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"

REQUIRED_PROFILES = {"vivo_y17s", "vivo_y36_4g", "vivo_y36_5g"}
REQUIRED_FF_PACKAGES = [
    "com.dts.freefireth",
    "com.dts.freefiremax",
    "com.garena.ffvn",
]


def main() -> int:
    if not PROFILES_PATH.exists():
        print(f"ERROR: Missing profiles file at {PROFILES_PATH}", file=sys.stderr)
        return 1

    profiles = json.loads(PROFILES_PATH.read_text(encoding="utf-8"))
    ids = {p["id"] for p in profiles}
    missing = REQUIRED_PROFILES - ids
    if missing:
        print(f"ERROR: Missing device profiles: {sorted(missing)}", file=sys.stderr)
        return 1

    for p in profiles:
        ds = float(p["recommendedDownscale"])
        mb = float(p["minecraftBlurDownscale"])
        tg = float(p["thermalGuardCelsius"])
        assert 0.4 <= ds <= 0.9, f"Invalid downscale for {p['id']}: {ds}"
        assert 0.3 <= mb <= 0.6, f"Invalid blur downscale for {p['id']}: {mb}"
        assert 39.0 <= tg <= 45.0, f"Unsafe thermal guard for {p['id']}: {tg}"

    if MANIFEST_PATH.exists():
        manifest_text = MANIFEST_PATH.read_text(encoding="utf-8")
        for pkg in REQUIRED_FF_PACKAGES:
            if pkg not in manifest_text:
                print(f"ERROR: Missing <queries> package {pkg} in AndroidManifest.xml", file=sys.stderr)
                return 1

    print(f"OK: Validated {len(profiles)} Vivo hardware profiles and {len(REQUIRED_FF_PACKAGES)} Free Fire targets.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
