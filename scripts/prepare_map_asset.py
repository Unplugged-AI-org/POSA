"""Prepare the checksum-pinned statewide Pennsylvania map for the Android build."""

import argparse
import json
import os
from pathlib import Path
import shutil
import sys
import tempfile

from prepare_semantic_assets import RELEASE, ROOT, obtain, valid_file


def prepare(output, cache, offline):
    manifest = json.loads(RELEASE.read_bytes())
    entries = {asset["path"]: asset for asset in manifest["assets"]}
    entry = entries["maps/pennsylvania.map"]
    checksum_file = ROOT / "app/src/main/assets/maps/pennsylvania.sha256"
    if checksum_file.read_text(encoding="ascii").strip() != entry["sha256"]:
        raise ValueError("Pennsylvania map checksum differs from the release manifest")
    target = output / entry["path"]
    if valid_file(target, entry):
        return

    try:
        source = obtain(entry, target, cache, offline)
    except (OSError, ValueError):
        if offline:
            raise
        # Before the GitHub release exists the original upstream mirror can
        # supply the same bytes. Later mirror revisions fail the same checks.
        source = obtain({**entry, "source": entry["mirror"]}, target, cache, False)

    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        staged = Path(tmp) / target.name
        shutil.copyfile(source, staged)
        os.replace(staged, target)
    print(f"Prepared {entry['bytes']} verified Pennsylvania map bytes in {target}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--cache", type=Path, default=ROOT / ".gradle/posa-assets")
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    try:
        prepare(args.output, args.cache, args.offline)
    except (OSError, ValueError, KeyError) as error:
        sys.exit(f"Map preparation failed: {error}")


if __name__ == "__main__":
    main()
