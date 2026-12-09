#!/usr/bin/env python3
"""Replay the preview.8.1 one-tap GPS comparison with Wi-Fi disconnected versus disabled."""

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import re
import shlex
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


PACKAGE = "ai.unplugged.posa.debug"
FIX_WINDOW_S = 90


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


class Phone:
    def __init__(self, adb, serial):
        self.adb = [adb, "-s", serial]

    def shell(self, *args):
        return self.script(shlex.join(args))

    def script(self, command):
        process = subprocess.run(self.adb + ["shell", command], capture_output=True,
                                 text=True, errors="replace", timeout=25)
        require(process.returncode == 0, "Android command failed: " + command.split()[0])
        return process.stdout.strip()

    def wifi(self):
        status = self.shell("cmd", "wifi", "status")
        switch = re.search(r"(?m)^Wifi is (enabled|disabled)$", status)
        scan = re.search(r"(?m)^Wifi scanning is (always available|only available when wifi is enabled)$",
                         status)
        require(switch and scan, "Unknown Wi-Fi or background scan availability")
        enabled = switch[1] == "enabled"
        connected = bool(re.search(r"(?m)^Wifi is connected to ", status))
        if enabled and not connected:
            require("Wifi is not connected" in status, "Wi-Fi association state unknown")
        policy = self.shell("settings", "get", "global", "wifi_scan_always_enabled")
        require(policy in ("0", "1", "null"), "Unknown background Wi-Fi scan setting")
        return dict(enabled=enabled, connected=connected, scan_always_setting=policy,
                    scan_always_reported=scan[1] == "always available")

    def offline(self, enabled, scan_setting):
        radio = self.wifi()
        require(radio["enabled"] == enabled and not radio["connected"],
                "Trial radio setting changed or Wi-Fi associated")
        require(radio["scan_always_setting"] == scan_setting, "Background Wi-Fi scan policy changed")
        require(self.shell("settings", "get", "global", "airplane_mode_on") == "1",
                "Airplane mode must remain on")
        connectivity = self.shell("dumpsys", "connectivity")
        require(re.search(r"(?mi)^\s*Active default network:\s*none\s*$", connectivity),
                "Active default network present or unknown")
        return {**radio, "airplane_mode": True, "default_network": None}

    def switch(self, enabled):
        if self.wifi()["enabled"] != enabled:
            self.shell("svc", "wifi", "enable" if enabled else "disable")
        for _ in range(25):
            if self.wifi()["enabled"] == enabled:
                return
            time.sleep(0.4)
        raise RuntimeError("Wi-Fi switch did not reach the requested state")

    def map_screen(self):
        for _ in range(3):
            raw = self.script(
                'tmp=$(mktemp /data/local/tmp/posa-wifi-gps.XXXXXX) || exit 1; '
                'trap \'rm -f "$tmp"\' EXIT; '
                'uiautomator dump "$tmp" >/dev/null && cat "$tmp"'
            )
            start, end = raw.find("<?xml"), raw.find("</hierarchy>")
            if start >= 0 and end >= 0:
                nodes = ET.fromstring(raw[start:end + len("</hierarchy>")]).iter("node")
                fields = {n.get("resource-id"): n for n in nodes}
                button = fields.get(PACKAGE + ":id/my_location")
                require(button is not None, "Open POSA Map on the unlocked test phone")
                label = fields.get(PACKAGE + ":id/location_status")
                return button, label.get("text", "") if label is not None else ""
        raise RuntimeError("Could not read Android's UI hierarchy")

    def location(self, user):
        raw = self.shell("dumpsys", "location")
        uptime = float(self.shell("cat", "/proc/uptime").split()[0])
        return raw, receiver(raw, user, uptime)


