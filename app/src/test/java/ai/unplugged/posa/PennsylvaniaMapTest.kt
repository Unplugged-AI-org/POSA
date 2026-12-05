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
            val zoom: Byte = 15
            for ((name, latitude, longitude) in landmarks) {
                val tile = Tile(
                    MercatorProjection.longitudeToTileX(longitude, zoom),
                    MercatorProjection.latitudeToTileY(latitude, zoom),
                    zoom, 256,
                )
                val data = map.readMapData(tile)
                val tags = data.ways.flatMap { it.tags } + data.pois.flatMap { it.tags }
                assertTrue("Missing $name at $latitude, $longitude", tags.any { it.key == "name" && it.value == name })
            }
        } finally {
            map.close()
        }
    }
}
