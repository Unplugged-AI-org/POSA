"""Freeze, validate and load portable POSA benchmark suites."""

import argparse
import hashlib
import json
import shutil
import tempfile
from collections import Counter
from dataclasses import dataclass
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
OFFICIAL_MANIFEST = ROOT / "benchmark/retrieval/manifest.json"
FILENAMES = {"corpus": "corpus.json", "questions": "questions.jsonl", "no_answer": "no-answer.jsonl"}
HASH_KEYS = {"corpus": "corpus_sha256", "questions": "queries_sha256", "no_answer": "negatives_sha256"}


def valid_id(value):
    return isinstance(value, str) and bool(value.strip())


def read_inputs(corpus, queries, negatives):
    corpus_bytes = corpus.read_bytes()
    cards = json.loads(corpus_bytes)
    hashes = {"corpus_sha256": hashlib.sha256(corpus_bytes).hexdigest()}
    if not isinstance(cards, list) or not cards:
        raise ValueError("corpus must be a nonempty array")
    card_ids = set()
    for card in cards:
        if not isinstance(card, dict) or not valid_id(card.get("id")):
            raise ValueError("invalid card ID")
        if card["id"] in card_ids or any(not isinstance(card.get(k), str) for k in ("title", "summary", "body")):
            raise ValueError(f"duplicate card or missing text: {card['id']}")
        card_ids.add(card["id"])
    cases = {}
    for path, key, groups in ((queries, "queries_sha256", {"topic", "detail"}),
                              (negatives, "negatives_sha256", {"no_answer"})):
        data = path.read_bytes()
        hashes[key] = hashlib.sha256(data).hexdigest()
        lines = data.decode("utf-8").splitlines()
        if not lines and key == "queries_sha256":
            raise ValueError(f"empty query file: {path}")
        for number, line in enumerate(lines, 1):
            row = json.loads(line)
            if not isinstance(row, dict) or not valid_id(row.get("id")) or row["id"] in cases:
                raise ValueError(f"invalid or duplicate query ID at {path.name}:{number}")
            group = row.get("group")
            labels = row.get("accepted_card_ids")
            if not isinstance(group, str) or group not in groups or not valid_id(row.get("query")):
                raise ValueError(f"invalid group or text for {row['id']}")
            if (not isinstance(labels, list) or any(not valid_id(v) or v not in card_ids for v in labels)
                    or len(set(labels)) != len(labels) or bool(labels) != (group != "no_answer")):
                raise ValueError(f"invalid accepted IDs for {row['id']}")
            cases[row["id"]] = row
    return cards, cases, hashes


@dataclass
class Dataset:
    cards: list
    cases: dict
    hashes: dict
    paths: set
    edition: str | None = None
    suite: dict | None = None


def json_object(raw):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError(f"duplicate JSON key: {key}")
            result[key] = value
        return result
    obj = json.loads(raw, object_pairs_hook=unique)
    if not isinstance(obj, dict):
        raise ValueError("expected a JSON object")
    return obj


def inventory(cards, cases, hashes, paths):
    counts = Counter(row["group"] for row in cases.values())
    groups = {k: counts[k] for k in ("topic", "detail", "no_answer")}
    rows = {"corpus": len(cards), "questions": len(cases) - counts["no_answer"], "no_answer": counts["no_answer"]}
    inputs = {k: {"path": paths[k], "rows": rows[k], "sha256": hashes[HASH_KEYS[k]]} for k in FILENAMES}
    return inputs, groups