def receiver(raw, user, uptime):
    started = re.search(r"\bmStarted=(true|false)\b", raw)
    ttff = re.search(r"Number of TTFF reports: (\d+)", raw)
    require(started and ttff, "Missing GNSS receiver state or hardware TTFF counters")
    ages = {}
    for name in ("gps", "fused", "network"):
        section = re.search(r"(?ms)^    " + name + r" provider( \[mock\])?:\s*\n(.*?)(?=^    \S[^\n]* provider(?: \[mock\])?:|^  [^ \n]|\Z)", raw)
        if name == "gps":
            require(section, "Missing GPS provider")
        if section is None:
            continue
        require(not section[1], "Mock location provider enabled")
        content = section[2]
        if re.search(r"(?m)^      user \d+:", content):
            match = re.search(r"(?ms)^      user " + re.escape(user)
                              + r":\s*\n(.*?)(?=^      [^ \n]|\Z)", content)
            require(match, "Cannot read provider for current Android user")
            content = match[1]
        last = re.search(r"(?m)^\s*last location=(.*)$", content)
        require(last, "Last-known location state unavailable")
        if last[1].strip() == "null":
            ages[name] = None
            continue
        stamp = re.search(r"\bet=\+((?:\d+(?:ms|[dhms]))+)", last[1])
        require(stamp and "mock" not in last[1].lower(), "Unverified or mock location timestamp")
        scales = {"d": 86400, "h": 3600, "m": 60, "s": 1, "ms": 0.001}
        elapsed = sum(int(v) * scales[u] for v, u in re.findall(r"(\d+)(ms|[dhms])", stamp[1]))
        ages[name] = round(uptime - elapsed, 3)
    return {"active": started[1] == "true", "ttff_count": int(ttff[1]), "last_fix_age_s": ages,
            "uptime_s": uptime}


def provider_events(dump, start):
    events = []
    for line in dump.splitlines():
        match = re.search(r"(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)\s*:\s*(gps|fused|network) provider (.*)", line)
        if not match:
            continue
        timestamp, provider, detail = match.groups()
        stamp = datetime.strptime(f"{start.year}-{timestamp}", "%Y-%m-%d %H:%M:%S.%f")
        offset = (stamp - start).total_seconds()
        # A fused-service registration can name POSA in its WorkSource.
        # Match the actual delivery recipient or registration owner.
        identity = detail.split(" -> ", 1)[0]
        if offset < 0 or not re.search(r"\b\d+/" + re.escape(PACKAGE) + r"(?:/|\[|\s|$)", identity):
            continue
        if detail.startswith("+registration"):
            event = "register"
        elif detail.startswith("-registration"):
            event = "unregister"
        elif re.match(r"delivered location\[[1-9]\d*\]", detail):
            event = "fix"
        else:
            continue
        events.append({"s": round(offset, 3), "provider": provider, "event": event})
    return sorted(events, key=lambda item: item["s"])


def map_result(label):
    if label.startswith("Location at "):
        return "live"
    if label.startswith(("Recent device fix", "Approximate location")):
        return "cached_or_approximate"
    if "get a location fix" in label:
        return "no_fix"
    if "Finding your location" in label or not label:
        return "pending"
    return "unexpected"


