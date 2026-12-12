"""Check the installed offline Ask screen against the selected frozen host reference."""

import argparse
import hashlib
import json
import math
import os
import re
import statistics
import subprocess
import tempfile
from pathlib import Path

from run import BENCH, HERE, android_tools, stdout
from score import load_run, score_run
from suite import OFFICIAL_MANIFEST, load_manifest

APP = "ai.unplugged.posa.debug"


def sha256(path):
    with path.open("rb") as source:
        digest = hashlib.sha256()
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
        return digest.hexdigest()


def collect(apk, serial, user, data, work):
    javac, android, d8, adb = android_tools()
    connection = [adb, "-s", serial] if serial else [adb, "-d"]

    def shell(*args):
        return stdout([*connection, "shell", *args])

    def offline():
        airplane = shell("settings", "get", "global", "airplane_mode_on") == "1"
        wifi_off = shell("cmd", "wifi", "status").splitlines()[0] == "Wifi is disabled"
        no_network = "Active default network: none" in shell("dumpsys", "connectivity")
        if not (airplane and wifi_off and no_network):
            raise ValueError("Turn on airplane mode and turn off Wi-Fi and any active network before testing.")

    def conditions():
        battery = shell("dumpsys", "battery")
        thermal = re.search(r"^Thermal Status: (\d+)$", shell("dumpsys", "thermalservice"), re.MULTILINE)
        return {"usb_powered": "USB powered: true" in battery, "ac_powered": "AC powered: true" in battery,
                "thermal_status": int(thermal[1]) if thermal else None}

    offline()
    installed = shell("pm", "path", "--user", user, APP).splitlines()
    if len(installed) != 1 or not re.fullmatch(r"package:/[\w./~+=-]+/base\.apk", installed[0]):
        raise ValueError("Install the standalone POSA debug APK in the current user profile.")
    identity = sha256(apk)
    if shell("sha256sum", installed[0].removeprefix("package:")).split()[0] != identity:
        raise ValueError("Installed APK does not match --apk.")
    libraries = [android, android.parent / "uiautomator.jar", android.parent / "optional/android.test.base.jar"]
    subprocess.run([javac, "--release", "11", "-cp", os.pathsep.join(map(str, libraries)), "-d", work,
                    HERE / "SemanticUiProbe.java"], check=True)
    probe = work / "probe.jar"
    subprocess.run([d8, *(arg for jar in libraries for arg in ("--lib", jar)), "--min-api", "31",
                    "--output", probe, *sorted(work.rglob("*.class"))], check=True)
    queries = work / "queries.json"
    queries.write_text(json.dumps([{"id": case["id"], "query": case["query"]} for case in data.cases.values()]))
    remote = shell("mktemp", "-d", "/data/local/tmp/posa-semantic-XXXXXXXX")
    if not re.fullmatch(r"/data/local/tmp/posa-semantic-[a-zA-Z0-9]{8}", remote):
        raise ValueError("Unexpected Android temp directory.")
    try:
        for file in (queries, probe):
            stdout([*connection, "push", file, remote + "/" + file.name])
        shell("chmod", "0444", remote + "/probe.jar")
        before = conditions()
        shell("am", "force-stop", "--user", user, APP)
        shell("am", "start", "-W", "--user", user, "-n", APP + "/ai.unplugged.posa.MainActivity")
        test = stdout([*connection, "shell", "uiautomator", "runtest", remote + "/probe.jar", "-s",
                       "-c", "posa.benchmark.SemanticUiProbe", "-e", "input", remote + "/queries.json",
                       "-e", "evidence", remote + "/ui.json"], timeout=1200)
        if "OK (1 test)" not in test:
            failure = next((line for line in test.splitlines() if "Error:" in line or "Exception:" in line), None)
            raise ValueError(failure or test[-2200:])
        raw = json.loads(shell("cat", remote + "/ui.json"))
        offline()
        after = conditions()
    finally:
        shell("rm", "-rf", remote)
    return {
        "device": shell("getprop", "ro.product.model"),
        "kind": "emulator" if shell("getprop", "ro.kernel.qemu") == "1" else "physical",
        "android_api": int(shell("getprop", "ro.build.version.sdk")),
        "android_release": shell("getprop", "ro.build.version.release"),
        "android_build": shell("getprop", "ro.build.id"),
        "conditions_before": before, "conditions_after": after,
        "apk_sha256": identity,
        "airplane_mode_wifi_off_no_default_network": True,
        **raw,
    }


