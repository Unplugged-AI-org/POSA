"""Validate a POSA Bench submission and recompute its scores from ranked IDs."""

import argparse
import json
from pathlib import Path

from suite import add_input_arguments, read_inputs, select_inputs, valid_id


def score_run(run, cards, cases, hashes):
    if (not isinstance(run, dict) or type(run.get("schema_version")) is not int
            or run["schema_version"] != 1 or run.get("inputs") != hashes):
        raise ValueError("run schema or dataset checksums do not match")
    if not valid_id(run.get("method")):
        raise ValueError("submission must identify the method")
    for field, required in (("settings", ("id", "revision", "runtime", "no_match_rule")),
                            ("environment", ("platform", "processor"))):
        metadata = run.get(field)
        if not isinstance(metadata, dict) or not all(valid_id(metadata.get(k)) for k in required):
            raise ValueError(f"{field} requires {', '.join(required)}")
    if not isinstance(run.get("predictions"), list):
        raise ValueError("predictions must be an array")
    ids = {c["id"] for c in cards}
    predictions = {}
    for row in run["predictions"]:
        if not isinstance(row, dict) or not valid_id(row.get("id")):
            raise ValueError("prediction requires a query ID")
        key = row["id"]
        if key in predictions or key not in cases:
            raise ValueError(f"duplicate or unknown query: {key}")
        ranks = row.get("ranked_card_ids")
        if (not isinstance(ranks, list) or any(not valid_id(v) or v not in ids for v in ranks)
                or len(set(ranks)) != len(ranks)):
            raise ValueError(f"{key} requires an explicit list of unique known card IDs")
        predictions[key] = ranks
    missing = cases.keys() - predictions.keys()
    if missing:
        raise ValueError(f"incomplete run; missing query IDs: {', '.join(sorted(missing))}")
    scores = {group: {"total": 0, "top1_hits": 0, "top3_hits": 0}
              for group in ("overall", "topic", "detail")}
    scores["no_answer"] = {"total": 0, "correct_empty": 0, "false_returns": 0}
    for key, case in cases.items():
        rank = predictions[key]
        if case["group"] == "no_answer":
            block = scores["no_answer"]
            block["total"] += 1
            block["false_returns" if rank else "correct_empty"] += 1
            continue
        accepted = case["accepted_card_ids"]
        for group in ("overall", case["group"]):
            block = scores[group]
            block["total"] += 1
            block["top1_hits"] += int(bool(rank) and rank[0] in accepted)
            block["top3_hits"] += int(any(card_id in accepted for card_id in rank[:3]))
    return scores


def load_run(path, data):
    run = json.loads(path.read_bytes())
    scores = score_run(run, data.cards, data.cases, data.hashes)
    if run.get("suite") != data.suite:
        raise ValueError("run belongs to a different suite; use its frozen manifest")
    if "dataset_edition" in run and run["dataset_edition"] != data.edition:
        raise ValueError("run dataset edition does not match the selected inputs")
    if "scores" in run and run["scores"] != scores:
        raise ValueError("submitted scores disagree with the ranked card IDs")
    ranks = {row["id"]: row["ranked_card_ids"] for row in run["predictions"]}
    return scores, ranks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    add_input_arguments(parser)
    parser.add_argument("--run", type=Path, required=True)
    parser.add_argument("--reference-run", type=Path, help="also require exact ordered card IDs for every query")
    args = parser.parse_args()
    try:
        data = select_inputs(args)
        scores, ranks = load_run(args.run, data)
        if args.reference_run:
            _, reference = load_run(args.reference_run, data)
            mismatches = [k for k in data.cases if ranks[k] != reference[k]]
            if mismatches:
                first = mismatches[0]
                raise ValueError(f"rank mismatch on {len(mismatches)} queries; first {first}: "
                                 f"observed {ranks[first]}, reference {reference[first]}")
    except (ValueError, OSError) as exc:
        parser.exit(1, f"Invalid benchmark submission: {exc}\n")
    print(json.dumps(scores, indent=2))


if __name__ == "__main__":
    main()
