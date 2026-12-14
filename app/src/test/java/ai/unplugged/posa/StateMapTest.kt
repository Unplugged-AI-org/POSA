package ai.unplugged.posa

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Tile
import org.mapsforge.core.util.MercatorProjection

class StateMapTest {
    @Test
    fun aStateOpensAtRegionalScaleAndSmallerRegionsOpenCloser() {
        val de = BoundingBox(38.35, -75.89, 39.94, -74.88)
        val ak = BoundingBox(49.71, -180.0, 73.09, -129.7)
        val hi = BoundingBox(15.82, -179.70, 29.12, -142.55)
        val small = stateViewport("DE", de, 1080, 1430, 512)
        val large = stateViewport("AK", ak, 1080, 1430, 512)
        val islands = stateViewport("HI", hi, 1080, 1430, 512)
        assertEquals(de.centerPoint, small.latLong)
        assertEquals(ak.centerPoint, large.latLong)
        assertTrue(small.zoomLevel in 8..11 && large.zoomLevel in 3..6)
        assertTrue(islands.latLong.longitude in -159.0..-156.0)
        assertTrue(islands.zoomLevel > large.zoomLevel)
    }

    @Test
    fun aSecondMapExtendsTheFirstFilesCoverage() {
        val city = File("../tools/map-packs/pittsburgh/pittsburgh.map")
        val state = File("build/generated/assets/map/maps/pennsylvania.map")
        val combined = openRegionMaps(mapOf("city" to listOf(city), "state" to listOf(state)))
        val data = combined.data
        try {
            assertFalse(combined.regions.getValue("city").contains(39.9526, -75.1636))
            assertTrue(combined.covers(39.9526, -75.1636))
            assertFalse(combined.covers(0.0, 0.0))
            val zoom: Byte = 15
            val tile = Tile(
                MercatorProjection.longitudeToTileX(-75.1636, zoom),
                MercatorProjection.latitudeToTileY(39.9526, zoom),
                zoom, 256,
            )
            assertTrue(data.boundingBox().contains(39.9526, -75.1636))
            val result = data.readMapData(tile)
            val tags = result.ways.flatMap { it.tags } + result.pois.flatMap { it.tags }
            assertTrue(tags.any { it.key == "name" && it.value == "Philadelphia City Hall" })
        } finally {
            data.close()
        }
    }

    @Test
    fun cameraCanCrossAnAdjacentBoundaryButDoesNotFollowFixesInAGap() {
        val regions = mapOf(
            "west" to BoundingBox(40.0, -83.0, 42.0, -81.0),
            "east" to BoundingBox(40.0, -81.0, 42.0, -79.0),
            "distant" to BoundingBox(40.0, -76.0, 42.0, -75.0),
        )
        val map = OfflineMap(org.mapsforge.map.datastore.MultiMapDataStore(), regions)
        for (lon in listOf(-81.001, -81.0, -80.999, -75.5)) assertTrue(map.covers(41.0, lon))
        assertFalse(map.covers(41.0, -77.0))
    }
}
