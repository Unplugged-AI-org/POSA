"""Capture and validate self-contained POSA retrieval reports from real devices or emulators."""

import argparse
import hashlib
import json
import math
import re
import statistics
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

from embeddings import file_sha256
from score import score_run
from suite import add_input_arguments, json_object, select_inputs, valid_id


HERE = Path(__file__).resolve().parent
KINDS = ("physical", "emulator", "virtual", "unknown")
PHASES = ("cold", "first_after_setup", "warm")


def digest(value):
    raw = json.dumps(value, sort_keys=True, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()


def read(path):
    return json_object(path.read_bytes())


def require_text(obj, *keys):
    if not isinstance(obj, dict) or not all(valid_id(obj.get(k)) for k in keys):
        raise ValueError("missing or blank " + ", ".join(keys))


def check_hash(value):
    return isinstance(value, str) and re.fullmatch("[0-9a-f]{64}", value) is not None


def check_ms(value):
    if type(value) not in (float, int) or not 0 <= value <= sys.float_info.max or not math.isfinite(value):
        raise ValueError("elapsed_ms must be a finite, nonnegative number")


def ranked_series(run, scope, field):
    predictions = run["predictions"]
    if field == "native_search_ms" and not any(field in r for r in predictions):
        return None
    samples = []
    for i, row in enumerate(predictions):
        check_ms(row.get(field))
        samples.append({"query_id": row["id"], "phase": "first_after_setup" if i == 0 else "warm",
                        "elapsed_ms": row[field]})
    return {"scope": scope, "procedure": "One retrieval per scored query in recorded order, after setup.",
            "run_sha256": digest(run), "samples": samples}


def summarize(series, cases, run_hash):
    if not isinstance(series, dict) or series.get("run_sha256") != run_hash:
        raise ValueError("timing series must identify this exact ranked run by SHA-256")
    require_text(series, "scope", "procedure")
    samples = series.get("samples")
    if not isinstance(samples, list) or not samples:
        raise ValueError("a timing series requires at least one raw sample")
    by_phase = {phase: [] for phase in PHASES}
    for sample in samples:
        if not isinstance(sample, dict) or not valid_id(sample.get("query_id")) or sample["query_id"] not in cases:
            raise ValueError("each timing sample must refer to a scored query in the selected suite")
        if sample.get("phase") not in PHASES:
            raise ValueError("sample phase must be cold, first_after_setup, or warm")
        duration = sample.get("elapsed_ms")
        check_ms(duration)
        by_phase[sample["phase"]].append(duration)
    summary = {"scope": series["scope"], "procedure": series["procedure"]}
    for phase, values in by_phase.items():
        values.sort()
        n = len(values)
        summary[phase] = {"count": n, "p50_ms": statistics.median(values) if n else None,
                          "p95_ms": values[math.ceil(0.95 * n) - 1] if n else None}
    return summary


def native_device(run):
    capture = run.get("device_capture")
    require_text(capture, "device", "kind", "os", "artifact", "source_revision")
    if not check_hash(capture.get("artifact_sha256")):
        raise ValueError("native capture requires the installed artifact SHA-256")
    if capture["kind"] not in KINDS:
        raise ValueError("unknown native device kind")
    if any("host_search_ms" in row for row in run["predictions"]) or (
            isinstance(run.get("measurements"), dict) and run["measurements"].get("host") is not None):
        raise ValueError("native captures cannot import the Python host's measurements")
    return {"name": capture["device"], "kind": capture["kind"], "reported_os": capture["os"],
            "conditions": capture.get("conditions", "")}


def inspect_report(report, data):
    if (report.get("format") != "posa-device-report" or type(report.get("schema_version")) is not int
            or report["schema_version"] != 1 or not check_hash(report.get("recorder_sha256"))):
        raise ValueError("invalid device report format or recorder checksum")
    require_text(report, "packaged_at")
    if datetime.fromisoformat(report["packaged_at"]).tzinfo is None:
        raise ValueError("packaged_at must include a time zone")
    run = report.get("run")
    scores = score_run(run, data.cards, data.cases, data.hashes)
    if run.get("suite") != data.suite or run.get("dataset_edition") != data.edition:
        raise ValueError("ranked run belongs to a different benchmark suite or edition")
    if "scores" in run and run["scores"] != scores:
        raise ValueError("ranked run scores differ from its predictions")
    run_hash = digest(run)
    if report.get("run_sha256") != run_hash:
        raise ValueError("embedded run SHA-256 differs from the declared identity")
    device = report.get("device")
    require_text(device, "name", "kind", "observed_platform", "processor", "runtime")
    if (device["kind"] not in KINDS or not isinstance(device.get("conditions"), str)
            or not isinstance(device.get("reported_os"), str)):
        raise ValueError("invalid device kind, OS annotation, or conditions")
    if (device["observed_platform"] != run["environment"]["platform"]
            or device["processor"] != run["environment"]["processor"] or device["runtime"] != run["settings"]["runtime"]):
        raise ValueError("device platform, processor and runtime must match the ranked run")
    series = report.get("samples")
    if not isinstance(series, list):
        raise ValueError("samples must be an array of timing series")
    if report.get("execution") == "local_python":
        if "device_capture" in run or series != [ranked_series(run, "python_retrieval", "host_search_ms")]:
            raise ValueError("Python device timings must come from the locally executed ranked run")
    elif report.get("execution") == "native_app":
        identity = native_device(run)
        if any(device.get(k) != v for k, v in identity.items()):
            raise ValueError("native device details differ from the originating capture")
        inline = ranked_series(run, "native_retrieval", "native_search_ms")
        if inline and (not series or series[0] != inline):
            raise ValueError("native retrieval series differs from the originating per-query timings")
        supplemental = series[1:] if inline else series
        if (len(supplemental) > 1 or any(not isinstance(s, dict) or s.get("scope") not in
                                        ("native_ui", "native_retrieval") for s in supplemental)):
            raise ValueError("additional native timing scope must be native_ui or native_retrieval")
    else:
        raise ValueError("unknown execution type")
    return scores, [summarize(s, data.cases, run_hash) for s in series]


def make_report(run, data, execution, device, timings=None):
    # Check the submitted run before reading any per-query metadata.
    score_run(run, data.cards, data.cases, data.hashes)
    if execution == "native_app":
        device = native_device(run)
        inline = ranked_series(run, "native_retrieval", "native_search_ms")
    else:
        inline = ranked_series(run, "python_retrieval", "host_search_ms")
    device.update(observed_platform=run["environment"]["platform"], processor=run["environment"]["processor"],
                  runtime=run["settings"]["runtime"])
    report = {"format": "posa-device-report", "schema_version": 1, "execution": execution,
              "packaged_at": datetime.now(timezone.utc).isoformat(), "recorder_sha256": file_sha256(Path(__file__)),
              "device": device, "run_sha256": digest(run), "run": run,
              "samples": ([inline] if inline else []) + ([timings] if timings is not None else [])}
    report["scores"], report["summary"] = inspect_report(report, data)
    return report


def write_report(path, report):
    text = json.dumps(report, indent=2, ensure_ascii=False, allow_nan=False) + "\n"
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8") as out:
        out.write(text)


def run_here(args, forwarded):
    opts = argparse.ArgumentParser(add_help=False, allow_abbrev=False)
    add_input_arguments(opts)
    child, _ = opts.parse_known_args(forwarded)
    flags = []
    for name in ("suite", "corpus", "queries", "negatives"):
        wrapper, inner = getattr(args, name), getattr(child, name)
        if wrapper and inner:
            raise ValueError(f"specify --{name} once")
        if wrapper:
            flags.extend(["--" + name, str(wrapper)])
        else:
            setattr(args, name, inner)
    data = select_inputs(args)
    if any(token.startswith("--") and "--output".startswith(token.split("=")[0]) for token in forwarded):
        raise ValueError("use the device command's --output before the -- separator")
    if args.output.exists():
        raise FileExistsError(f"report already exists: {args.output}")
    with tempfile.TemporaryDirectory() as tmp:
        ranked = Path(tmp) / "run.json"
        subprocess.run([sys.executable, "-B", str(HERE / "run.py"), *flags, *forwarded, "--output", str(ranked)],
                       check=True, stdout=subprocess.DEVNULL)
        run = read(ranked)
    device = {"name": args.device, "kind": args.kind, "reported_os": args.os, "conditions": args.conditions}
    return make_report(run, data, "local_python", device)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    local = sub.add_parser("run", help="run benchmark/run.py on this machine; put its arguments after --")
    local.add_argument("--device", required=True, help="tested device model or hardware name")
    local.add_argument("--kind", choices=KINDS, default="unknown")
    local.add_argument("--os", default="", help="optional outer OS/build when the measured OS is a container")
    local.add_argument("--conditions", default="", help="offline state, container or other measurement conditions")
    native = sub.add_parser("report", help="package a complete native ranked run with capture metadata")
    native.add_argument("--run", type=Path, required=True)
    native.add_argument("--timings", type=Path, help="optional raw native timing series bound to the ranked run")
    for cmd in (native, local):
        cmd.add_argument("--output", type=Path, required=True, help="new device report JSON")
    validate = sub.add_parser("validate", help="re-score and recompute timing summaries")
    validate.add_argument("report", type=Path)
    for cmd in (local, native, validate):
        add_input_arguments(cmd)
    identity = sub.add_parser("digest", help="canonical JSON run hash for a native timing series")
    identity.add_argument("run", type=Path)
    argv = sys.argv[1:]
    split = argv.index("--") if "--" in argv else len(argv)
    args = parser.parse_args(argv[:split])
    forwarded = argv[split + 1:]
    try:
        if args.action != "run" and split < len(argv):
            raise ValueError("only run accepts arguments after --")
        if args.action == "digest":
            print(digest(read(args.run)))
            return
        if args.action == "validate":
            report = read(args.report)
            scores, summary = inspect_report(report, select_inputs(args))
            if digest(report.get("scores")) != digest(scores) or digest(report.get("summary")) != digest(summary):
                raise ValueError("reported scores or timing summaries disagree with the raw evidence")
        else:
            if args.action == "run":
                report = run_here(args, forwarded)
            else:
                report = make_report(read(args.run), select_inputs(args), "native_app", None,
                                     read(args.timings) if args.timings else None)
            write_report(args.output, report)
        print(json.dumps({"device": report["device"], "execution": report["execution"],
                          "scores": report["scores"], "summary": report["summary"]}, indent=2))
    except (ValueError, OSError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Device benchmark failed: {exc}\n")


if __name__ == "__main__":
    main()
