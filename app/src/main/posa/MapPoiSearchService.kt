package ai.unplugged.posa

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.text.Normalizer
import java.util.Locale

data class MapPoiResult(val name: String, val latitude: Double, val longitude: Double)

object MapPoiSearchService {
    private val combiningMarks = Regex("\\p{M}+")

    internal fun normalizedQuery(query: String): String {
        val trimmed = query.trim()
        if (trimmed.length !in 1..128 || trimmed.any { it.isISOControl() }) return ""
        return Normalizer.normalize(trimmed, Normalizer.Form.NFD)
            .replace(combiningMarks, "").lowercase(Locale.ROOT)
    }

    internal fun displayName(tags: String): String? = tags.lineSequence()
        .firstOrNull { it.startsWith("name=") }
        ?.removePrefix("name=")?.takeIf { it.isNotBlank() }

    // Mapsforge v3 separates tags with CR; normalized_name contains the folded place name.
    internal val searchSql = """
        WITH candidates AS (
            SELECT d.id, d.data, i.lat, i.lon, char(13) || d.data || char(13) AS tags
            FROM poi_index i JOIN poi_data d ON i.id = d.id
            WHERE i.lat BETWEEN ?1 AND ?2 AND i.lon BETWEEN ?3 AND ?4
        ), tails AS (
            SELECT *, substr(tags, instr(tags, char(13) || 'normalized_name=')
                                  + length(char(13) || 'normalized_name=')) AS tail
            FROM candidates WHERE instr(tags, char(13) || 'normalized_name=') > 0
        ), places AS (
            SELECT *, substr(tail, 1, instr(tail, char(13)) - 1) AS place_name FROM tails
        )
        SELECT data, lat, lon FROM places WHERE instr(place_name, ?5) > 0
        ORDER BY (place_name = ?5) DESC, (instr(place_name, ?5) = 1) DESC,
                 place_name, lat, lon, id
        LIMIT 30
    """.trimIndent()

    fun search(file: File, query: String): List<MapPoiResult> {
        val term = normalizedQuery(query)
        if (term.isEmpty()) return emptyList()
        val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        SQLiteDatabase.openDatabase(file.path, null, flags).use { db ->
            val bounds = db.rawQuery("SELECT value FROM metadata WHERE name='bounds'", null).use { cursor ->
                require(cursor.moveToFirst()) { "Missing map search bounds" }
                cursor.getString(0).split(',').map { it.toDouble() }
            }
            require(bounds.size == 4) { "Invalid map search bounds" }
            val (south, west, north, east) = bounds
            require(south in -90.0..north && north <= 90 && west in -180.0..east && east <= 180) {
                "Invalid map search bounds"
            }
            val args = arrayOf(south.toString(), north.toString(), west.toString(), east.toString(), term)
            return db.rawQuery(searchSql, args).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val name = displayName(cursor.getString(0)) ?: continue
                        add(MapPoiResult(name, cursor.getDouble(1), cursor.getDouble(2)))
                    }
                }
            }
        }
    }
}
