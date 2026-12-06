package ai.unplugged.posa

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.reader.MapFile

class PennsylvaniaMapTest {
    @Test
    fun bundledMapContainsNamedFeaturesAcrossPennsylvania() {
        val map = MapFile(File("build/generated/assets/map/maps/pennsylvania.map"))
        try {
            val landmarks = listOf(
                Triple("Ohiopyle State Park", 39.8681, -79.4948),
                Triple("Point State Park", 40.4417, -80.0051),
                Triple("Capitol Park", 40.2642, -76.8839),
                Triple("Perry Square Park", 42.1291, -80.0852),
                Triple("Philadelphia City Hall", 39.9526, -75.1636),
            )
            for ((name, latitude, longitude) in landmarks) {
                assertNamedFeature(map, name, latitude, longitude, 15)
            }
        } finally {
            map.close()
        }
    }

    @Test
    fun downloadedMapContainsFortPittMuseumAtTheIndexedLocation() {
        val map = MapFile(File("../tools/map-packs/pittsburgh/pittsburgh.map"))
        try {
            assertNamedFeature(map, "Fort Pitt Museum", 40.4406794265674, -80.0096556121334, 16)
        } finally {
            map.close()
        }
    }

    private fun assertNamedFeature(map: MapFile, name: String, latitude: Double, longitude: Double, zoom: Byte) {
        assertTrue("Map does not cover $name", map.boundingBox().contains(latitude, longitude))
        val tile = Tile(
            MercatorProjection.longitudeToTileX(longitude, zoom),
            MercatorProjection.latitudeToTileY(latitude, zoom),
            zoom, 256,
        )
        val data = map.readMapData(tile)
        val tags = data.ways.flatMap { it.tags } + data.pois.flatMap { it.tags }
        assertTrue("Missing $name at $latitude, $longitude", tags.any { it.key == "name" && it.value == name })
    }
}
