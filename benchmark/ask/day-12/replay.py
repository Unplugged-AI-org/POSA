"""Generate the Day 12 Android ranker's host reference using the frozen Snowflake index."""

import argparse
import json
from pathlib import Path
import sys

import numpy as np

BENCH = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(BENCH))
from embeddings import EmbeddingSearch, file_sha256, normalized, onnx_adapter
from run import host_environment
from score import score_run
from suite import OFFICIAL_MANIFEST, load_manifest


def replay():
    data = load_manifest(OFFICIAL_MANIFEST)
    release = json.loads((BENCH.parent / "release/public-sample.json").read_bytes())["semantic_search"]
    index_path = BENCH.parent / release["index_manifest"].removesuffix(".json")
    if file_sha256(index_path) != release["index"]["sha256"]:
        raise ValueError("Snowflake index checksum mismatch")
    encode, settings, _ = onnx_adapter("snowflake", None, 2)
    search = EmbeddingSearch.load(index_path, data.cards, encode, settings["query_prefix"], None)

    def rank(query):
        vector = normalized(encode([search.prefix + query]))[0]
        windows = search.index @ vector
        scores = 0.25 * windows[search.starts] + 0.75 * np.maximum.reduceat(windows, search.starts)
        top = sorted(range(len(scores)), key=lambda i: (-scores[i], search.ids[i]))[:3]
        return dict(ranked_card_ids=[search.ids[i] for i in top],
                    show_evidence_notice=bool(scores[top[0]] < 0.45 and scores[top].mean() < 0.36))

    cases = json.loads((BENCH / "ask/day-09/cases.json").read_bytes())
    examples = [dict(id=case["id"], query=case["prompt"], **rank(case["prompt"]))
                for case in cases["cases"] + cases["held_out"] if case["expected_route"] != "reviewed answer"]
    run = dict(schema_version=1, method="snowflake-android-day12", dataset_edition=data.edition,
               settings=dict(settings, index_sha256=release["index"]["sha256"],
                             scoring="0.25 * opening window cosine + 0.75 * maximum window cosine",
                             no_match_rule="Always return three cards. Show notice when best < 0.45 and mean of top three < 0.36."),
               environment=host_environment(), inputs=data.hashes,
               predictions=[dict(id=case["id"], **rank(case["query"])) for case in data.cases.values()],
               examples=examples)
    run["scores"] = score_run(run, data.cards, data.cases, data.hashes)
    return run


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = replay()
    with args.output.open("x") as output:
        json.dump(result, output, indent=2, allow_nan=False)
        output.write("\n")