def load_manifest(path):
    path = path.resolve()
    raw = path.read_bytes()
    manifest = json_object(raw)
    official = path == OFFICIAL_MANIFEST
    base = ROOT if official else path.parent
    if not official and (type(manifest.get("schema_version")) is not int or manifest["schema_version"] != 1
                         or not valid_id(manifest.get("name")) or not valid_id(manifest.get("version"))):
        raise ValueError("custom suite requires schema_version 1, a name and a version")
    inputs = manifest.get("inputs")
    if not isinstance(inputs, dict) or set(inputs) != set(FILENAMES):
        raise ValueError("manifest inputs must contain corpus, questions and no_answer")
    paths = {}
    for key, item in inputs.items():
        if not isinstance(item, dict) or not valid_id(item.get("path")) or type(item.get("rows")) is not int:
            raise ValueError(f"invalid input record for {key}")
        relative = Path(item["path"])
        target = (base / relative).resolve()
        if relative.is_absolute() or not target.is_relative_to(base):
            raise ValueError(f"{key} path must stay inside the suite directory")
        paths[key] = target
    cards, cases, hashes = read_inputs(*(paths[k] for k in FILENAMES))
    expected, groups = inventory(cards, cases, hashes, {k: inputs[k]["path"] for k in FILENAMES})
    for key in FILENAMES:
        if any(inputs[key].get(field) != expected[key][field] for field in ("rows", "sha256")):
            raise ValueError(f"{key} SHA-256 or row count differs from frozen manifest")
    if (manifest.get("groups") != groups or
            any(type(v) is not int for v in manifest["groups"].values())):
        raise ValueError("group counts differ from frozen manifest")
    selected = Dataset(cards, cases, hashes, {path, *paths.values()})
    if official:
        selected.edition = manifest["edition"]
    else:
        selected.suite = {"name": manifest["name"], "version": manifest["version"],
                          "manifest_sha256": hashlib.sha256(raw).hexdigest()}
    return selected


def add_input_arguments(parser):
    parser.add_argument("--suite", type=Path, help="frozen suite manifest (defaults to the official edition)")
    parser.add_argument("--corpus", type=Path, help="override the field-guide JSON array for an ad hoc run")
    parser.add_argument("--queries", type=Path, help="override the answerable questions JSONL")
    parser.add_argument("--negatives", type=Path, help="override the no-answer questions JSONL")


def select_inputs(args):
    overrides = (args.corpus, args.queries, args.negatives)
    if not any(overrides):
        return load_manifest(args.suite or OFFICIAL_MANIFEST)
    if args.suite:
        raise ValueError("--suite cannot be combined with individual input overrides")
    if not OFFICIAL_MANIFEST.is_file() and all(overrides):
        cards, cases, hashes = read_inputs(*overrides)
        return Dataset(cards, cases, hashes, {p.resolve() for p in overrides})
    official = json_object(OFFICIAL_MANIFEST.read_bytes())
    entries = official["inputs"]
    paths = [specified or ROOT / entries[key]["path"] for specified, key in zip(overrides, FILENAMES)]
    cards, cases, hashes = read_inputs(*paths)
    selected = Dataset(cards, cases, hashes, {path.resolve() for path in paths})
    if all(hashes[HASH_KEYS[k]] == entries[k]["sha256"] for k in FILENAMES):
        selected.edition = official["edition"]
    return selected


def freeze(args):
    if not valid_id(args.name) or not valid_id(args.version):
        raise ValueError("a suite needs a name and a version")
    destination = args.output.absolute()
    if destination.exists() or destination.is_symlink():
        raise FileExistsError(f"suite destination already exists: {destination}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as temp:
        stage = Path(temp) / "suite"
        stage.mkdir()
        paths = [stage / filename for filename in FILENAMES.values()]
        for source, target in zip((args.corpus, args.queries, args.negatives), paths):
            shutil.copyfile(source, target)
        cards, cases, hashes = read_inputs(*paths)
        inputs, groups = inventory(cards, cases, hashes, FILENAMES)
        manifest = {"schema_version": 1, "name": args.name, "version": args.version,
                    "inputs": inputs, "groups": groups}
        (stage / "manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        stage.rename(destination)
    return destination / "manifest.json"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    make = sub.add_parser("freeze", help="validate and copy inputs into a new, versioned suite directory")
    for flag in ("name", "version"):
        make.add_argument("--" + flag, required=True)
    for flag in ("corpus", "queries", "negatives", "output"):
        make.add_argument("--" + flag, required=True, type=Path)
    check = sub.add_parser("validate", help="check schema, labels, counts and SHA-256 digests")
    check.add_argument("manifest", type=Path)
    args = parser.parse_args()
    try:
        path = freeze(args) if args.action == "freeze" else args.manifest
        data = load_manifest(path)
    except (OSError, ValueError) as exc:
        parser.exit(1, f"Invalid benchmark suite: {exc}\n")
    print(json.dumps({"manifest": str(path), "suite": data.suite, "dataset_edition": data.edition,
                      "cards": len(data.cards), "queries": len(data.cases)}, indent=2))


if __name__ == "__main__":
    main()


