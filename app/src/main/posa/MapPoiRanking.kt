package ai.unplugged.posa

import java.io.File
import java.util.TreeSet
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class MapPoiArea(val code: String?, val file: File)

data class MapPoiResult(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val areaCode: String? = null,
    val distanceMiles: Double? = null,
)

private const val EARTH_RADIUS_MILES = 3958.7613

data class MapSearchOrigin(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }

    private val cosLatitude = cos(Math.toRadians(latitude))

    internal fun milesTo(lat: Double, lon: Double): Double {
        val dy = sin(Math.toRadians(lat - latitude) / 2)
        val dx = sin(Math.toRadians(lon - longitude) / 2)
        val a = dy * dy + cosLatitude * cos(Math.toRadians(lat)) * dx * dx
        return 2 * EARTH_RADIUS_MILES * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    // These boxes are only a prefilter. Keep all points in the spherical cap,
    // including the portion across the date line, then check exact distances.
    internal fun windows(miles: Int): List<PoiBounds> {
        val angle = miles / EARTH_RADIUS_MILES
        val south = (latitude - Math.toDegrees(angle)).coerceAtLeast(-90.0)
        val north = (latitude + Math.toDegrees(angle)).coerceAtMost(90.0)
        fun box(west: Double, east: Double) = PoiBounds(south, west, north, east)
        if (south <= -90.0 || north >= 90.0) return listOf(box(-180.0, 180.0))
        val span = Math.toDegrees(asin((sin(angle) / cosLatitude).coerceAtMost(1.0)))
        val west = longitude - span
        val east = longitude + span
        return when {
            west < -180.0 -> listOf(box(-180.0, east), box(west + 360.0, 180.0))
            east > 180.0 -> listOf(box(west, 180.0), box(-180.0, east - 360.0))
            else -> listOf(box(west, east))
        }
    }
}

internal data class PoiBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
    init {
        require(south in -90.0..north && north <= 90.0 && west in -180.0..east && east <= 180.0)
    }

    fun intersect(other: PoiBounds): PoiBounds? {
        val s = maxOf(south, other.south)
        val w = maxOf(west, other.west)
        val n = minOf(north, other.north)
        val e = minOf(east, other.east)
        return if (s <= n && w <= e) PoiBounds(s, w, n, e) else null
    }
}

/** One bounded ranking across all files. A repeated name at the same point in
 * overlapping packs compares equal. Separate branches with that name survive. */
internal class MapPoiRanking(
    private val term: String,
    private val origin: MapSearchOrigin?,
    private val radiusMiles: Int?,
) {
    private data class Match(val result: MapPoiResult, val normalized: String, val relevance: Int)
    private val best = TreeSet(compareBy<Match>(
        { it.result.distanceMiles }, { it.relevance }, { it.normalized },
        { it.result.latitude }, { it.result.longitude },
    ))

    fun add(code: String?, tags: String, lat: Double, lon: Double) {
        val distance = origin?.milesTo(lat, lon)
        if (distance != null) {
            if (radiusMiles != null && distance > radiusMiles) return
            if (best.size == MapPoiSearchService.RESULT_LIMIT && distance > best.last().result.distanceMiles!!) return
        }
        val normalized = tag(tags, "normalized_name=") ?: return
        val relevance = when (normalized.indexOf(term)) {
            -1 -> return
            0 -> if (normalized == term) 0 else 1
            else -> 2
        }
        val name = MapPoiSearchService.displayName(tags) ?: return
        best.add(Match(MapPoiResult(name, lat, lon, code, distance), normalized, relevance))
        if (best.size > MapPoiSearchService.RESULT_LIMIT) best.pollLast()
    }

    fun results(): List<MapPoiResult> = best.map { it.result }

}

// Mapsforge v3 stores CR-delimited tags. Match only whole keys, e.g. not alt_name=.
internal fun tag(tags: String, key: String): String? {
    val start = if (tags.startsWith(key)) key.length else {
        val offset = tags.indexOf("\r$key")
        if (offset < 0) return null
        offset + 1 + key.length
    }
    val end = tags.indexOf('\r', start)
    return tags.substring(start, if (end == -1) tags.length else end)
}
