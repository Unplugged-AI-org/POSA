"""Build the Pittsburgh map and search index from the retained OSM extract."""

import argparse
import hashlib
import json
import sqlite3
import struct
import subprocess
from datetime import datetime
from pathlib import Path


HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="empty output directory")
    parser.add_argument("--osmosis", default="osmosis", help="Osmosis 0.49.2 executable")
    args = parser.parse_args()
    args.output.mkdir(exist_ok=True, parents=True)
    if any(args.output.iterdir()):
        parser.error("choose an empty output directory")

    manifest = json.loads((HERE / "manifest.json").read_text(encoding="utf-8"))
    source = manifest["source"]
    source_file = HERE / source["file"]
    if hashlib.sha256(source_file.read_bytes()).hexdigest() != source["sha256"]:
        raise ValueError("the retained source does not match the manifest")
    snapshot = datetime.fromisoformat(source["replicationTimestamp"].replace("Z", "+00:00"))
    snapshot_millis = int(snapshot.timestamp()) * 1000
    bounds = ",".join(str(manifest["bounds"][key]) for key in ("south", "west", "north", "east"))
    map_file = args.output / manifest["map"]["file"]
    poi_file = args.output / manifest["poi"]["file"]
    read = [args.osmosis, "--read-pbf", f"file={source_file}"]
    options = [f"bbox={bounds}", "comment=Map data © OpenStreetMap contributors"]
    subprocess.run(read + ["--mapfile-writer", f"file={map_file}", *options,
                           "threads=1", "tag-values=true", "map-start-position=40.441,-80.01",
                           "map-start-zoom=15"], check=True)
    subprocess.run(read + ["--poi-writer", f"file={poi_file}", *options], check=True)

    # Both writers stamp wall-clock build time. Use the source replication time
    # in the v5 map's date field and the v3 POI metadata for repeatable builds.
    with map_file.open("r+b") as f:
        if f.read(20) != b"mapsforge binary OSM":
            raise ValueError("unexpected Mapsforge magic")
        f.seek(24)
        if struct.unpack(">I", f.read(4))[0] != 5:
            raise ValueError("expected Mapsforge binary v5")
        f.seek(36)
        f.write(struct.pack(">Q", snapshot_millis))
    with sqlite3.connect(poi_file) as db:
        if db.execute("SELECT value FROM metadata WHERE name='version'").fetchone() != ("3",):
            raise ValueError("expected Mapsforge POI v3")
        db.execute("UPDATE metadata SET value=? WHERE name='date'", (str(snapshot_millis),))
        # The writer iterates unordered category sets. Store the same
        # memberships in primary-key order and compact the final database.
        memberships = db.execute(
            "SELECT id, category FROM poi_category_map ORDER BY id, category"
        ).fetchall()
        db.execute("DELETE FROM poi_category_map")
        db.executemany("INSERT INTO poi_category_map VALUES (?, ?)", memberships)
        db.commit()
        db.execute("VACUUM")
    for artifact in (map_file, poi_file):
        print(artifact.name, artifact.stat().st_size, hashlib.sha256(artifact.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
