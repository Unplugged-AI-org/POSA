import ai.unplugged.posa.OfflineMap;
import ai.unplugged.posa.StateMapKt;
import java.io.File;
import java.util.*;
import org.mapsforge.core.model.Tile;
import org.mapsforge.core.util.MercatorProjection;
import org.mapsforge.map.datastore.MapReadResult;

/**
 * Run with Java 17+, the compiled debug Kotlin classes, Mapsforge and kotlin-stdlib on CP.
 * java -Xmx192m -cp "$CP" RenderCheck.java OH.map WV.map PA.map CA.map NV.map
 * Tests data reads and synthetic coordinates, not GPS hardware or rasterized Android pixels.
 */
public class RenderCheck {
    record Stop(String region, String name, double lat, double lon) {}

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static Tile tile(double lat, double lon) {
        byte zoom = 13;
        return new Tile(MercatorProjection.longitudeToTileX(lon, zoom),
                        MercatorProjection.latitudeToTileY(lat, zoom), zoom, 256);
    }

    static MapReadResult read(OfflineMap map, double lat, double lon) {
        require(map.covers(lat, lon), "Uncovered sample " + lat + ", " + lon);
        Tile t = tile(lat, lon);
        require(map.getData().supportsTile(t), "Unsupported tile " + t);
        var result = map.getData().readMapData(t);
        require(result != null && !result.ways.isEmpty(), "No ways at " + lat + ", " + lon);
        return result;
    }

    static void traverse(Map<String, List<File>> files, List<Stop> path) {
        var group = new LinkedHashMap<String, List<File>>();
        for (Stop stop : path) group.put(stop.region, files.get(stop.region));
        OfflineMap map = StateMapKt.openRegionMaps(group);
        try {
            require(map.getRegions().keySet().equals(group.keySet()), "Region mismatch");
            System.out.printf("%s — one combined store, zoom 13%n", group.keySet());
            Set<Tile> visited = new HashSet<>();
            int samples = 0;
            Stop previous = null;
            for (Stop stop : path) {
                if (previous != null) {
                    // Interpolate at intervals of at most 0.01 degrees along either axis.
                    double dy = stop.lat - previous.lat, dx = stop.lon - previous.lon;
                    int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) * 100);
                    for (int i = 1; i < steps; i++) {
                        double lat = previous.lat + dy * i / steps, lon = previous.lon + dx * i / steps;
                        read(map, lat, lon);
                        visited.add(tile(lat, lon));
                        samples++;
                    }
                }
                require(map.getRegions().get(stop.region).contains(stop.lat, stop.lon), "Wrong region");
                var result = read(map, stop.lat, stop.lon);
                visited.add(tile(stop.lat, stop.lon));
                samples++;
                boolean found = result.pois.stream().flatMap(p -> p.tags.stream())
                        .anyMatch(tag -> tag.key.equals("name") && stop.name.equals(tag.value));
                require(found, "Missing expected labeled POI " + stop.name);
                System.out.printf(Locale.ROOT, "  %s  %s (%.6f, %.6f)  labeled POI found, %d ways%n",
                        stop.region, stop.name, stop.lat, stop.lon, result.ways.size());
                previous = stop;
            }
            System.out.printf("  PASS: %d covered samples, %d distinct tiles, all nonempty%n",
                    samples, visited.size());
        } finally {
            map.getData().close();
        }
    }

    public static void main(String[] args) {
        var codes = List.of("OH", "WV", "PA", "CA", "NV");
        require(args.length == codes.size(), "Supply OH WV PA CA NV .map files in that order");
        var files = new LinkedHashMap<String, List<File>>();
        for (int i = 0; i < codes.size(); i++) files.put(codes.get(i), List.of(new File(args[i])));
        traverse(files, List.of(
            new Stop("OH", "Saint Clairsville", 40.0806266, -80.9000916),
            new Stop("OH", "Bridgeport", 40.0697947, -80.7400827),
            new Stop("WV", "Wheeling", 40.0639616, -80.7209149),
            new Stop("WV", "Triadelphia", 40.0525734, -80.6284097),
            new Stop("WV", "Valley Grove", 40.0875732, -80.5703508),
            new Stop("PA", "West Alexander", 40.1050733, -80.5078472),
            new Stop("PA", "Claysville", 40.1178504, -80.4103439),
            new Stop("PA", "Washington", 40.1709768, -80.2454528)));
        traverse(files, List.of(
            new Stop("CA", "Meyers", 38.8560185, -120.01296),
            new Stop("CA", "South Lake Tahoe", 38.9319293, -119.9780188),
            new Stop("NV", "Stateline", 38.9630669, -119.939946),
            new Stop("NV", "Zephyr Cove", 39.0060103, -119.947238),
            new Stop("NV", "Carson City", 39.1663259, -119.7670374)));
        var all = StateMapKt.openRegionMaps(files);
        try {
            require(all.getData().boundingBox().contains(40, -100), "Expected gap inside global bounds");
            require(!all.covers(40, -100), "Gap reported as covered");
            System.out.println("PASS: 40, -100 is inside the five-region envelope but outside covered regions");
        } finally {
            all.getData().close();
        }
    }
}