def run_trial(phone, user, trial, scan):
    enabled = trial["wifi_enabled"]
    phone.switch(enabled)
    # Use the same idle period for every trial, including the first.
    idle_since = time.monotonic()
    deadline = idle_since + 120
    while True:
        state = phone.offline(enabled, scan)
        _, before = phone.location(user)
        if before["active"]:
            idle_since = time.monotonic()
        if (time.monotonic() - idle_since >= 40 and not before["active"]
                and all(age is None or age > 35 for age in before["last_fix_age_s"].values())):
            break
        require(time.monotonic() < deadline, "Receiver would not settle with stale cached fixes")
        time.sleep(2)
    trial.update(before=before, radio_before=state)
    button, _ = phone.map_screen()
    require(button.get("enabled") == "true", "My location is unavailable")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.get("bounds", "")))
    reset_epoch = float(phone.shell("date", "+%s.%3N"))
    phone.shell("cmd", "location", "providers", "send-extra-command", "gps", "delete_aiding_data")
    time.sleep(1)
    logs = phone.shell("logcat", "-d", "-v", "epoch", "-t", "800", "-s", "GnssAidl:V", "*:S")
    trial["native_reset_logged"] = any(
        line.split() and re.fullmatch(r"\d{10}\.\d+", line.split()[0])
        and float(line.split()[0]) >= reset_epoch and "deleteAidingData" in line
        and not re.search("fail|error", line, re.I) for line in logs.splitlines())
    require(trial["native_reset_logged"], "Native GNSS aiding-data reset was not observed")
    _, at_reset = phone.location(user)
    require(not at_reset["active"] and at_reset["ttff_count"] == before["ttff_count"]
            and all(age is None or age > 35 for age in at_reset["last_fix_age_s"].values()),
            "GNSS became active or cache changed before tap")
    state = phone.offline(enabled, scan)
    # Record the device-local wall clock in the same shell that injects the tap.
    mark = phone.script(f"cat /proc/uptime && date '+%Y-%m-%d %H:%M:%S.%3N' && input tap {(x1+x2)//2} {(y1+y2)//2}")
    uptime_line, clock_line = mark.splitlines()
    tap_uptime = float(uptime_line.split()[0])
    start = datetime.strptime(clock_line, "%Y-%m-%d %H:%M:%S.%f")
    trial["tap_device_local"] = start.isoformat(timespec="milliseconds")
    polling = time.monotonic()
    polls = 0
    while True:
        state = phone.offline(enabled, scan)
        polls += 1
        _, label = phone.map_screen()
        result = map_result(label)
        if result != "pending" or time.monotonic() - polling >= FIX_WINDOW_S + 10:
            break
        time.sleep(0.5)
    dump, after = phone.location(user)
    events = provider_events(dump, start)
    accuracy = re.search(r"±\s*(\d+)\s*m", label)
    trial.update(radio_after=phone.offline(enabled, scan), radio_checks_from_reset=polls + 2,
                 map_result=result, accuracy_m=int(accuracy[1]) if accuracy else None,
                 after=after, provider_events=events)
    gps_start = next((e["s"] for e in events if e["provider"] == "gps" and e["event"] == "register"), None)
    gps_end = next((e["s"] for e in events if e["provider"] == "gps" and e["event"] == "unregister"), None)
    if gps_start is None or gps_end is None:
        trial.update(outcome="unverified", reason="Missing POSA GPS request lifecycle")
        return
    deliveries = [e for e in events if e["event"] == "fix"]
    if deliveries:
        first = deliveries[0]
        gps_age = after["last_fix_age_s"].get("gps")
        verified = (result == "live" and first["provider"] == "gps" and gps_age is not None
                    and gps_start <= first["s"] <= gps_end and first["s"] - gps_start <= FIX_WINDOW_S
                    and after["uptime_s"] - gps_age >= tap_uptime
                    and after["ttff_count"] > before["ttff_count"])
        if not verified:
            trial.update(outcome="unverified", reason="Result cannot be attributed to a fresh hardware GPS fix")
            return
        trial.update(outcome="gps_fix", tap_to_delivery_s=first["s"],
                     gps_request_to_delivery_s=round(first["s"] - gps_start, 3))
    else:
        if result == "no_fix" and gps_end - gps_start >= FIX_WINDOW_S - 1:
            trial.update(outcome="timeout", censor_s=FIX_WINDOW_S)
        else:
            trial.update(outcome="unverified", reason="No verified GPS fix or full-duration timeout")


