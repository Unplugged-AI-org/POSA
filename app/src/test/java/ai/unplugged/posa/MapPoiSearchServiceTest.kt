package ai.unplugged.posa

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapPoiSearchServiceTest {
    @Test
    fun foldsQueryCaseAndAccentsAndIgnoresBlankOrOversizedInput() {
        assertEquals("tako", MapPoiSearchService.normalizedQuery("  TÄKŌ "))
        assertEquals("", MapPoiSearchService.normalizedQuery(" "))
        assertEquals("", MapPoiSearchService.normalizedQuery("a".repeat(129)))
        assertEquals(emptyList<MapPoiResult>(), MapPoiSearchService.search(File("missing.poi"), " "))
    }

    @Test
    fun displaysOnlyTheOriginalNameTag() {
        assertEquals("Täkō", MapPoiSearchService.displayName("alt_name=other\rname=Täkō\rnormalized_name=tako"))
        assertEquals("A=B", MapPoiSearchService.displayName("name=A=B"))
        assertNull(MapPoiSearchService.displayName("normalized_name=tako"))
        assertNull(MapPoiSearchService.displayName("name=  "))
    }

    @Test
    fun searchesThePublishedIndexWithTheProductionSql() {
        // Android's SQLite APIs are stubs in a local JVM test. Exercise the same
        // bound SQL with Python's SQLite, already used by the project build.
        val check = """
            import sqlite3, sys
            from pathlib import Path
            db = sqlite3.connect(Path(sys.argv[1]).resolve().as_uri() + '?mode=ro', uri=True)
            south, west, north, east = db.execute(
                "SELECT value FROM metadata WHERE name='bounds'"
            ).fetchone()[0].split(',')
            bounds = [south, north, west, east]
            sql = sys.stdin.read()
            def search(query, area=bounds):
                rows = db.execute(sql, [*area, query])
                return [(dict(tag.split('=', 1) for tag in data.split('\r'))['name'], lat, lon)
                        for data, lat, lon in rows]
            name, lat, lon = search(sys.argv[2])[0]
            assert name == 'Fort Pitt Museum', name
            assert abs(lat - 40.4406794265674) < 1e-8 and abs(lon + 80.0096556121334) < 1e-8
            assert any(name == 'Fort Pitt Museum' for name, _, _ in search('itt muse'))
            assert search('point state park')[0][0] == 'Point State Park'
            assert search(sys.argv[3])[0][0] == 'Täkō'
            assert len(search('a')) == 30
            assert not search(sys.argv[2], ['40.44', '40.45', '-79.997', '-79.992'])
            assert not search("%' OR 1=1 --")
            assert not search('%')
        """.trimIndent()
        val process = ProcessBuilder(
            "python3", "-c", check, "../tools/map-packs/pittsburgh/pittsburgh.poi",
            MapPoiSearchService.normalizedQuery(" FORT PITT MUSEUM "), MapPoiSearchService.normalizedQuery("TÄKŌ"),
        ).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write(MapPoiSearchService.searchSql) }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }
}
