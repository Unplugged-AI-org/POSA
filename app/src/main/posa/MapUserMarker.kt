package ai.unplugged.posa

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer

internal class MapUserMarker(private val density: Float) : Layer() {
    private data class Position(val point: LatLong, val heading: Int?)
    @Volatile private var position: Position? = null
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(21, 101, 192) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val outline = Paint(white).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeJoin = Paint.Join.ROUND
    }
    private val pointer = Path().apply {
        moveTo(0f, -22f)
        lineTo(7f, -6f)
        lineTo(0f, -8f)
        lineTo(-7f, -6f)
        close()
    }

    fun show(point: LatLong?, heading: Int?) {
        val next = point?.let { Position(it, heading) }
        if (position == next) return
        position = next
        requestRedraw()
    }

    override fun draw(bounds: BoundingBox, zoom: Byte, canvas: Canvas, topLeft: Point, rotation: Rotation) {
        val current = position ?: return
        if (!bounds.contains(current.point)) return
        val mapSize = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        val anchor = MercatorProjection.getPixelRelative(current.point, mapSize, topLeft)
        val target = AndroidGraphicFactory.getCanvas(canvas)
        val save = target.save()
        target.translate(anchor.x.toFloat(), anchor.y.toFloat())
        target.scale(density, density)
        current.heading?.let {
            target.rotate(it.toFloat())
            target.drawPath(pointer, outline)
            target.drawPath(pointer, blue)
        }
        target.drawCircle(0f, 0f, 8.5f, white)
        target.drawCircle(0f, 0f, 6.5f, blue)
        target.restoreToCount(save)
    }
}
