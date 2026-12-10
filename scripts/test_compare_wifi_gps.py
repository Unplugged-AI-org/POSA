from contextlib import redirect_stdout
from datetime import datetime
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from compare_wifi_gps import classify_trial, main, provider_events, summary


class GpsTimingTest(unittest.TestCase):
    def test_only_owned_events_in_tap_window_across_new_year(self):
        # The Google fused service can attribute GPS work to POSA via WorkSource.
        history = """
12-31 23:59:59.500: gps provider +registration 1610515/ai.unplugged.posa.debug/2684FC3F -> Request
12-31 23:59:59.501: gps provider +registration 1610187/com.google.android.gms[fused_location_provider]/3FB043FF -> Request WorkSource{1610515/ai.unplugged.posa.debug}
01-01 00:00:00.210: gps provider delivered location[1] to 10515/ai.unplugged.posa.debug/AA29F281
01-01 00:00:00.215: gps provider delivered location[0] to 1610515/ai.unplugged.posa.debug/2684FC3F
01-01 00:00:00.220: gps provider delivered location[1] to 1610515/ai.unplugged.posa.debug/2684FC3F
01-01 00:00:00.223: gps provider -registration 1610515/ai.unplugged.posa.debug/2684FC3F
01-01 00:00:01.200: gps provider +registration 1610515/ai.unplugged.posa.debug/6695C4C2
"""
        events = provider_events(history, datetime(2026, 12, 31, 23, 59, 59), uid=1610515, observation_s=2)
        self.assertEqual([(e["event"], e["s"]) for e in events],
                         [("register", 0.5), ("fix", 1.22), ("unregister", 1.223)])

    def test_ambiguous_fix_and_overlapping_requests_are_unverified(self):
        gps = [{"s": 0.1, "provider": "gps", "event": "register"},
               {"s": 40.0, "provider": "gps", "event": "fix"},
               {"s": 40.1, "provider": "gps", "event": "unregister"}]
        after = {"uptime_s": 1042, "last_fix_age_s": {"gps": 2}, "ttff_count": 5}
        result = classify_trial(gps, "live", after, 4, 1000)
        self.assertEqual(result["outcome"], "gps_fix")
        self.assertEqual(result["gps_request_to_delivery_s"], 39.9)
        tied = [*gps[:2], {"s": 40.0, "provider": "fused", "event": "fix"}, gps[2]]
        overlap = [gps[0], *gps]
        for events in [tied, overlap]:
            with self.subTest(events=events):
                self.assertEqual(classify_trial(events, "live", after, 4, 1000)["outcome"], "unverified")
        for age in [-1, 43, None]:
            with self.subTest(age=age):
                after["last_fix_age_s"]["gps"] = age
                self.assertEqual(classify_trial(gps, "live", after, 4, 1000)["outcome"], "unverified")

    def test_timeout_and_incomplete_capture_are_scored_separately(self):
        after = {"uptime_s": 200, "last_fix_age_s": {"gps": None}, "ttff_count": 4}
        start = {"s": 0.2, "provider": "gps", "event": "register"}
        end = {"s": 90.1, "provider": "gps", "event": "unregister"}
        timeout = classify_trial([start, end], "no_fix", after, 4, 100)
        early = classify_trial([start, {**end, "s": 20}], "no_fix", after, 4, 100)
        self.assertEqual(timeout["outcome"], "timeout")
        self.assertEqual(early["outcome"], "unverified")
        result = summary([
            {"wifi_enabled": True, "outcome": "gps_fix", "tap_to_delivery_s": 30.2,
             "gps_request_to_delivery_s": 30},
            {"wifi_enabled": True, **timeout},
            {"wifi_enabled": True, **early},
        ])["wifi_on_disconnected"]
        self.assertEqual(result["mean_tap_to_delivery_success_only_s"], 30.2)
        self.assertEqual(result["mean_wait_capped_at_90_s"], 60)
        self.assertEqual(result["invalid_or_interrupted"], 1)

    def test_interrupted_run_restores_radio_and_preserves_neighboring_file(self):
        with TemporaryDirectory() as folder, patch("compare_wifi_gps.Phone") as phone_class:
            output = Path(folder) / "session.json"
            neighboring_file = output.with_suffix(".json.tmp")
            neighboring_file.write_text("existing file")
            phone = phone_class.return_value
            phone.shell.side_effect = [
                "Pixel 7", "", "16",
                "versionName=0.1.0-preview.8.1-debug\nversionCode=15\n"
                "  User 16:\n    android.permission.ACCESS_FINE_LOCATION: granted=true",
                "package:ai.unplugged.posa.debug.test uid:1610516\npackage:ai.unplugged.posa.debug uid:1610515",
                "package:/data/app/base.apk", "a" * 64 + "  /data/app/base.apk", "true", "1", "test-build",
            ]
            phone.wifi.return_value = {"enabled": False, "scan_always_setting": "1"}
            with patch("sys.argv", ["runner", "--serial", "test", "--output", str(output)]), \
                    patch("compare_wifi_gps.run_trial", side_effect=RuntimeError("Wi-Fi associated")) as run_trial, \
                    redirect_stdout(io.StringIO()), self.assertRaisesRegex(RuntimeError, "Wi-Fi associated"):
                main()
            phone.shell.assert_any_call("pm", "list", "packages", "-U", "--user", "16", "ai.unplugged.posa.debug")
            phone.switch.assert_called_once_with(False)
            session = json.loads(output.read_text())
            self.assertEqual((session["android_user"], session["package_uid"]), (16, 1610515))
            run_trial.assert_called_once_with(phone, "16", 1610515, session["trials"][0], "1")
            self.assertEqual(session["interrupted"], "Wi-Fi associated")
            self.assertEqual(session["restored_wifi"], session["original_wifi"])
            self.assertEqual(session["summary"]["wifi_on_disconnected"]["invalid_or_interrupted"], 1)
            self.assertEqual(neighboring_file.read_text(), "existing file")