def summary(trials):
    result = {}
    for enabled, key in [(True, "wifi_on_disconnected"), (False, "wifi_disabled")]:
        rows = [r for r in trials if r["wifi_enabled"] == enabled]
        fixes = [r["gps_request_to_delivery_s"] for r in rows if r.get("outcome") == "gps_fix"]
        timeouts = sum(r.get("outcome") == "timeout" for r in rows)
        observed = [min(s, FIX_WINDOW_S) for s in fixes] + [FIX_WINDOW_S] * timeouts
        result[key] = {"fixes": len(fixes), "timeouts": timeouts, "invalid_or_interrupted": len(rows) - len(observed),
                       "median_success_only_s": statistics.median(fixes) if fixes else None,
                       "mean_wait_capped_at_90_s": round(statistics.mean(observed), 3) if observed else None}
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="USB-connected, unlocked physical Pixel 7")
    parser.add_argument("--output", required=True, type=Path, help="New JSON file for the run")
    parser.add_argument("--adb", default="adb", help="Path to Android Platform Tools adb")
    parser.add_argument("--blocks", default=1, type=int, help="Four trials per block; adjacent blocks reverse order")
    parser.add_argument("--first", choices=("on", "off"), default="on")
    args = parser.parse_args()
    require(args.blocks > 0, "At least one four-trial block is required")
    phone = Phone(args.adb, args.serial)
    require(phone.shell("getprop", "ro.product.model") == "Pixel 7"
            and phone.shell("getprop", "ro.kernel.qemu") != "1", "Physical Pixel 7 required")
    user = phone.shell("am", "get-current-user")
    package = phone.shell("dumpsys", "package", PACKAGE)
    version = re.search(r"versionName=(\S+)", package)
    code = re.search(r"versionCode=(\d+)", package)
    require(version and code, "POSA preview package missing")
    require(version[1] == "0.1.0-preview.8.1-debug" and code[1] == "15",
            f"Installed POSA is {version[1]} (code {code[1]}). The one-tap timing benchmark "
            "requires 0.1.0-preview.8.1-debug (code 15). Day 9 starts tracking when Map opens.")
    paths = phone.shell("pm", "path", "--user", user, PACKAGE).splitlines()
    require(len(paths) == 1 and paths[0].startswith("package:"), "Single public preview APK required")
    apk_hash = phone.shell("sha256sum", paths[0].split(":", 1)[1]).split()[0]
    require(re.fullmatch(r"[0-9a-f]{64}", apk_hash), "Installed APK checksum unavailable")
    profile = re.search(r"(?ms)^\s+User " + re.escape(user) + r":.*?(?=^\s+User \d+:|^\S|\Z)", package)
    require(profile and "android.permission.ACCESS_FINE_LOCATION: granted=true" in profile[0],
            "Precise location permission is required for the test profile")
    require(phone.shell("cmd", "location", "is-location-enabled", "--user", user) == "true",
            "Device location must be on")
    phone.map_screen()
    original = phone.wifi()
    require(phone.shell("settings", "get", "global", "airplane_mode_on") == "1",
            "Put the test phone in airplane mode before running")
    first = args.first == "on"
    order = []
    for block in range(args.blocks):
        a = first if block % 2 == 0 else not first
        order.extend([a, not a, not a, a])
    session = {"started_utc": datetime.now(timezone.utc).isoformat(), "device": "Pixel 7",
               "android_build": phone.shell("getprop", "ro.build.id"), "version_name": version[1],
               "version_code": int(code[1]), "apk_sha256": apk_hash, "original_wifi": original,
               "order_wifi_enabled": order,
               "trials": []}
    with args.output.open("x") as out:
        json.dump(session, out, indent=2)

    def save():
        temp = args.output.with_suffix(args.output.suffix + ".tmp")
        temp.write_text(json.dumps(session, indent=2) + "\n")
        temp.replace(args.output)

    try:
        for index, enabled in enumerate(order, 1):
            print(f"Trial {index}/{len(order)}: Wi-Fi {'on, disconnected' if enabled else 'off'}", flush=True)
            trial = {"n": index, "wifi_enabled": enabled}
            session["trials"].append(trial)
            save()
            run_trial(phone, user, trial, original["scan_always_setting"])
            print(trial["outcome"], trial.get("tap_to_delivery_s", ""), flush=True)
            save()
    except (RuntimeError, KeyboardInterrupt, subprocess.TimeoutExpired) as exc:
        session["interrupted"] = str(exc) or type(exc).__name__
        raise
    finally:
        try:
            phone.switch(original["enabled"])
            session["restored_wifi"] = phone.wifi()
        finally:
            session["summary"] = summary(session["trials"])
            save()


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, FileExistsError, KeyboardInterrupt, subprocess.TimeoutExpired) as exc:
        sys.exit(str(exc) or type(exc).__name__)
