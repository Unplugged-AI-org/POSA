package ai.unplugged.posa

import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Dimension
import org.mapsforge.core.model.MapPosition
import org.mapsforge.core.util.LatLongUtils
import org.mapsforge.map.datastore.MapDataStore
import org.mapsforge.map.datastore.MultiMapDataStore
import org.mapsforge.map.reader.MapFile
import java.io.File

internal class OfflineMap(val data: MapDataStore, val regions: Map<String, BoundingBox>) {
    // The camera can pan between distant maps. A fix in the gap is outside coverage.
    fun covers(latitude: Double, longitude: Double) = regions.values.any { it.contains(latitude, longitude) }
}

/** Keep each region's bounds for focusing, but render all files together, including split packs. */
internal fun openRegionMaps(files: Map<String, List<File>>): OfflineMap {
    require(files.isNotEmpty() && files.values.all { it.isNotEmpty() })
    if (files.size == 1 && files.values.single().size == 1) {
        val map = MapFile(files.values.single().single())
        return OfflineMap(map, mapOf(files.keys.single() to map.boundingBox()))
    }
    val combined = MultiMapDataStore(MultiMapDataStore.DataPolicy.DEDUPLICATE)
    try {
        val bounds = files.mapValues { (_, parts) ->
            parts.map { file ->
                val map = MapFile(file)
                combined.addMapDataStore(map, false, false)
                map.boundingBox()
            }.reduce(BoundingBox::extendBoundingBox)
        }
        return OfflineMap(combined, bounds)
    } catch (error: Exception) {
        combined.close()
        throw error
    }
}

internal fun stateViewport(
    code: String?, bounds: BoundingBox, width: Int, height: Int, tileSize: Int,
): MapPosition {
    // Hawaii's file spans the distant northwestern islands. Start on the main islands
    // and leave the full extent available for panning.
    val region = if (code == "HI") BoundingBox(18.8, -160.3, 22.3, -154.7) else bounds
    val zoom = LatLongUtils.zoomForBounds(Dimension(width, height), region, tileSize)
    return MapPosition(region.centerPoint, zoom.coerceIn(1, 16))
}
