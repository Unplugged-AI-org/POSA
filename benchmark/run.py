"""Run the POSA card retrieval benchmark and write a rescorable submission."""

import argparse
import hashlib
import json
import math
import os
import platform
import re
import statistics
import subprocess
import tempfile
import threading
import time
from pathlib import Path

from embeddings import (BODY_WORDS, MODELS, EmbeddingSearch, custom_adapter, file_sha256,
                        index_manifest, manifest_path, onnx_adapter, record_index)
from score import score_run
from suite import add_input_arguments, json_object, select_inputs
from keyword_search import KeywordSearch


EXAMPLES = ["shelter", "Where should I pitch camp tonight?", "xylophonicquasar"]


def positive_int(value):
    value = int(value)
    if value < 1:
        raise argparse.ArgumentTypeError("must be a positive integer")
    return value


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("w", dir=path.parent, delete=False, encoding="utf-8") as temp:
        try:
            json.dump(data, temp, indent=2, ensure_ascii=False, allow_nan=False)
            temp.write("\n")
        except BaseException:
            os.unlink(temp.name)
            raise
    os.replace(temp.name, path)


def build_search(args, cards, hashes, temp_dir):
    if args.method == "keyword":
        settings = {"id": "FieldGuide.kt", "revision": "ddf1378abf346fc5404f0661b2de69fae46619a3",
                    "runtime": "Python port", "no_match_rule": "empty unless every non-stopword matches"}
        return KeywordSearch(cards), settings, {"model_download_bytes": 0, "index_file_bytes": None,
                                                "index_format": "in-memory field term counts"}

    if args.method == "custom":
        encode, settings, assets_bytes = custom_adapter(
            args.model_id, args.revision, args.query_prefix, args.threads)
        settings["document_prefix"] = args.document_prefix
    else:
        encode, settings, assets_bytes = onnx_adapter(args.method, args.model_dir, args.threads)
    encoder_settings = dict(settings)
    if args.model_config:
        settings["model_config_sha256"] = args.model_config_sha256
    settings.update({"batch_size": args.batch_size, "body_words_per_window": BODY_WORDS,
                     "document_text": "title + newline + summary + newline + consecutive body window",
                     "scoring": "maximum normalized float32 cosine across windows; ties by card ID",
                     "no_match_rule": "always return top 3" if args.min_cosine is None
                     else f"empty if best cosine < {args.min_cosine}", "min_cosine": args.min_cosine})
    if args.index_input:
        index = args.index_input
        actual = json.loads(manifest_path(index).read_bytes())
        if actual != index_manifest(index, hashes["corpus_sha256"], encoder_settings, args.batch_size):
            raise ValueError("cached index manifest, encoder, or SHA-256 does not match")
        engine = EmbeddingSearch.load(index, cards, encode, settings["query_prefix"], args.min_cosine)
    else:
        engine = EmbeddingSearch(cards, encode, settings["query_prefix"], args.batch_size, args.min_cosine,
                                 document_prefix=settings.get("document_prefix", ""))
        index = args.index_output or temp_dir / "index.npz"
        index.parent.mkdir(parents=True, exist_ok=True)
        engine.save(index)
        if args.index_output:
            record_index(index, hashes["corpus_sha256"], encoder_settings, args.batch_size)
    footprint = {"model_download_bytes": assets_bytes,
                 "model_size_method": "combined ONNX weights and tokenizer.json" if assets_bytes else None,
                 "index_file_bytes": index.stat().st_size, "index_sha256": file_sha256(index),
                 "index_format": "uncompressed NPZ (float32 vectors, public IDs, start rows)",
                 "windows": len(engine.index), "dimensions": engine.index.shape[1]}
    return engine, settings, footprint


class SearchMemory:
    """Sample this process's resident size, including the loaded model and index."""

    def __init__(self):
        self.peak = None
        self.stopped = threading.Event()
        self.worker = None

    def __enter__(self):
        try:
            import psutil
        except (ImportError, OSError):
            return self
        try:
            process = psutil.Process()
            self.peak = process.memory_info().rss
        except (OSError, psutil.Error, NotImplementedError):
            return self
        def sample():
            try:
                while not self.stopped.wait(0.02):
                    self.peak = max(self.peak, process.memory_info().rss)
                self.peak = max(self.peak, process.memory_info().rss)
            except (OSError, psutil.Error, NotImplementedError):
                self.peak = None
        self.worker = threading.Thread(target=sample, daemon=True)
        self.worker.start()
        return self

    def __exit__(self, *unused):
        self.stopped.set()
        if self.worker:
            self.worker.join()


def host_environment():
    processor = platform.processor() or platform.machine()
    if platform.system() == "Darwin":
        result = subprocess.run(["/usr/sbin/sysctl", "-n", "machdep.cpu.brand_string"],
                                capture_output=True, text=True, check=False)
        processor = result.stdout.strip() or processor
    elif platform.system() == "Linux":
        try:
            with Path("/proc/cpuinfo").open(errors="replace") as cpuinfo:
                for line in cpuinfo:
                    key, _, value = line.partition(":")
                    if key.strip() == "model name":
                        processor = value.strip() or processor
                        break
        except OSError:
            pass  # Android may restrict access to procfs.
    return {"platform": platform.platform(), "architecture": platform.machine(),
            "processor": processor, "python": platform.python_version(), "logical_cpu_count": os.cpu_count()}


