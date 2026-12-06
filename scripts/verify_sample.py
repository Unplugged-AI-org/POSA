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


def stream_digest(stream):
    digest = sha256()
    size = 0
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(block)
        size += len(block)
    return size, digest.hexdigest()


def check_asset(name, stream, entry):
    require(stream_digest(stream) == (entry["bytes"], entry["sha256"]),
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
    roots = [ASSETS, *(generated_assets or [])]
    seen = set()
    for root in roots:
        for path in sorted(p for p in root.rglob("*") if p.is_file()):
            name = path.relative_to(root).as_posix()
            require(name not in seen, f"duplicate source asset: {name}")
            require(name in expected and bool(expected[name].get("generated")) == (root != ASSETS),
                    f"unexpected source asset: {name}")
            seen.add(name)
            with path.open("rb") as stream:
                check_asset(name, stream, expected[name])
    check_inventory(seen, {name: entry for name, entry in expected.items()
                           if generated_assets or not entry.get("generated")})
    map_path = "maps/pennsylvania.map"
    require((ASSETS / "maps/pennsylvania.sha256").read_text().strip() == expected[map_path]["sha256"],
            "Pennsylvania map cache key differs from the packaged map checksum")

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


def check_theme_assets(archive, names, roots, theme):
    """Check Mapsforge's JAR resources using sorted sha256sum-format lines."""
    files = {}
    for root in roots:
        for name in names:
            if name.startswith(root):
                relative = name[len(root):]
                if relative.startswith(("mapsforge/", "patterns/", "symbols/")):
                    require(relative not in files, f"duplicate theme asset: {relative}")
                    files[relative] = name
    require(len(files) == theme["file_count"], "Mapsforge theme file count differs")
    inventory = sha256()
    for relative, name in sorted(files.items()):
        with archive.open(name) as stream:
            _, checksum = stream_digest(stream)
        inventory.update(f"{checksum}  {relative}\n".encode("utf-8"))
    require(inventory.hexdigest() == theme["inventory_sha256"], "Mapsforge theme inventory SHA-256 mismatch")
    return set(files.values())


def check_package(path, expected, libraries=None, theme=None):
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
        # AAB Java resources can be placed under base/root by the Android plugin.
        theme_roots = ("base/root/assets/", prefix) if path.suffix == ".aab" else (prefix,)
        theme_files = check_theme_assets(archive, names, theme_roots, theme) if theme else set()
        for name in names:
            parts = name.split("/")
            require(not ({"", ".", ".."}.intersection(parts) or "\\" in name), f"invalid package path: {name}")
            if name.startswith(prefix) or name in theme_files:
                continue
            if name.startswith(lib_directory) and name[len(lib_directory):] in libraries:
                with archive.open(name) as stream:
                    check_asset(name, stream, libraries[name[len(lib_directory):]])
                continue
            require("assets" not in parts[:-1], f"unexpected asset directory: {name}")
            if name.lower().endswith(".dex"):
                require(re.fullmatch(dex_directory + r"classes(?:[2-9]|[1-9]\d+)?\.dex", name),
                        f"unexpected executable location: {name}")
            require(not name.lower().endswith((".so", ".onnx", ".gguf", ".tflite", ".sqlite", ".db", ".map")),
                    f"unexpected native library, model, map or database: {name}")
        assets = [name[len(prefix):] for name in names if name.startswith(prefix) and name not in theme_files]
        check_inventory(assets, expected)
        missing_libs = {lib_directory + lib for lib in libraries}.difference(names)
        require(not missing_libs, f"{path.name}: missing runtime libraries: {sorted(missing_libs)}")
        for name in assets:
            if name.endswith((".onnx", ".f32", ".map")) and path.suffix == ".apk":
                require(archive.getinfo(prefix + name).compress_type == 0,
                        f"{path.name}: memory-mapped asset must be stored uncompressed: {name}")
            with archive.open(prefix + name) as stream:
                check_asset(name, stream, expected[name])
    with path.open("rb") as stream:
        print(f"{path.name}: {len(assets)} app assets, {len(theme_files)} theme files verified; "
              f"file SHA-256 {stream_digest(stream)[1]}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--generated-assets", action="append", type=Path,
                        help="also verify generated assets (repeat for each asset directory)")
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
            check_package(path, expected, runtime["libraries"], manifest["map_theme"])
    except (OSError, ValueError, BadZipFile, KeyError, ElementTree.ParseError) as error:
        sys.exit(f"Verification failed: {error}")


if __name__ == "__main__":
    main()