def verify(report, data, reference=BENCH / "retrieval/results/snowflake.json"):
    _, expected = load_run(reference, data)
    titles = {card["title"]: card["id"] for card in data.cards}
    if len(titles) != len(data.cards):
        raise ValueError("This walkthrough needs a unique visible title for every catalog card.")
    walkthrough = report["walkthrough"]
    walkthrough["ranked_card_ids"] = [titles[t] for t in walkthrough.pop("titles")]
    walkthrough["opened_card_id"] = titles[walkthrough.pop("opened_title")]
    published = json.loads(reference.read_bytes())
    example = next(item for item in published["examples"] if item["query"] == walkthrough["query"])
    if (walkthrough["ranked_card_ids"] != example["ranked_card_ids"]
            or walkthrough["opened_card_id"] != example["ranked_card_ids"][0]):
        raise ValueError("Campsite walkthrough disagrees with the published Snowflake example.")
    samples = report["samples"]
    if [sample["id"] for sample in samples] != list(data.cases):
        raise ValueError("UI samples do not match the full ordered query suite.")
    for sample in samples:
        sample["ranked_card_ids"] = [titles[title] for title in sample.pop("titles")]
    mismatches = [s["id"] for s in samples if s["ranked_card_ids"] != expected[s["id"]]]
    notices = {p["id"]: p["show_evidence_notice"] for p in published["predictions"] if "show_evidence_notice" in p}
    notice_mismatches = [s["id"] for s in samples if s["id"] in notices
                         and (s["evidence_notice"] is not None) != notices[s["id"]]]
    warm = [s["tap_to_first_visible_title_ms"] for s in samples[1:]]
    report.update(
        inputs=data.hashes, reference_sha256=sha256(reference),
        scores=score_run({**published, "predictions": samples},
                         data.cards, data.cases, data.hashes),
        opened_card_id=titles[report.pop("opened_card")],
        scope="Search touch down/up through first accessibility-visible result title. First query includes model setup.",
        first_tap_ms=samples[0]["tap_to_first_visible_title_ms"],
        warm_sample_count=len(warm), warm_median_ms=statistics.median(warm),
        warm_p95_ms=sorted(warm)[math.ceil(0.95 * len(warm)) - 1],
        matched_rankings=len(samples) - len(mismatches), mismatches=mismatches,
        evidence_notices_checked=len(notices), evidence_notice_mismatches=notice_mismatches,
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True, help="the standalone debug APK installed on the device")
    parser.add_argument("--serial", help="ADB device serial (defaults to the connected USB device)")
    parser.add_argument("--user", type=int, help="Android user or visible profile ID (defaults to the current user)")
    parser.add_argument("--output", type=Path, required=True, help="new JSON report path")
    parser.add_argument("--reference-run", type=Path, default=BENCH / "retrieval/results/snowflake.json",
                        help="host result for the installed build (default: original Snowflake benchmark)")
    args = parser.parse_args()
    if args.output.exists():
        parser.error("Choose a new output path.")
    try:
        data = load_manifest(OFFICIAL_MANIFEST)
        with tempfile.TemporaryDirectory() as tmp:
            user = "current" if args.user is None else str(args.user)
            report = collect(args.apk, args.serial, user, data, Path(tmp))
        verify(report, data, args.reference_run)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open("x") as output:
            output.write(json.dumps(report, indent=2, allow_nan=False) + "\n")
        print(f"{report['matched_rankings']}/{len(report['samples'])} rankings matched. "
              f"First search {report['first_tap_ms']:.1f} ms, warm median {report['warm_median_ms']:.1f} ms "
              f"and p95 {report['warm_p95_ms']:.1f} ms. Report: {args.output}")
        if report["mismatches"]:
            parser.exit(1, "Ranking mismatch: " + ", ".join(report["mismatches"]) + "\n")
        if report["evidence_notice_mismatches"]:
            parser.exit(1, "Evidence notice mismatch: " + ", ".join(report["evidence_notice_mismatches"]) + "\n")
    except (OSError, ValueError, KeyError, subprocess.SubprocessError) as exc:
        parser.exit(1, f"Ask UI verification failed: {exc}\n")


if __name__ == "__main__":
    main()
