package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapPoiRankingTest {
    private fun tags(name: String) = "name=$name\rnormalized_name=${name.lowercase()}"

    @Test
    fun deduplicatesOnlyCoincidentNamesAcrossPacksBeforeLimiting() {
        val ranking = MapPoiRanking("library", MapSearchOrigin(40.0, -80.0), null)
        repeat(60) { i -> ranking.add("A", tags("Library $i"), 40.0, -79.9 + i * 0.01) }
        ranking.add("C", tags("Library annex"), 40.01, -80.0)
        ranking.add("B", tags("Library annex"), 40.01, -80.0)
        ranking.add("B", tags("Library annex"), 40.02, -80.0)
        ranking.add("A", tags("Library shop"), 40.02, -80.0)
        ranking.add("A", tags("Diner") + "\rdescription=library", 40.0, -80.0)
        val matches = ranking.results()
        assertEquals(30, matches.size)
        assertEquals(2, matches.count { it.name == "Library annex" })
        assertEquals("Library shop", matches[2].name)
        assertEquals("Library 0", matches[3].name)
        assertEquals(setOf("A", "B", "C"), matches.map { it.areaCode }.toSet())
        assertTrue(matches.zipWithNext().all { (a, b) -> a.distanceMiles!! <= b.distanceMiles!! })
    }

    @Test
    fun allDistancesWithoutAnOriginUsesNameRelevance() {
        val ranking = MapPoiRanking("camp", null, null)
        ranking.add("A", tags("A camp"), 47.0, 10.0)
        ranking.add("B", tags("Campsite"), 47.0, 11.0)
        ranking.add("C", tags("Camp"), 47.0, 12.0)
        val matches = ranking.results()
        assertEquals(listOf("Camp", "Campsite", "A camp"), matches.map { it.name })
        assertTrue(matches.all { it.distanceMiles == null })
    }

    @Test
    fun appliesCircularDistanceAfterTheBoundingBoxForEveryRadius() {
        val origin = MapSearchOrigin(0.0, 0.0)
        assertEquals(69.09, origin.milesTo(0.0, 1.0), 0.01)
        assertEquals(listOf(5, 20, 50, 100, 500), MapPoiSearchService.radiiMiles)
        for (miles in MapPoiSearchService.radiiMiles) {
            val box = origin.windows(miles).single()
            val ranking = MapPoiRanking("park", origin, miles)
            ranking.add("A", tags("Near park"), box.north * 0.999, 0.0)
            ranking.add("B", tags("Far park"), box.north * 0.9, box.east * 0.9)
            assertEquals("Near park", ranking.results().single().name)
        }
    }

    @Test
    fun separatesWindowsAtTheDateLineAndSkipsDistantIndexes() {
        val origin = MapSearchOrigin(52.0, 179.99)
        val windows = origin.windows(5)
        assertEquals(2, windows.size)
        assertEquals(1, windows.mapNotNull(PoiBounds(51.0, -180.0, 53.0, -170.0)::intersect).size)
        assertTrue(origin.milesTo(52.0, -179.99) < 1)
        assertNull(windows.first().intersect(PoiBounds(45.0, -94.0, 50.0, -90.0)))
        val polar = MapSearchOrigin(89.99, 120.0).windows(5).single()
        assertEquals(-180.0, polar.west, 0.0)
        assertEquals(180.0, polar.east, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aRadiusCannotUseAnInventedOrigin() {
        MapPoiSearchService.search(emptyList(), "bridge", null, 20)
    }
}
