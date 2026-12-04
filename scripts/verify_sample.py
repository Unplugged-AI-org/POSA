"""Check the public benchmark and the exact assets shipped in an APK or App Bundle."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
CARD = "cards/basic-supplies.xml"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_inventory(names, expected):
    actual = set(names)
    missing = sorted(expected.keys() - actual)
    extra = sorted(actual - expected.keys())
    require(not (missing or extra), f"asset inventory mismatch: missing={missing}, extra={extra}")


def check_asset(name, content, entry):
    require(len(content) == entry["bytes"] and sha256(content).hexdigest() == entry["sha256"],
            f"asset size or SHA-256 mismatch: {name}")


def check_field_guide(cards, metadata):
    require(isinstance(cards, list) and cards, "field guide must contain cards")
    require(len(cards) == metadata["card_count"], "field guide card count differs")
    required = ("id", "title", "body", "summary")
    ids = set()
    for card in cards:
        require(isinstance(card, dict) and all(
            isinstance(card.get(key), str) and card[key].strip() for key in required
        ), "field guide card has missing text")
        require(not {"credit", "reviewStatus"}.intersection(card),
                "unexpected per-card credit or review label")
        require(card["id"] not in ids, f"duplicate field guide ID: {card['id']}")
        ids.add(card["id"])


def check_source(manifest, generated_assets=None):
    entries = manifest["assets"]
    expected = {entry["path"]: entry for entry in entries}
    require(len(expected) == len(entries), "duplicate path in sample manifest")
    roots = [(ASSETS, False)]
    if generated_assets is not None:
        roots.append((generated_assets, True))
    for root, generated in roots:
        paths = sorted(path for path in root.rglob("*") if path.is_file())
        inventory = {name: entry for name, entry in expected.items() if bool(entry.get("generated")) == generated}
        check_inventory((path.relative_to(root).as_posix() for path in paths), inventory)
        for path in paths:
            name = path.relative_to(root).as_posix()
            check_asset(name, path.read_bytes(), inventory[name])

    case = json.loads((ROOT / "benchmark/offline-source.json").read_text(encoding="utf-8"))
    search = json.loads((ROOT / "benchmark/offline-keyword.json").read_text(encoding="utf-8"))
    guide = manifest["field_guide"]
    require(guide["path"] == search["catalog_asset"], "field guide path differs from the benchmark")
    check_field_guide(json.loads((ASSETS / guide["path"]).read_text(encoding="utf-8")), guide)
    card = ElementTree.parse(ASSETS / CARD).getroot()
    outcome = case["expected"]
    require(manifest["catalog_version"] == case["catalog_version"] == card.get("catalog-version"),
            "catalog version differs between manifest, card and benchmark")
    require(card.get("id") == outcome["card_id"], "benchmark card ID differs")
    require(case["question"] == card.findtext("question"), "benchmark example question differs")
    sources = card.findall("source")
    require(len(sources) == 1, "benchmark requires exactly one source")
    require(sources[0].get("title") == outcome["source_title"], "benchmark source title differs")
    require((sources[0].findtext("excerpt") or "").startswith(outcome["excerpt_starts_with"]),
            "benchmark excerpt differs")
    strings = ElementTree.parse(ROOT / "app/src/main/res/values/strings.xml").getroot()
    labels = {
        "reviewed": outcome["answer_label"],
        "show_sources": outcome["source_button"],
    }
    for name, value in labels.items():
        require(strings.findtext(f"string[@name='{name}']") == value, f"benchmark UI text differs: {name}")
    print(f'{manifest["id"]} {manifest["version"]}: {guide["card_count"]} field cards, source checks passed')
    return expected


def check_package(path, expected, libraries=None):
    libraries = libraries or {}
    with ZipFile(path) as archive:
        names = [member.filename for member in archive.infolist() if not member.is_dir()]
        require(len(set(names)) == len(names), f"{path.name}: duplicate archive entry")
        if path.suffix == ".aab":
            required = {"BundleConfig.pb", "base/manifest/AndroidManifest.xml", "base/dex/classes.dex"}
            require(required.issubset(names), f"{path.name}: missing App Bundle manifest, configuration or code")
            for name in names:
                require(name == "BundleConfig.pb" or name.startswith(("base/", "META-INF/", "BUNDLE-METADATA/")),
                        f"{path.name}: unexpected bundle module or file: {name}")
            prefix = "base/assets/"
            dex_directory = "base/dex/"
            lib_directory = "base/lib/"
        elif path.suffix == ".apk":
            require("AndroidManifest.xml" in names and "classes.dex" in names,
                    f"{path.name}: missing APK manifest or classes")
            require("BundleConfig.pb" not in names, f"{path.name}: unexpected App Bundle metadata")
            prefix = "assets/"
            dex_directory = ""
            lib_directory = "lib/"
        else:
            raise ValueError(f"expected an .apk or .aab file: {path.name}")
        for name in names:
            parts = name.split("/")
            require(not ({"", ".", ".."}.intersection(parts) or "\\" in name), f"invalid package path: {name}")
            if name.startswith(prefix):
                continue
            if name.startswith(lib_directory) and name[len(lib_directory):] in libraries:
                check_asset(name, archive.read(name), libraries[name[len(lib_directory):]])
                continue
            require("assets" not in parts[:-1], f"unexpected asset directory: {name}")
            if name.lower().endswith(".dex"):
                require(re.fullmatch(dex_directory + r"classes(?:[2-9]|[1-9]\d+)?\.dex", name),
                        f"unexpected executable location: {name}")
            require(not name.lower().endswith((".so", ".onnx", ".gguf", ".tflite", ".sqlite", ".db")),
                    f"unexpected native library, model or database: {name}")
        assets = [name[len(prefix):] for name in names if name.startswith(prefix)]
        check_inventory(assets, expected)
        missing_libs = {lib_directory + lib for lib in libraries}.difference(names)
        require(not missing_libs, f"{path.name}: missing runtime libraries: {sorted(missing_libs)}")
        for name in assets:
            if name.endswith((".onnx", ".f32")) and path.suffix == ".apk":
                require(archive.getinfo(prefix + name).compress_type == 0,
                        f"{path.name}: memory-mapped asset must be stored uncompressed: {name}")
            check_asset(name, archive.read(prefix + name), expected[name])
    print(f"{path.name}: {len(assets)} verified assets; file SHA-256 {sha256(path.read_bytes()).hexdigest()}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--generated-assets", type=Path, help="also verify the extracted Android model assets")
    parser.add_argument("--runtime-aar", type=Path, help="verify the original Maven runtime artifact")
    parser.add_argument("packages", nargs="*", type=Path, metavar="APK_OR_AAB")
    args = parser.parse_args()
    try:
        manifest = json.loads((ROOT / "release/public-sample.json").read_bytes())
        expected = check_source(manifest, args.generated_assets)
        runtime = manifest["semantic_search"]["runtime"]
        if args.runtime_aar:
            require(sha256(args.runtime_aar.read_bytes()).hexdigest() == runtime["aar_sha256"],
                    "ONNX Runtime AAR SHA-256 differs from the release manifest")
        for path in args.packages:
            check_package(path, expected, runtime["libraries"])
    except (OSError, ValueError, BadZipFile, KeyError, ElementTree.ParseError) as error:
        sys.exit(f"Verification failed: {error}")


if __name__ == "__main__":
    main()
