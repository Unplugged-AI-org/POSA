import copy
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

from device import digest, inspect_report, make_report
from run import SearchMemory, host_environment
from suite import freeze, load_manifest


HERE = Path(__file__).resolve().parent


class DeviceReportTest(unittest.TestCase):
    def setUp(self):
        self.work = tempfile.TemporaryDirectory()
        self.addCleanup(self.work.cleanup)
        self.base = Path(self.work.name)
        cards, questions, negatives = [self.base / name for name in ("c.json", "q.jsonl", "n.jsonl")]
        cards.write_text(json.dumps([{"id": "a", "title": "Trail map", "summary": "map", "body": "paper map"}]))
        questions.write_text(json.dumps({"id": "q1", "query": "map", "group": "topic", "accepted_card_ids": ["a"]}))
        negatives.write_text(json.dumps({"id": "n1", "query": "timetable", "group": "no_answer", "accepted_card_ids": []}))
        self.manifest = freeze(SimpleNamespace(name="device-test", version="1", output=self.base / "suite",
                                               corpus=cards, queries=questions, negatives=negatives))
        self.data = load_manifest(self.manifest)
        self.native = {"schema_version": 1, "dataset_edition": None, "suite": self.data.suite,
                       "inputs": self.data.hashes, "method": "test",
                       "settings": {"id": "test", "revision": "r1", "runtime": "unit test", "no_match_rule": "empty"},
                       "environment": {"platform": "test platform", "processor": "test cpu"},
                       "device_capture": {"device": "fixture", "kind": "emulator", "os": "test OS",
                                          "artifact": "test app", "artifact_sha256": "a" * 64,
                                          "source_revision": "test revision"},
                       "predictions": [{"id": "q1", "ranked_card_ids": ["a"], "native_search_ms": 4.0},
                                       {"id": "n1", "ranked_card_ids": [], "native_search_ms": 2.0}]}

    def cli(self, *args, check=True):
        return subprocess.run([sys.executable, "-B", str(HERE / "device.py"), *map(str, args)],
                              capture_output=True, text=True, check=check)

    def test_direct_run_packages_actual_measurements_and_preserves_inputs(self):
        output = self.base / "device.json"
        self.cli("run", "--device", "local unit test", "--suite", self.manifest, "--os", "outer OS",
                 "--conditions", "test process", "--output", output, "--", "--method", "keyword")
        record = json.loads(output.read_bytes())
        self.assertEqual(record["execution"], "local_python")
        self.assertEqual(record["device"]["kind"], "unknown")
        self.assertEqual(record["device"]["reported_os"], "outer OS")
        self.assertEqual(record["device"]["observed_platform"], record["run"]["environment"]["platform"])
        self.assertEqual([s["elapsed_ms"] for s in record["samples"][0]["samples"]],
                         [p["host_search_ms"] for p in record["run"]["predictions"]])
        self.assertEqual(record["summary"][0]["warm"]["count"], 1)
        self.assertEqual(record["summary"][0]["cold"]["count"], 0)
        self.cli("validate", output, "--suite", self.manifest)
        self.assertNotEqual(self.cli("validate", output, check=False).returncode, 0)
        self.assertNotEqual(self.cli("run", "--suite", self.manifest, "--device", "x", "--output", output,
                                    check=False).returncode, 0)
        original = json.loads(output.read_bytes())
        self.assertEqual(original, record)
        original["summary"][0]["warm"]["count"] += 1
        output.write_text(json.dumps(original))
        self.assertNotEqual(self.cli("validate", output, "--suite", self.manifest, check=False).returncode, 0)
        with self.assertRaises(ValueError):
            make_report(record["run"], self.data, "native_app", None)

    def test_native_timings_link_to_run_and_separate_ui_from_retrieval(self):
        rank_path, timing_path, dest = [self.base / f for f in ("r.json", "t.json", "d.json")]
        rank_path.write_text(json.dumps(self.native))
        timing = {"scope": "native_ui", "procedure": "Synthetic unit test observations.",
                  "run_sha256": self.cli("digest", rank_path).stdout.strip(),
                  "samples": [{"query_id": "q1", "phase": "cold", "elapsed_ms": 30},
                              {"query_id": "n1", "phase": "warm", "elapsed_ms": 5},
                              {"query_id": "n1", "phase": "warm", "elapsed_ms": 15}]}
        timing_path.write_text(json.dumps(timing))
        self.cli("report", "--run", rank_path, "--timings", timing_path, "--suite", self.manifest, "--output", dest)
        self.cli("validate", dest, "--suite", self.manifest)
        report = json.loads(dest.read_bytes())
        art, ui = report["summary"]
        self.assertEqual(art["scope"], "native_retrieval")
        self.assertEqual(ui["scope"], "native_ui")
        self.assertEqual(ui["warm"], {"count": 2, "p50_ms": 10, "p95_ms": 15})
        self.assertEqual(art["first_after_setup"]["count"], 1)
        self.assertEqual(report["scores"]["overall"]["top1_hits"], 1)
        for field, value in (("kind", "physical"), ("observed_platform", "other OS"), ("runtime", "invented")):
            changed = copy.deepcopy(report)
            changed["device"][field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                inspect_report(changed, self.data)
        for field, value in (("elapsed_ms", True), ("elapsed_ms", -1), ("elapsed_ms", float("inf")),
                             ("elapsed_ms", float("nan")), ("query_id", "not-in-suite"), ("phase", "unknown")):
            bad = copy.deepcopy(timing)
            bad["samples"][0][field] = value
            with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                make_report(self.native, self.data, "native_app", None, bad)
        for field, value in (("run_sha256", "0" * 64), ("scope", "python_retrieval")):
            with self.subTest(field=field), self.assertRaises(ValueError):
                make_report(self.native, self.data, "native_app", None, dict(timing, **{field: value}))

    def test_native_unmeasured_and_incomplete_cases(self):
        run = copy.deepcopy(self.native)
        del run["predictions"][0]["native_search_ms"]
        with self.assertRaises(ValueError):
            make_report(run, self.data, "native_app", None)
        del run["predictions"][1]["native_search_ms"]
        report = make_report(run, self.data, "native_app", None)
        self.assertEqual(report["summary"], [])
        self.assertEqual(report["run_sha256"], digest(run))
        self.assertNotIn("measurements", run)
        missing = dict(run, predictions=run["predictions"][:-1])
        with self.assertRaisesRegex(ValueError, "incomplete"):
            make_report(missing, self.data, "native_app", None)

    def test_restricted_proc_does_not_block_a_device_run(self):
        with patch("run.platform.system", return_value="Linux"), patch("pathlib.Path.open", side_effect=PermissionError):
            self.assertTrue(host_environment()["processor"])
        unavailable = SimpleNamespace(Error=RuntimeError, Process=Mock(side_effect=PermissionError))
        with patch.dict(sys.modules, psutil=unavailable), SearchMemory() as memory:
            self.assertIsNone(memory.peak)


if __name__ == "__main__":
    unittest.main()
