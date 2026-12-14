package ai.unplugged.posa

import android.graphics.Color
import android.graphics.Paint
import android.util.DisplayMetrics
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer

internal class WaypointLayer(
    metrics: DisplayMetrics,
    private val maxZoom: Int = 20,
    private val onSelect: (LatLong) -> Boolean,
) : Layer() {
    @Volatile var waypoints = emptyList<Waypoint>()
    private val radius = 5f * metrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(22, 56, 41)
        textSize = 15f * metrics.scaledDensity
        isFakeBoldText = true
    }
    private val halo = Paint(ink).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f * metrics.density
        strokeJoin = Paint.Join.ROUND
    }

    override fun draw(bounds: BoundingBox, zoom: Byte, canvas: Canvas, topLeft: Point, rotation: Rotation) {
        if (zoom > maxZoom) return
        val mapSize = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        val target = AndroidGraphicFactory.getCanvas(canvas)
        for (waypoint in waypoints.asReversed()) {
            if (!bounds.contains(waypoint.point)) continue
            val anchor = MercatorProjection.getPixelRelative(waypoint.point, mapSize, topLeft)
            val x = anchor.x.toFloat()
            val y = anchor.y.toFloat()
            target.drawCircle(x, y, radius, halo)
            target.drawCircle(x, y, radius, ink)
            val labelX = x + radius * 2
            val labelY = y - (ink.ascent() + ink.descent()) / 2
            target.drawText(waypoint.name, labelX, labelY, halo)
            target.drawText(waypoint.name, labelX, labelY, ink)
        }
    }

    override fun onTap(point: LatLong, layerXY: Point?, tapXY: Point): Boolean = onSelect(point)
}
