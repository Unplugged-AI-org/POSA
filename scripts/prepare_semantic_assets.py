"""Stage the pinned offline Snowflake model and card index for Android."""

import argparse
import ast
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import struct
import sys
import tempfile
from urllib.request import urlopen
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
RELEASE = ROOT / "release/public-sample.json"
PREFIX = "retrieval/snowflake/"


def digest(path):
    result = sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def valid_file(path, entry):
    return path.is_file() and path.stat().st_size == entry["bytes"] and digest(path) == entry["sha256"]


def obtain(entry, candidate, cache, offline):
    target = cache / entry["sha256"]
    if valid_file(target, entry):
        return target
    if valid_file(candidate, entry):
        return candidate
    if offline:
        raise ValueError(f"Offline build needs {entry['source']} in {target}")
    cache.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=cache) as staging:
        partial = Path(staging) / "download"
        print(f"Fetching {entry['source']}", flush=True)
        with urlopen(entry["source"], timeout=120) as source, partial.open("wb") as out:
            shutil.copyfileobj(source, out)
        if not valid_file(partial, entry):
            raise ValueError(f"Unexpected size or SHA-256 from {entry['source']}")
        os.replace(partial, target)
    return target


def read_array(archive, name, dtype):
    # The frozen NPZ uses NumPy format 1.0. Decode only the three published array types.
    with archive.open(name + ".npy") as stream:
        if stream.read(8) != b"\x93NUMPY\x01\x00":
            raise ValueError(f"Unsupported NPY format in {name}")
        header_size, = struct.unpack("<H", stream.read(2))
        header = ast.literal_eval(stream.read(header_size).decode("ascii"))
        if header["descr"] != dtype or header["fortran_order"]:
            raise ValueError(f"Unexpected array layout in {name}")
        return header["shape"], stream.read()


def unpack_index(index, output, catalog):
    with ZipFile(index) as archive:
        shape, vectors = read_array(archive, "vectors", "<f4")
        ids_shape, id_bytes = read_array(archive, "card_ids", "<U4")
        starts_shape, start_bytes = read_array(archive, "starts", "<i8")
    ids = [entry.decode("utf-32-le").rstrip("\0") for entry, in struct.iter_unpack("16s", id_bytes)]
    starts = [row for row, in struct.iter_unpack("<q", start_bytes)]
    if (len(shape) != 2 or shape[1] != 768 or len(vectors) != shape[0] * shape[1] * 4
            or ids_shape != starts_shape or ids_shape != (len(ids),) or len(starts) != len(ids)
            or ids != [card["id"] for card in catalog]
            or not starts or starts[0] != 0 or starts[-1] >= shape[0]
            or any(a >= b for a, b in zip(starts, starts[1:]))):
        raise ValueError("Snowflake index dimensions or card mapping differ from the packaged catalog")
    (output / "index.f32").write_bytes(vectors)
    (output / "cards.json").write_text(json.dumps({"ids": ids, "starts": starts}, separators=(",", ":")) + "\n",
                                       encoding="utf-8")


def prepare(output, cache, offline):
    manifest = json.loads(RELEASE.read_bytes())
    search = manifest["semantic_search"]
    model = json.loads((ROOT / search["index_manifest"]).read_bytes())
    encoder = model["encoder"]
    entries = {a["path"]: a for a in manifest["assets"] if a.get("generated") and a["path"].startswith(PREFIX)}
    model_asset = entries[PREFIX + "model_int8.onnx"]
    tokenizer = entries[PREFIX + "tokenizer.json"]
    index = search["index"]
    catalog = ROOT / "app/src/main/assets" / manifest["field_guide"]["path"]
    if (model_asset["sha256"] != encoder["weights_sha256"] or tokenizer["sha256"] != encoder["tokenizer_sha256"]
            or index["sha256"] != model["index_sha256"] or digest(catalog) != model["corpus_sha256"]):
        raise ValueError("Snowflake release and benchmark asset manifests disagree")

    hf_home = Path(os.environ.get("HF_HOME", Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "huggingface"))
    hub = Path(os.environ.get("HF_HUB_CACHE", hf_home / "hub"))
    snapshot = hub / ("models--" + encoder["id"].replace("/", "--")) / "snapshots" / encoder["revision"]
    weights = obtain(model_asset, snapshot / encoder["weights"], cache, offline)
    vocab = obtain(tokenizer, snapshot / "tokenizer.json", cache, offline)
    index_file = obtain(index, ROOT / search["index_manifest"].removesuffix(".json"), cache, offline)
    output.mkdir(parents=True, exist_ok=True)
    # Verify the complete staged set before replacing any build output.
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        staged = Path(temp)
        root = staged / PREFIX
        root.mkdir(parents=True)
        shutil.copyfile(weights, root / "model_int8.onnx")
        shutil.copyfile(vocab, root / "tokenizer.json")
        unpack_index(index_file, root, json.loads(catalog.read_bytes()))
        for name, entry in entries.items():
            if not valid_file(staged / name, entry):
                raise ValueError(f"Prepared bytes differ from the release manifest for {name}")
        for name in entries:
            target = output / name
            target.parent.mkdir(parents=True, exist_ok=True)
            os.replace(staged / name, target)
    print(f"Prepared {len(entries)} verified semantic assets in {output}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--cache", type=Path, default=ROOT / ".gradle/posa-assets")
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    try:
        prepare(args.output, args.cache, args.offline)
    except (OSError, ValueError, KeyError) as exc:
        sys.exit(f"Asset preparation failed: {exc}")


if __name__ == "__main__":
    main()
