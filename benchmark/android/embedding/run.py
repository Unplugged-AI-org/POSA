"""Run one pinned embedding model on an ARM64 Android device against a prepared POSA index."""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from huggingface_hub import hf_hub_download

HERE = Path(__file__).resolve().parent
BENCH = HERE.parents[1]
sys.path.insert(0, str(BENCH))
from device import make_report, write_report
from embeddings import BODY_WORDS, MODELS, QUERY_PREFIX, card_passages, file_sha256, manifest_path
from suite import OFFICIAL_MANIFEST, load_manifest

SOURCES = ("Cargo.lock", "Cargo.toml", "src/main.rs", "encode.cpp", "build.rs", "build.sh", "run.py")


def read_json(path):
    return json.loads(path.read_bytes())


def prepare(model, index, dataset, work):
    spec = MODELS[model]
    assets = {}
    for filename, digest_key, dest in ((spec["weights"], "weights_sha256", "model.onnx"),
                                       ("tokenizer.json", "tokenizer_sha256", "tokenizer.json")):
        path = Path(hf_hub_download(spec["id"], filename, revision=spec["revision"]))
        if file_sha256(path) != spec[digest_key]:
            raise ValueError(f"wrong frozen {filename}")
        assets[dest] = path
    manifest = read_json(manifest_path(index))
    encoder = manifest["encoder"]
    prefix = spec.get("query_prefix", QUERY_PREFIX)
    if (manifest.get("format") != 1 or encoder.get("max_tokens") != 512
            or encoder.get("pooling") != spec.get("pooling", "CLS")
            or manifest["index_sha256"] != file_sha256(index)
            or manifest["corpus_sha256"] != dataset.hashes["corpus_sha256"]
            or manifest["body_words"] != BODY_WORDS
            or any(encoder.get(k) != v for k, v in spec.items())
            or encoder.get("query_prefix") != prefix
            or encoder.get("document_prefix", "") != spec.get("document_prefix", "")):
        raise ValueError("index does not match selected corpus or model")
    with np.load(index, allow_pickle=False) as saved:
        vec = saved["vectors"]
        starts = saved["starts"].tolist()
        ids = saved["card_ids"].tolist()
        texts, boundaries = card_passages(dataset.cards)
        if (vec.ndim != 2 or vec.dtype != np.float32 or len(vec) != len(texts)
                or not np.isfinite(vec).all() or not np.allclose(np.linalg.norm(vec, axis=1), 1, atol=1e-5)
                or starts != boundaries or ids != [c["id"] for c in dataset.cards]):
            raise ValueError("invalid normalized card index or mapping")
        query_spec = {"query_prefix": prefix, "output": spec["output"], "mean": spec.get("pooling") == "attention-masked mean",
                      "dims": vec.shape[1], "ids": ids, "starts": starts,
                      "queries": [{"id": c["id"], "query": c["query"]} for c in dataset.cases.values()]}
        assets["index.f32"] = work / "index.f32"
        vec.astype("<f4", copy=False).tofile(assets["index.f32"])
    assets["spec.json"] = work / "spec.json"
    assets["spec.json"].write_text(json.dumps(query_spec, ensure_ascii=False), encoding="utf-8")
    return assets, manifest, query_spec


