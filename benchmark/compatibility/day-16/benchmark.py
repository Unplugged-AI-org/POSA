"""Run the Day 16 offline checks on an unopened, sideloaded debug build."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
import xml.etree.ElementTree as ET
from datetime import datetime, timezone

from emulator_ui import APP, UI, require
import fieldkit
import mapcheck

ROOT = Path(__file__).resolve().parents[3]
CASE = ROOT / "benchmark/offline-source.json"
ASSETS = ROOT / "app/src/main/assets"
VERSIONS = {25: "0.1.0-preview.15-debug", 26: "0.1.0-preview.17-debug", 28: "0.1.0-preview.20-debug"}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def location_check(ui):
    package = ui.shell("dumpsys package " + APP)
    for mode in ("FINE", "COARSE"):
        require(f"ACCESS_{mode}_LOCATION: granted=false" in package, "Unexpected location access")
    return "fine and coarse denied"


def verify_apk(ui, package, apk):
    path = ui.shell("pm path " + package)
    require(path.startswith("package:") and "\n" not in path, f"Expected one APK for {package}")
    installed = ui.shell("sha256sum " + shlex.quote(path.removeprefix("package:"))).split()[0]
    digest = hashlib.sha256()
    with apk.open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(block)
    require(installed == digest.hexdigest(), f"{package} differs from {apk}")
    return installed


def profile(ui, build_root, build):
    package = ui.shell("dumpsys package " + APP)
    require("notLaunched=true" in package, "Use an unopened app on a fresh emulator")
    version = VERSIONS[build]
    require(f"versionCode={build} " in package and f"versionName={version}" in package.split(),
            f"Expected build {build} debug")
    config = ui.shell("dumpsys activity | grep mGlobalConfiguration | head -1")
    apks = build_root / "app/build/outputs/apk"
    return {
        "date_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "kind": "emulator", "profile": ui.avd,
        "model": ui.shell("getprop ro.product.model"),
        "android": ui.shell("getprop ro.build.version.release"),
        "api": int(ui.shell("getprop ro.build.version.sdk")),
        "abi": ui.shell("getprop ro.product.cpu.abi"),
        "fingerprint": ui.shell("getprop ro.build.fingerprint"),
        "display_px": [ui.width, ui.height], "dpi": ui.dpi,
        "font_scale": float(re.search(r"\{([0-9.]+) ", config)[1]),
        "available_kib_before_first_launch": int(ui.shell("df -k /data | tail -1").split()[3]),
        "location": location_check(ui), "offline": ui.offline(),
        "build": f"{version} ({build})", "channel": "sideloaded debug APK",
        "installed_apk_sha256": verify_apk(ui, APP, apks / "debug/app-debug.apk"),
        "test_apk_sha256": verify_apk(ui, APP + ".test", apks / "androidTest/debug/app-debug-androidTest.apk"),
        "case_sha256": sha(CASE.read_bytes()),
        "expected_map_sha256": (ASSETS / "maps/pennsylvania.sha256").read_text().strip(),
    }


def ask(ui, label):
    case = json.loads(CASE.read_text())
    expected = case["expected"]
    excerpt = ET.parse(ASSETS / "cards/basic-supplies.xml").findtext("source/excerpt")
    ui.offline()
    ui.tap("example")
    require(ui.find("question")["text"] == case["question"], "Wrong example")
    require(ui.find("answer")["text"] == "Answer", "Example not recognized")
    ui.capture(label + "-example")
    ui.tap("answer")
    require(ui.find("status")["text"] == expected["answer_label"], "Not reviewed")
    require(ui.find("toggle_sources")["text"] == expected["source_button"], "Missing source")
    ui.tap("toggle_sources")
    title = ui.find("source_title")["text"]
    require(title == expected["source_title"], f"Unexpected source: {title}")
    text = ui.find("source_excerpt")["text"]
    require(text == excerpt, "Source mismatch")
    ui.capture(label + "-source")
    credit = ui.find("source_attribution")["text"]
    require("Ready.gov" in credit, f"Unexpected attribution: {credit}")
    ui.capture(label + "-end")
    ui.offline()
    return {"title": title, "matched_characters": len(text), "excerpt_sha256": sha(text.encode())}


def run(ui, results, build_root, build):
    results.update(profile(ui, build_root, build))
    results["fresh_launch_ms"] = ui.launch()
    ui.capture("welcome")
    ui.tap("open_ask")
    results["first"] = ask(ui, "first")
    results["cold_ask_launch_ms"] = [ui.restart()]
    results["repeat"] = ask(ui, "repeat")
    results["cold_ask_launch_ms"].append(ui.restart())
    results["map"] = mapcheck.run(ui)
    results["field_kit"] = fieldkit.run(ui)
    results["final_location"] = location_check(ui)
    results["final_offline"] = ui.offline()
    test = ui.shell(f"am instrument -w -e class ai.unplugged.posa.FirstUseTest "
                    f"{APP}.test/androidx.test.runner.AndroidJUnitRunner")
    require("OK (1 test)" in test, test)
    results["first_use_layout_test"] = "pass"
    results["automation"] = "pass"
    print("Automated checks passed. Inspect both map captures and visible controls.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial")
    parser.add_argument("output", type=Path)
    parser.add_argument("--build-root", type=Path, default=ROOT)
    parser.add_argument("--build", type=int, choices=VERSIONS, default=25,
                        help="Expected installed debug build (default: 25)")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    device = UI(args.serial, args.output)
    result = {"automation": "incomplete"}
    try:
        run(device, result, args.build_root, args.build)
    finally:
        result["taps"] = device.taps
        (args.output / "run.json").write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n")
