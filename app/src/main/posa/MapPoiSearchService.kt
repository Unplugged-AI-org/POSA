package ai.unplugged.posa

import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import java.io.File
import java.text.Normalizer
import java.util.Locale

object MapPoiSearchService {
    const val RESULT_LIMIT = 30
    val radiiMiles = listOf(5, 20, 50, 100, 500)
    private val combiningMarks = Regex("\\p{M}+")

    internal fun normalizedQuery(query: String): String {
        val trimmed = query.trim()
        if (trimmed.length !in 1..128 || trimmed.any { it.isISOControl() }) return ""
        return Normalizer.normalize(trimmed, Normalizer.Form.NFD)
            .replace(combiningMarks, "").lowercase(Locale.ROOT)
    }

    internal fun displayName(tags: String): String? = tag(tags, "name=")?.takeIf { it.isNotBlank() }

    // Without an origin, every file uses the same name-first ordering as the
    // global merge. A file's 31st distinct match cannot make the global top 30.
    internal val searchSql = """
        WITH candidates AS (
            SELECT id, data, char(13) || data || char(13) AS tags
            FROM poi_data WHERE instr(data, ?5) > 0
        ), tails AS (
            SELECT id, data, substr(tags, instr(tags, char(13) || 'normalized_name=')
                                         + length(char(13) || 'normalized_name=')) AS tail
            FROM candidates WHERE instr(tags, char(13) || 'normalized_name=') > 0
            LIMIT -1
        ), places AS (
            SELECT id, data, substr(tail, 1, instr(tail, char(13)) - 1) AS place_name FROM tails
            LIMIT -1
        )
        SELECT data, lat, lon FROM places p CROSS JOIN poi_index i ON i.id = p.id
        WHERE instr(place_name, ?5) > 0 AND instr(char(13) || data, char(13) || 'name=') > 0
          AND i.lat BETWEEN ?1 AND ?2 AND i.lon BETWEEN ?3 AND ?4
        GROUP BY place_name, lat, lon
        ORDER BY (place_name = ?5) DESC, (instr(place_name, ?5) = 1) DESC,
                 place_name, lat, lon
        LIMIT $RESULT_LIMIT
    """.trimIndent()

    // Keyset pagination bounds Android's cursor memory and avoids re-scanning
    // earlier pages. A page boundary is never a distance or result cutoff.
    internal const val PAGE_SIZE = 1024
    internal fun distanceSql(bounded: Boolean): String {
        // For a small search window, scan compact coordinates in ID order and
        // read names only inside the box. Otherwise match names in file order.
        val first = if (bounded) "i" else "p"
        val tables = if (bounded) "poi_index i NOT INDEXED CROSS JOIN poi_data p"
            else "poi_data p CROSS JOIN poi_index i"
        return """
            SELECT p.data, i.lat, i.lon, i.id FROM $tables ON p.id = i.id
            WHERE $first.id > ?6 AND instr(p.data, ?5) > 0
              AND i.lat BETWEEN CAST(?1 AS REAL) AND CAST(?2 AS REAL)
              AND i.lon BETWEEN CAST(?3 AS REAL) AND CAST(?4 AS REAL)
            ORDER BY $first.id LIMIT $PAGE_SIZE
        """.trimIndent()
    }

    fun search(file: File, query: String, cancellation: CancellationSignal? = null): List<MapPoiResult> =
        search(listOf(MapPoiArea(null, file)), query, null, null, cancellation)

    fun search(
        areas: List<MapPoiArea>,
        query: String,
        origin: MapSearchOrigin?,
        radiusMiles: Int?,
        cancellation: CancellationSignal? = null,
    ): List<MapPoiResult> {
        require(radiusMiles == null || (origin != null && radiusMiles in radiiMiles))
        val term = normalizedQuery(query)
        if (term.isEmpty()) return emptyList()
        val windows = radiusMiles?.let { requireNotNull(origin).windows(it) }
        val ranking = MapPoiRanking(term, origin, radiusMiles)
        val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        for (area in areas) {
            cancellation?.throwIfCanceled()
            SQLiteDatabase.openDatabase(area.file.path, null, flags).use { db ->
                val bounds = db.readBounds(cancellation)
                val boxes = windows?.mapNotNull(bounds::intersect) ?: listOf(bounds)
                for (box in boxes) {
                    val sql = if (origin == null) searchSql else distanceSql(box != bounds)
                    val args = mutableListOf(box.south.toString(), box.north.toString(),
                        box.west.toString(), box.east.toString(), term)
                    if (origin != null) args.add(Long.MIN_VALUE.toString())
                    var count: Int
                    do {
                        count = 0
                        db.rawQuery(sql, args.toTypedArray(), cancellation).use { cursor ->
                            while (cursor.moveToNext()) {
                                cancellation?.throwIfCanceled()
                                ranking.add(area.code, cursor.getString(0), cursor.getDouble(1), cursor.getDouble(2))
                                if (++count == PAGE_SIZE) args[5] = cursor.getLong(3).toString()
                            }
                        }
                    } while (count == PAGE_SIZE)
                }
            }
        }
        return ranking.results()
    }

    private fun SQLiteDatabase.readBounds(cancellation: CancellationSignal?): PoiBounds {
        val values = rawQuery("SELECT value FROM metadata WHERE name='bounds'", null, cancellation).use { cursor ->
            require(cursor.moveToFirst()) { "Missing map search bounds" }
            cursor.getString(0).split(',').map { it.toDouble() }
        }
        require(values.size == 4) { "Invalid map search bounds" }
        return PoiBounds(values[0], values[1], values[2], values[3])
    }
}