def capture(args, assets):
    adb = shutil.which("adb") or str(Path(os.environ.get("ANDROID_HOME", "")) / "platform-tools/adb")
    connection = [adb, "-s", args.serial] if args.serial else [adb, "-d"]
    def shell(*command):
        return subprocess.check_output([*connection, "shell", *command], text=True).strip()
    def prop(name):
        return shell("getprop", name)
    if prop("ro.product.cpu.abi") != "arm64-v8a":
        raise ValueError("an Android ARM64 device is required")
    if args.kind == "physical" and any(prop(k) == "1" for k in ("ro.kernel.qemu", "ro.boot.qemu")):
        raise ValueError("selected device is an emulator")
    metadata = {"device": prop("ro.product.manufacturer") + " " + prop("ro.product.model"),
                "os": f"Android {prop('ro.build.version.release')} (API {prop('ro.build.version.sdk')})",
                "build": prop("ro.build.id"), "processor": prop("ro.soc.model") or prop("ro.board.platform") or "arm64-v8a"}
    def conditions():
        battery = {}
        for label, value in re.findall(r"^\s*(level|scale|temperature|USB powered|AC powered|status): (\S+)", shell("dumpsys", "battery"), re.M):
            battery[label.replace(" ", "_")] = value
        thermal = re.search(r"^\s*Thermal Status:\s*(\d+)", shell("dumpsys", "thermalservice"), re.M)
        return {"battery": battery, "thermal_status": int(thermal[1]) if thermal else None}
    remote = shell("mktemp", "-d", "/data/local/tmp/posa-embedding-XXXXXXXX")
    if not re.fullmatch(r"/data/local/tmp/posa-embedding-[a-zA-Z0-9]{8}", remote):
        raise RuntimeError("unexpected device temporary directory")
    try:
        for name, path in assets.items():
            subprocess.run([*connection, "push", path, f"{remote}/{name}"], check=True, stdout=subprocess.DEVNULL)
        shell("chmod", "0500", f"{remote}/probe")
        before = conditions()
        result = json.loads(shell(f"cd {remote} && LD_LIBRARY_PATH=. RAYON_NUM_THREADS=1 ./probe"))
        after = conditions()
    finally:
        shell("rm", "-rf", remote)
    return result, metadata, {"before": before, "after": after}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", choices=MODELS, required=True)
    parser.add_argument("--index", type=Path, required=True, help="prepared NPZ and adjacent .npz.json manifest")
    parser.add_argument("--build", type=Path, required=True, help="output directory of build.sh")
    parser.add_argument("--output", type=Path, required=True, help="new portable device report JSON")
    parser.add_argument("--serial", help="select a device if several are connected")
    parser.add_argument("--kind", choices=("physical", "emulator"), required=True)
    parser.add_argument("--conditions", default="", help="additional observed test conditions")
    args = parser.parse_args()
    if args.output.exists():
        parser.error("use a new output file")
    dataset = load_manifest(OFFICIAL_MANIFEST)
    spec = MODELS[args.model]
    with tempfile.TemporaryDirectory(prefix="posa-index-") as tmp:
        assets, manifest, prepared = prepare(args.model, args.index, dataset, Path(tmp))
        assets.update({name: args.build / name for name in ("probe","libonnxruntime.so")})
        asset_hashes = {name: file_sha256(p) for name, p in assets.items()}
        output, device, states = capture(args, assets)
        if [r["id"] for r in output["predictions"]] != list(dataset.cases):
            raise ValueError("unexpected device prediction order or missing observations")
        footprint = {name: assets[name].stat().st_size for name in assets}
    source = {s: file_sha256(HERE / s) for s in SOURCES}
    source_hash = hashlib.sha256(json.dumps(source, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
    meta = {"device": device["device"], "kind": args.kind, "os": device["os"], "artifact": "POSA Android ARM64 native embedding benchmark",
            "artifact_sha256": asset_hashes["probe"], "source_revision": "sha256:" + source_hash,
            "conditions": ("Native Android shell process using the CPU. Timing includes on-device query tokenization, encoding, "
                           "normalization and exhaustive ranking of the host-prepared card vectors. " + args.conditions).strip()}
    measured = {"setup_ms": output["setup_ms"], "setup_scope": "load test specification, float32 index, tokenizer and ONNX CPU session",
                "process_high_water_rss_bytes": output["process_high_water_rss_bytes"],
                "rss_method": "Linux VmHWM for the entire native process, including setup",
                "index_sha256": manifest["index_sha256"], "index_npz_bytes": args.index.stat().st_size,
                "windows": footprint["index.f32"] // (4*prepared["dims"]),
                "dimensions": prepared["dims"], "staged_asset_bytes": footprint, "staged_asset_sha256": asset_hashes,
                "operating_conditions": states}
    reference = read_json(BENCH / "retrieval/results" / f"{args.model}.json")
    measured["matches_published_index"] = manifest["index_sha256"] == reference["measurements"]["host"]["index_sha256"]
    raw = {"schema_version": 1, "method": args.model, "dataset_edition": dataset.edition, "inputs": dataset.hashes,
           "device_capture": meta, "environment": {"platform": device["os"], "processor": device["processor"],
                                                    "architecture": "arm64-v8a", "android_build": device["build"]},
           "settings": {**spec, "runtime": "ONNX Runtime Android 1.22.0 CPU, Hugging Face tokenizers 0.19.1",
                        "threads": 2, "max_tokens": 512, "pooling": spec.get("pooling", "CLS"),
                        "query_prefix": prepared["query_prefix"], "document_prefix": spec.get("document_prefix", ""),
                        "no_match_rule": "always return top 3"},
           "measurements": {"native": measured}, "source_sha256": source,
           "predictions": output["predictions"]}
    report = make_report(raw, dataset, "native_app", None)
    write_report(args.output, report)
    print(json.dumps({"model": args.model, "device": device["device"], "scores": report["scores"], "summary": report["summary"]}))

if __name__ == "__main__":
    main()
