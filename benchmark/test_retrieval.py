import copy
import hashlib
import importlib.util
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

from embeddings import EmbeddingSearch, card_passages
from keyword_search import KeywordSearch
from score import read_inputs, score_run
from run import configure_model
from suite import freeze, load_manifest


HERE = Path(__file__).resolve().parent


class RetrievalTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.dir = Path(self.tmp.name)
        self.cards = [
            {"id": "0001", "title": "Shelter", "summary": "Camp shelter", "body": "Check tent seams."},
            {"id": "0002", "title": "Tents", "summary": "Shelter", "body": "Choose a dry camp."},
            {"id": "0003", "title": "Maps", "summary": "", "body": "Mark a shelter."},
        ]
        self.topic = {"id": "t", "group": "topic", "query": "shelter", "accepted_card_ids": ["0001", "0002"]}
        self.detail = {"id": "d", "group": "detail", "query": "mark", "accepted_card_ids": ["0003"]}
        self.neg = {"id": "n", "group": "no_answer", "query": "timetable", "accepted_card_ids": []}
        self.corpus, self.queries, self.negatives = [self.dir / f for f in ("cards.json", "q.jsonl", "n.jsonl")]
        self.corpus.write_text(json.dumps(self.cards))
        self.queries.write_text(json.dumps(self.topic) + "\n" + json.dumps(self.detail))
        self.negatives.write_text(json.dumps(self.neg))
        self.inputs = read_inputs(self.corpus, self.queries, self.negatives)
        self.run = {"schema_version": 1, "method": "example", "inputs": self.inputs[2],
                    "settings": {"id": "fixture", "revision": "1", "runtime": "test", "no_match_rule": "empty"},
                    "environment": {"platform": "fixture", "processor": "cpu"},
                    "predictions": [{"id": "t", "ranked_card_ids": ["0002", "0001"]},
                                    {"id": "d", "ranked_card_ids": ["0001", "0002", "0003"]},
                                    {"id": "n", "ranked_card_ids": []}]}

    def test_multi_label_hits_once_and_negatives_separate(self):
        scores = score_run(self.run, *self.inputs)
        self.assertEqual(scores["overall"], {"total": 2, "top1_hits": 1, "top3_hits": 2})
        self.assertEqual(scores["no_answer"]["correct_empty"], 1)
        self.run["predictions"][-1]["ranked_card_ids"] = ["0002"]
        self.assertEqual(score_run(self.run, *self.inputs)["no_answer"]["false_returns"], 1)

    def test_rejects_partial_duplicate_unknown_and_malformed_runs(self):
        rows = self.run["predictions"]
        for wrong in (rows[:-1], rows + rows[:1], rows + [{"id": "other", "ranked_card_ids": []}],
                      rows[:-1] + [{"id": "n"}], rows[:-1] + [{"id": "n", "ranked_card_ids": [1]}],
                      rows[:-1] + [{"id": "n", "ranked_card_ids": ["9999"]}],
                      rows[:-1] + [{"id": "n", "ranked_card_ids": ["0001", "0001"]}]):
            with self.subTest(wrong=wrong), self.assertRaises(ValueError):
                score_run(dict(self.run, predictions=wrong), *self.inputs)
        with self.assertRaises(ValueError):
            score_run(dict(self.run, inputs={}), *self.inputs)

    def test_duplicate_query_and_invalid_labels(self):
        self.negatives.write_text(json.dumps(dict(self.neg, id=self.topic["id"])))
        with self.assertRaisesRegex(ValueError, "duplicate"):
            read_inputs(self.corpus, self.queries, self.negatives)
        self.negatives.write_text(json.dumps(dict(self.neg, accepted_card_ids=["0003"])))
        with self.assertRaisesRegex(ValueError, "accepted IDs"):
            read_inputs(self.corpus, self.queries, self.negatives)

    def test_keyword_release_order_normalization_and_all_terms(self):
        engine = KeywordSearch(self.cards)
        self.assertEqual(engine.search("the Shélter!?"), ["0001", "0002", "0003"])
        self.assertEqual(engine.search("shelter seams"), ["0001"])
        self.assertEqual(engine.search("shelters"), [])
        self.assertEqual(engine.search("in the"), [])

    def test_cli_writes_and_rescores_run(self):
        args = ["--corpus", str(self.corpus), "--queries", str(self.queries), "--negatives", str(self.negatives)]
        output = self.dir / "run.json"
        subprocess.run([sys.executable, "-B", str(HERE / "run.py"), *args, "--output", str(output)], check=True,
                       capture_output=True)
        result = subprocess.run([sys.executable, "-B", str(HERE / "score.py"), *args, "--run", str(output)],
                                check=True, capture_output=True)
        run = json.loads(output.read_bytes())
        self.assertEqual(json.loads(result.stdout), run["scores"])
        self.assertIsNone(run["measurements"]["pixel_7"])
        self.assertEqual(len(run["examples"]), 3)
        run["scores"]["overall"]["top3_hits"] = 123
        output.write_text(json.dumps(run))
        result = subprocess.run([sys.executable, "-B", str(HERE / "score.py"), *args, "--run", str(output)],
                                capture_output=True)
        self.assertNotEqual(result.returncode, 0)

    def freeze_suite(self, name="trail-map", version="1.0"):
        return freeze(SimpleNamespace(name=name, version=version, corpus=self.corpus, queries=self.queries,
                                      negatives=self.negatives, output=self.dir / (name + "-" + version)))

    def cli(self, command, *args, check=True):
        return subprocess.run([sys.executable, "-B", str(HERE / command), *map(str, args)],
                              capture_output=True, text=True, check=check)

    def test_frozen_suite_is_portable_and_scores_only_against_its_own_identity(self):
        manifest = self.freeze_suite()
        second = self.freeze_suite(version="1.1")
        first_snapshot = load_manifest(manifest)
        self.assertEqual(first_snapshot.suite["manifest_sha256"], hashlib.sha256(manifest.read_bytes()).hexdigest())
        self.assertIsNone(first_snapshot.edition)
        with self.assertRaises(FileExistsError):
            self.freeze_suite()
        moved = self.dir / "portable"
        manifest.parent.rename(moved)
        manifest = moved / "manifest.json"
        self.corpus.write_text("the contributor is drafting the next version")
        self.assertEqual(load_manifest(manifest).hashes, first_snapshot.hashes)
        output = self.dir / "custom.json"
        self.cli("run.py", "--suite", manifest, "--output", output)
        run = json.loads(output.read_bytes())
        self.assertEqual(run["suite"], first_snapshot.suite)
        self.assertEqual(run["scores"], json.loads(self.cli("score.py", "--suite", manifest, "--run", output).stdout))
        self.assertNotEqual(self.cli("score.py", "--suite", second, "--run", output, check=False).returncode, 0)
        self.assertNotEqual(self.cli("score.py", "--run", output, check=False).returncode, 0)
        self.assertNotEqual(self.cli("score.py", "--suite", manifest, "--queries", self.queries,
                                    "--run", output, check=False).returncode, 0)
        self.assertNotEqual(self.cli("run.py", "--suite", manifest, "--output", manifest, check=False).returncode, 0)
        self.assertEqual(load_manifest(manifest).suite, first_snapshot.suite)

    def test_suite_rejects_stale_modified_and_escaping_inputs(self):
        manifest = self.freeze_suite()
        original = json.loads(manifest.read_bytes())
        for field, value in (("sha256", "f" * 64), ("rows", 500), ("path", "../cards.json")):
            changed = copy.deepcopy(original)
            changed["inputs"]["corpus"][field] = value
            manifest.write_text(json.dumps(changed))
            with self.subTest(field=field), self.assertRaises(ValueError):
                load_manifest(manifest)
        manifest.write_text(json.dumps(original))
        path = manifest.parent / "corpus.json"
        path.unlink()
        path.symlink_to(self.corpus)
        with self.assertRaisesRegex(ValueError, "inside the suite"):
            load_manifest(manifest)
        self.negatives.write_text(json.dumps(dict(self.neg, accepted_card_ids=["9999"])))
        with self.assertRaises(ValueError):
            self.freeze_suite(version="bad")
        self.assertFalse((self.dir / "trail-map-bad").exists())

    def test_reference_checks_every_rank_and_ignores_row_order_and_timing(self):
        args = ["--corpus", self.corpus, "--queries", self.queries, "--negatives", self.negatives]
        candidate, reference = self.dir / "candidate.json", self.dir / "reference.json"
        reference.write_text(json.dumps(self.run))
        revised = copy.deepcopy(self.run)
        revised["predictions"].reverse()
        revised["predictions"][0]["host_search_ms"] = 9000
        candidate.write_text(json.dumps(revised))
        cmd = ["score.py", *args, "--run", candidate, "--reference-run", reference]
        self.assertEqual(json.loads(self.cli(*cmd).stdout)["overall"]["top3_hits"], 2)
        # The accepted card stays first. Changing the remaining ordered IDs still fails reproduction.
        revised["predictions"][-1]["ranked_card_ids"].append("0003")
        candidate.write_text(json.dumps(revised))
        result = self.cli(*cmd, check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("rank mismatch", result.stderr)

    def test_pinned_model_recipe_resolves_prompts_and_rejects_ambiguous_settings(self):
        path = self.dir / "model.json"
        recipe = {"model_id": "intfloat/e5-small-v2", "revision": "a" * 40, "query_prefix": "query: ",
                  "document_prefix": "passage: "}
        def options(**changes):
            defaults = dict(model_config=path, method=None, model_id=None, revision=None, query_prefix=None,
                            document_prefix=None, model_dir=None)
            return SimpleNamespace(**dict(defaults, **changes))
        path.write_text(json.dumps(recipe))
        args = options()
        configure_model(args)
        self.assertEqual((args.method, args.query_prefix, args.document_prefix), ("custom", "query: ", "passage: "))
        self.assertEqual(args.model_config_sha256, hashlib.sha256(path.read_bytes()).hexdigest())
        for opt in (options(query_prefix=""), options(method="gte")):
            with self.assertRaises(ValueError):
                configure_model(opt)
        for changes in ({"revision": "main"}, {"model_name": "unknown key"}, {"query_prefix": False},
                        {"model_id": "../local"}):
            path.write_text(json.dumps(dict(recipe, **changes)))
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                configure_model(options())

    @unittest.skipUnless(importlib.util.find_spec("numpy"), "embedding test needs numpy")
    def test_document_prompt_reaches_every_window_and_query_uses_its_own_prompt(self):
        cards = copy.deepcopy(self.cards)
        cards[0]["body"] = "map " * 129
        observed = []
        def encode(texts):
            observed.extend(texts)
            return [[1.0, 0.0] for _ in texts]
        engine = EmbeddingSearch(cards, encode, "query: ", 2, None, document_prefix="passage: ")
        passages, _ = card_passages(cards)
        self.assertCountEqual(observed, ["passage: " + text for text in passages])
        engine.search("read my map")
        self.assertEqual(observed[-1], "query: read my map")

    @unittest.skipUnless(importlib.util.find_spec("numpy"), "embedding test needs numpy")
    def test_dense_ranks_best_passage_ties_and_threshold(self):
        cards = copy.deepcopy(self.cards)
        cards[0]["body"] = "word " * 128 + "target"
        def encode(texts):
            return [[1, 0] if "target" in text else [0, 1] for text in texts]
        self.assertEqual(card_passages(cards)[1], [0, 2, 3])
        engine = EmbeddingSearch(cards, encode, "", 2, None)
        self.assertEqual(engine.search("target"), ["0001", "0002", "0003"])
        archive = self.dir / "index.npz"
        engine.save(archive)
        restored = EmbeddingSearch.load(archive, cards, lambda texts: [[1, 1]], "", 0.8)
        self.assertEqual(restored.search("uncertain"), [])


if __name__ == "__main__":
    unittest.main()