def evaluate(args):
    data = select_inputs(args)
    protected = set(data.paths)
    if args.model_config:
        protected.add(args.model_config.resolve())
    outputs = [args.output]
    if args.index_output:
        outputs.extend([args.index_output, manifest_path(args.index_output)])
    if any(p.resolve() in protected for p in outputs):
        raise ValueError("output would overwrite a benchmark input")
    cards, cases, hashes = data.cards, data.cases, data.hashes
    with tempfile.TemporaryDirectory() as work:
        engine, settings, footprint = build_search(args, cards, hashes, Path(work))
    predictions = []
    with SearchMemory() as memory:
        for case in cases.values():
            start = time.perf_counter_ns()
            ranks = engine.search(case["query"])
            elapsed_ms = (time.perf_counter_ns() - start) / 1_000_000
            predictions.append({"id": case["id"], "ranked_card_ids": ranks[:3],
                                "host_search_ms": round(elapsed_ms, 4)})
    examples = [{"query": query, "ranked_card_ids": engine.search(query)[:3]}
                for query in args.demo_query or EXAMPLES]
    times = [p["host_search_ms"] for p in predictions]
    warm = sorted(times[1:])
    timing = {"scope": "one host call per scored query; encoding plus ranking after model/index setup",
              "first_query_after_setup_ms": times[0], "warm_count": len(warm),
              "warm_median_ms": statistics.median(warm) if warm else None,
              "warm_p95_ms": warm[math.ceil(0.95 * len(warm)) - 1] if warm else None,
              "p95_method": "nearest rank", "peak_search_rss_bytes": memory.peak,
              "rss_method": "process RSS sampled every 20 ms during scored queries" if memory.peak else None}
    code_dir = Path(__file__).resolve().parent
    sources = {f: file_sha256(code_dir / f) for f in
               ("run.py", "score.py", "suite.py", "keyword_search.py", "embeddings.py")}
    run = {"schema_version": 1, "dataset_edition": data.edition, "method": args.method, "inputs": hashes,
           "settings": settings, "source_sha256": sources,
           "environment": host_environment(),
           "measurements": {"host": dict(footprint, **timing), "pixel_7": None},
           "predictions": predictions, "examples": examples}
    if data.suite:
        run["suite"] = data.suite
    run["scores"] = score_run(run, cards, cases, hashes)
    write_json(args.output, run)
    return run


def configure_model(args):
    keys = ("model_id", "revision", "query_prefix", "document_prefix")
    if args.model_config:
        if args.method not in (None, "custom") or any(getattr(args, k) is not None for k in keys):
            raise ValueError("--model-config takes a custom model and cannot be combined with individual model settings")
        raw = args.model_config.read_bytes()
        recipe = json_object(raw)
        unknown = recipe.keys() - set(keys)
        if unknown:
            raise ValueError(f"unknown model configuration keys: {', '.join(sorted(unknown))}")
        for k in keys:
            if k in recipe and not isinstance(recipe[k], str):
                raise ValueError(f"{k} must be a string")
            setattr(args, k, recipe.get(k))
        args.model_config_sha256 = hashlib.sha256(raw).hexdigest()
        args.method = "custom"
    args.method = args.method or "keyword"
    if args.method == "custom":
        if not re.fullmatch(r"[\w.-]+(?:/[\w.-]+)?", args.model_id or "", flags=re.ASCII) or any(
                part.startswith((".", "-")) or part.endswith((".", "-")) or ".." in part or "--" in part
                for part in args.model_id.split("/")):
            raise ValueError("custom model_id must be a Hugging Face model ID")
        if Path(args.model_id).is_dir():
            raise ValueError("a local directory shadows the requested Hugging Face model ID")
        if not re.fullmatch(r"[a-f0-9]{40}", args.revision or ""):
            raise ValueError("custom revision must be a full 40-character Hugging Face commit SHA")
        if args.model_dir:
            raise ValueError("--model-dir applies only to the pinned ONNX models")
    elif any(getattr(args, k) is not None for k in keys):
        raise ValueError("individual model IDs, revisions and prompts apply only to --method custom")
    args.query_prefix = args.query_prefix or ""
    args.document_prefix = args.document_prefix or ""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    add_input_arguments(parser)
    parser.add_argument("--method", choices=["keyword", *MODELS, "custom"], help="defaults to keyword")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--model-config", type=Path, help="JSON recipe for a pinned Sentence Transformers checkpoint")
    parser.add_argument("--model-id", help="custom sentence-transformers repository")
    parser.add_argument("--revision", help="full commit of the custom checkpoint")
    parser.add_argument("--query-prefix", help="custom model query prompt")
    parser.add_argument("--document-prefix", help="custom model passage prompt")
    parser.add_argument("--model-dir", type=Path, help="local copy of a pinned built-in checkpoint")
    parser.add_argument("--threads", type=positive_int, default=2)
    parser.add_argument("--batch-size", type=positive_int, default=8)
    parser.add_argument("--min-cosine", type=float, help="abstain if best cosine is below this threshold")
    parser.add_argument("--demo-query", action="append", help="unscored example (repeatable)")
    index = parser.add_mutually_exclusive_group()
    index.add_argument("--index-output", type=Path, help="save an NPZ index and its manifest")
    index.add_argument("--index-input", type=Path, help="reuse a matching index with its manifest")
    args = parser.parse_args()
    if args.min_cosine is not None and not -1 <= args.min_cosine <= 1:
        parser.error("--min-cosine must be between -1 and 1")
    try:
        configure_model(args)
        if args.method == "keyword" and any(x is not None for x in
                (args.min_cosine, args.model_dir, args.index_input, args.index_output)):
            raise ValueError("keyword does not use embedding model, cosine, or index file options")
        run = evaluate(args)
    except (ValueError, OSError, ImportError) as exc:
        parser.exit(1, f"Benchmark failed: {exc}\n")
    print(json.dumps(run["scores"], indent=2))


if __name__ == "__main__":
    main()
