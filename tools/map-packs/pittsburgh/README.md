# Downtown Pittsburgh sample area

This downloadable area covers Point State Park and part of downtown Pittsburgh. Version `2026-12-06.1` contains a 263,901-byte Mapsforge v5 vector map and a 274,432-byte Mapsforge v3 place index. Both were compiled from the same 489,533-byte OpenStreetMap extract included here. The searchable area spans 40.436° to 40.450° north and 80.018° to 79.992° west. The [manifest](manifest.json) records the filenames, sizes, SHA-256 digests and build provenance.

## One offline search

The reference query is **Fort Pitt Museum**. The index returns one exact-name match inside the park at 40.440679° N, 80.009656° W. Run the following offline from the directory containing the pair.

```sh
sqlite3 -readonly pittsburgh.poi <<'SQL'
SELECT round(lat, 6), round(lon, 6)
FROM poi_index JOIN poi_data USING (id)
WHERE lat BETWEEN 40.436 AND 40.450 AND lon BETWEEN -80.018 AND -79.992
  AND instr(char(13) || data || char(13),
            char(13) || 'name=Fort Pitt Museum' || char(13)) > 0;
SQL
# 40.440679|-80.009656
```

## Source and redistribution

© OpenStreetMap contributors. The retained source, vector map and POI database are available under the [Open Database License 1.0](https://opendatacommons.org/licenses/odbl/1-0/). Preserve this attribution when redistributing or displaying the map. [OpenStreetMap copyright and attribution](https://www.openstreetmap.org/copyright)

The [Geofabrik Pennsylvania extract](https://download.geofabrik.de/north-america/us/pennsylvania.html) carries a replication timestamp of **2026-08-02 20:21:48 UTC**, sequence 4869. The [upstream replication record](https://download.geofabrik.de/north-america/us/pennsylvania-updates/000/004/869.state.txt) confirms the snapshot. The retained [source.osm.pbf](source.osm.pbf) contains all inputs needed to rebuild both files. To recreate that extract from the statewide PBF identified by its checksum in the manifest, run:

```sh
osmosis --read-pbf file=pennsylvania.osm.pbf \
  --bounding-box left=-80.018 bottom=40.436 right=-79.992 top=40.450 completeWays=yes completeRelations=no \
  --write-pbf file=source.osm.pbf omitmetadata=true
```

## Rebuild the pair

Use [Osmosis 0.49.2](https://github.com/openstreetmap/osmosis/releases/tag/0.49.2) and install the Mapsforge [map writer](https://repo.maven.apache.org/maven2/org/mapsforge/mapsforge-map-writer/0.25.0/mapsforge-map-writer-0.25.0-jar-with-dependencies.jar) and [POI writer](https://repo.maven.apache.org/maven2/org/mapsforge/mapsforge-poi-writer/0.25.0/mapsforge-poi-writer-0.25.0-jar-with-dependencies.jar) 0.25.0 JARs in `~/.openstreetmap/osmosis/plugins/`. The reference build used OpenJDK 21.0.10, Python 3.10.13 and SQLite 3.51.0.

| Build input | SHA-256 |
| --- | --- |
| `osmosis-0.49.2.tar` | `2a23a7bf7499a0727ae6987cf66fcafc03b37379dc02177c730f352bd67a0b97` |
| `mapsforge-map-writer-0.25.0-jar-with-dependencies.jar` | `c132d97d492707b30f2bf0c594ce9009eac9a8bde4e6be8ad97a005a506f4b68` |
| `mapsforge-poi-writer-0.25.0-jar-with-dependencies.jar` | `85dd23488511f51a710139dffc8c622d184ea93e817c4ec27dde1c222b7432a7` |

Run the following in this directory. Use a Python interpreter linked to SQLite 3.51.0 to reproduce the POI checksum in the manifest. Other SQLite versions can lay out the same rows differently. The script uses the replication timestamp for both headers, stores POI categories in a stable order, and prints the size and SHA-256 of each output.

```sh
python3 -c 'import sqlite3; print(sqlite3.sqlite_version)'
python3 rebuild.py /tmp/pittsburgh-rebuilt --osmosis /path/to/osmosis-0.49.2/bin/osmosis
cmp pittsburgh.map /tmp/pittsburgh-rebuilt/pittsburgh.map
cmp pittsburgh.poi /tmp/pittsburgh-rebuilt/pittsburgh.poi
```
