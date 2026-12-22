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
import kotlin.math.ceil

internal class MapUserMarker(private val density: Float) : Layer() {
    private data class Position(val point: LatLong, val heading: Int?, val accuracyMeters: Float?)
    @Volatile private var position: Position? = null
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 115, 232) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val accuracyFill = Paint(blue).apply { alpha = 0x22 }
    private val accuracyStroke = Paint(blue).apply {
        alpha = 0x88
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val conePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x552A6FF0 }
    private val cone = Path().apply {
        moveTo(0f, -20f)
        lineTo(-9f, -6f)
        lineTo(9f, -6f)
        close()
    }

    fun show(point: LatLong?, heading: Int?, accuracy: Float? = null) {
        val previous = position
        // Round outwards and allow half a metre of slack before shrinking.
        // A reading hovering around a whole metre won't pulse the outline.
        val radius = accuracy?.takeIf { it.isFinite() && it > 0f }?.let { meters ->
            previous?.accuracyMeters?.takeIf { it >= meters && it - meters < 1.5f } ?: ceil(meters)
        }
        val next = point?.let { Position(it, heading, radius) }
        if (previous == next) return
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
        // The circle is geographic. Project it at the current zoom before scaling the icon in dp.
        current.accuracyMeters?.let {
            val radius = MercatorProjection.metersToPixels(it, current.point.latitude, mapSize).toFloat()
            target.drawCircle(0f, 0f, radius, accuracyFill)
            target.drawCircle(0f, 0f, radius, accuracyStroke)
        }
        target.scale(density, density)
        current.heading?.let {
            target.rotate(it.toFloat())
            target.drawPath(cone, conePaint)
        }
        target.drawCircle(0f, 0f, 8f, white)
        target.drawCircle(0f, 0f, 6f, blue)
        target.restoreToCount(save)
    }
}
