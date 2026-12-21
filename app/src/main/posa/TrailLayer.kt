package ai.unplugged.posa

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import org.mapsforge.core.graphics.Canvas
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Point
import org.mapsforge.core.model.Rotation
import org.mapsforge.core.util.MercatorProjection
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.layer.Layer

internal class TrailLayer(private val density: Float, private val start: String) : Layer() {
    @Volatile var points = emptyList<TrailPoint>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(154, 24, 106)
    }
    private val halo = Paint(line).apply {
        color = Color.WHITE
        strokeWidth = 7 * density
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15 * density
        isFakeBoldText = true
        color = line.color
    }
    private val outline = Paint(label).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * density
        color = Color.WHITE
    }

    override fun draw(bounds: BoundingBox, zoom: Byte, canvas: Canvas, topLeft: Point, rotation: Rotation) {
        val trail = points
        if (trail.isEmpty()) return
        val size = MercatorProjection.getMapSize(zoom, displayModel.tileSize)
        val target = AndroidGraphicFactory.getCanvas(canvas)
        fun project(p: TrailPoint) = MercatorProjection.getPixelRelative(p.position, size, topLeft)
        val path = Path()
        val breaks = mutableListOf<Point>()
        val origin = project(trail.first())
        var previous = origin
        path.moveTo(origin.x.toFloat(), origin.y.toFloat())
        for (i in 1 until trail.size) {
            val next = project(trail[i])
            if (trail[i].gapBefore) {
                breaks.add(previous)
                breaks.add(next)
                path.moveTo(next.x.toFloat(), next.y.toFloat())
            } else path.lineTo(next.x.toFloat(), next.y.toFloat())
            previous = next
        }
        target.drawPath(path, halo)
        target.drawPath(path, line)
        for (point in breaks) {
            val x = point.x.toFloat()
            val y = point.y.toFloat()
            target.drawCircle(x, y, 5 * density, halo)
            target.drawCircle(x, y, 5 * density, line)
        }
        val x = origin.x.toFloat()
        val y = origin.y.toFloat()
        target.drawCircle(x, y, 12 * density, halo)
        target.drawCircle(x, y, 12 * density, line)
        target.drawText(start, x + 17 * density, y - 9 * density, outline)
        target.drawText(start, x + 17 * density, y - 9 * density, label)
    }
}
