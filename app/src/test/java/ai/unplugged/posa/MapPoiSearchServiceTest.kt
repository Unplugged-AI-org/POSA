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
        verifySql(
            check, "../tools/map-packs/pittsburgh/pittsburgh.poi",
            MapPoiSearchService.normalizedQuery(" FORT PITT MUSEUM "), MapPoiSearchService.normalizedQuery("TÄKŌ"),
        )
    }

    @Test
    fun ranksStatewideMatchesBeforeLimitingAndIgnoresOtherTags() {
        verifySql("""
            import sqlite3, sys
            db = sqlite3.connect(':memory:')
            db.executescript('''
                CREATE TABLE poi_data (id INTEGER PRIMARY KEY, data TEXT);
                CREATE TABLE poi_index (id INTEGER PRIMARY KEY, lat REAL, lon REAL);
                CREATE INDEX poi_index_idx_lon ON poi_index (lon);
                CREATE INDEX poi_index_idx_lat ON poi_index (lat);
            ''')
            def place(i, name, lat, lon, extra=''):
                tags = 'name=' + name + '\rnormalized_name=' + name.lower() + extra
                db.execute('INSERT INTO poi_data VALUES (?, ?)', (i, tags))
                db.execute('INSERT INTO poi_index VALUES (?, ?, ?)', (i, lat, lon))
            for i in range(100):
                place(i, 'East Dover ' + str(i), 39.1, -75.5)
            place(100, 'Dover Public Library', 39.15892, -75.52269)
            place(101, 'Dover', 39.16, -75.52)
            place(102, 'Dover', 40.1, -75.52)
            place(103, 'Museum', 39.15, -75.51, '\raddr:city=dover\rdescription=public library')
            sql = sys.stdin.read()
            def search(query):
                return db.execute(sql, ('38.39', '39.84', '-75.79', '-74.95', query)).fetchall()
            rows = search('dover')
            assert len(rows) == 30 and rows[0][1:] == (39.16, -75.52)
            assert rows[1][1:] == (39.15892, -75.52269)
            assert search('public library') == [rows[1]]
        """.trimIndent())
    }

    @Test
    fun distancePagesKeepCandidatesBeyondTheFirstPageForEitherQueryPlan() {
        val check = """
            import sqlite3, sys
            db = sqlite3.connect(':memory:')
            db.executescript('''
                CREATE TABLE poi_data (id INTEGER PRIMARY KEY, data TEXT);
                CREATE TABLE poi_index (id INTEGER PRIMARY KEY, lat REAL, lon REAL);
                CREATE INDEX poi_index_idx_lat ON poi_index (lat);
                CREATE INDEX poi_index_idx_lon ON poi_index (lon);
            ''')
            page_size = int(sys.argv[1])
            for i in range(page_size + 3):
                db.execute('INSERT INTO poi_data VALUES (?, ?)', (i, 'name=Park\rnormalized_name=park'))
                db.execute('INSERT INTO poi_index VALUES (?, ?, ?)',
                           (i, 40.01 if i >= page_size else 40.1, -80.0 if i != page_size + 2 else -70.0))
            args = ['39', '41', '-81', '-79', 'park']
            for sql in sys.stdin.read().split(';'):
                first = db.execute(sql, [*args, '-1']).fetchall()
                assert len(first) == page_size
                second = db.execute(sql, [*args, str(first[-1][3])]).fetchall()
                assert [r[3] for r in second] == [page_size, page_size + 1]
                assert all(r[1] < first[0][1] for r in second)
        """.trimIndent()
        val sql = listOf(false, true).joinToString(";") { MapPoiSearchService.distanceSql(it) }
        verifySql(check, MapPoiSearchService.PAGE_SIZE.toString(), sql = sql)
    }

    // Android's SQLite APIs are stubs in a local JVM test. Exercise the same
    // bound SQL with Python's SQLite, already used by the project build.
    private fun verifySql(check: String, vararg arguments: String, sql: String = MapPoiSearchService.searchSql) {
        val process = ProcessBuilder("python3", "-c", check, *arguments).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write(sql) }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(output, 0, process.waitFor())
    }
}
