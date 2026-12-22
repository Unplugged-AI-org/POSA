package ai.unplugged.posa

import android.app.AlertDialog
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.view.MapView

internal class MapTrail(
    private val activity: MapActivity,
    private val map: MapView,
    private val covers: (Double, Double) -> Boolean,
    resumeRetrace: Boolean,
    private val browse: () -> Unit,
    private val follow: () -> Unit,
) {
    private val store = TrailStore.get(activity)
    private val layer = TrailLayer(activity.resources.displayMetrics.density, activity.getString(R.string.trail_start))
    private val action = activity.findViewById<Button>(R.id.trail_action)
    private val status = activity.findViewById<TextView>(R.id.trail_status)
    private var unsubscribe: (() -> Unit)? = null
    private var unsubscribeTracking: (() -> Unit)? = null
    var retracing = resumeRetrace
        private set
    private var tracking = false
    private var fixTime: Long? = null
    private var dialog: AlertDialog? = null
    private val tick = Runnable { render() }

    init {
        map.addLayer(layer)
        action.setOnClickListener {
            when {
                retracing -> {
                    retracing = false
                    render()
                    if (tracking) message(R.string.trail_ended)
                }
                store.recorder != null -> {
                    store.stop()
                    if (store.points.isEmpty() && !store.busy) message(R.string.trail_empty)
                }
                store.points.isNotEmpty() || store.failed -> showSaved()
                else -> dialog = AlertDialog.Builder(activity)
                    .setTitle(R.string.trail_record)
                    .setMessage(R.string.trail_disclosure)
                    .setPositiveButton(R.string.trail_record) { _, _ ->
                        if (!MapTrackingService.recordTrail(activity)) message(R.string.trail_permission)
                    }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }
        }
    }

    fun start() {
        if (unsubscribe != null) return
        unsubscribe = store.observe(::render)
        unsubscribeTracking = MapTrackingService.observe {
            val timestamp = it.location?.elapsedRealtimeNanos
            if (tracking != it.active || fixTime != timestamp) {
                if (tracking && !it.active) retracing = false
                tracking = it.active
                fixTime = timestamp
                render()
            }
        }
    }

    fun stop() {
        unsubscribe?.invoke()
        unsubscribe = null
        unsubscribeTracking?.invoke()
        unsubscribeTracking = null
        status.removeCallbacks(tick)
        dialog?.dismiss()
        dialog = null
    }

    private fun message(id: Int) = Toast.makeText(activity, id, Toast.LENGTH_LONG).show()

    private fun duration(): String {
        val saved = store.durationMs
        val ms = saved ?: store.points.last().elapsedMs
        val time = DateUtils.formatElapsedTime(ms / 1000)
        return if (saved == null) activity.getString(R.string.trail_min_duration, time) else time
    }

    private fun distanceToStart(): String {
        val origin = store.points.first().position
        val fix = MapTrackingService.freshLocation(activity)
        if (fix == null || !fix.hasAccuracy() || fix.accuracy !in 0f..25f) {
            return activity.getString(when {
                tracking -> R.string.trail_need_fix
                retracing -> R.string.trail_need_tracking
                else -> R.string.trail_distance_off
            })
        }
        val meters = origin.sphericalDistance(LatLong(fix.latitude, fix.longitude))
        return activity.getString(R.string.trail_to_start, trailDistance(meters))
    }

    private fun showSaved() {
        val origin = store.points.firstOrNull()?.position
        val saved = AlertDialog.Builder(activity)
            .setTitle(R.string.trail_saved)
            .setView(R.layout.saved_trail)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog = saved
        saved.setOnDismissListener { if (dialog === saved) dialog = null }
        saved.findViewById<TextView>(R.id.trail_summary).text = buildList {
            if (store.failed) add(activity.getString(R.string.trail_failed))
            if (origin != null) {
                add(activity.getString(R.string.trail_distance, trailDistance(store.meters)))
                add(activity.getString(R.string.trail_duration, duration()))
                store.movingMs?.let {
                    add(activity.getString(R.string.trail_moving, DateUtils.formatElapsedTime(it / 1000)))
                }
                add(activity.getString(R.string.trail_gaps, store.gaps))
                val coordinates = activity.getString(R.string.waypoint_coordinates, origin.latitude, origin.longitude)
                add(activity.getString(R.string.trail_origin, coordinates))
            }
        }.joinToString("\n")
        if (origin != null) {
            saved.findViewById<TextView>(R.id.trail_live_distance).text = distanceToStart()
            saved.findViewById<Button>(R.id.trail_retrace).setOnClickListener {
                saved.dismiss()
                if (!covers(origin.latitude, origin.longitude)) {
                    message(R.string.trail_outside)
                    return@setOnClickListener
                }
                retracing = true
                if (map.model.mapViewPosition.zoomLevel < 16) map.model.mapViewPosition.setZoomLevel(17, false)
                follow()
                render()
            }
            saved.findViewById<Button>(R.id.trail_show).setOnClickListener {
                saved.dismiss()
                if (covers(origin.latitude, origin.longitude)) {
                    browse()
                    map.setCenter(origin)
                    map.model.mapViewPosition.setZoomLevel(17, false)
                } else message(R.string.trail_outside)
            }
        } else {
            for (id in listOf(R.id.trail_live_distance, R.id.trail_instructions, R.id.trail_retrace, R.id.trail_show)) {
                saved.findViewById<View>(id).visibility = View.GONE
            }
        }
        saved.findViewById<Button>(R.id.trail_clear).setOnClickListener {
            saved.dismiss()
            dialog = AlertDialog.Builder(activity)
                .setMessage(R.string.trail_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.trail_clear) { _, _ -> store.clear() }.show()
        }
    }

    private fun render() {
        if (layer.points !== store.points) {
            layer.points = store.points
            layer.requestRedraw()
        }
        val recording = store.recorder
        val last = store.points.lastOrNull()
        if (last == null && !store.busy) retracing = false
        if (last != null) dialog?.findViewById<TextView>(R.id.trail_live_distance)?.text = distanceToStart()
        action.visibility = if (tracking || last != null || store.failed) View.VISIBLE else View.GONE
        action.isEnabled = recording != null || !store.busy
        action.setText(when {
            retracing -> R.string.trail_end
            recording != null -> R.string.trail_stop
            last != null || store.failed -> R.string.trail_saved
            else -> R.string.trail_record
        })
        status.removeCallbacks(tick)
        val now = SystemClock.elapsedRealtimeNanos()
        val lines = buildList {
            if (store.failed) add(activity.getString(R.string.trail_failed))
            val distance = trailDistance(store.meters)
            if (retracing && last != null) {
                add(distanceToStart())
            } else if (recording != null) {
                val seconds = (now - recording.started) / 1_000_000_000
                add(activity.getString(R.string.trail_total, distance, DateUtils.formatElapsedTime(seconds)))
                add(recording.speedAt(now)?.let {
                    activity.getString(R.string.trail_speed, it * 2.236936)
                } ?: activity.getString(R.string.trail_speed_unavailable))
            } else if (last != null) {
                add(activity.getString(R.string.trail_total, distance, duration()))
            }
            if (recording != null && recording.waiting(now)) {
                add(activity.getString(if (last == null) R.string.trail_wait else R.string.trail_gap))
            } else if (store.gaps > 0) add(activity.getString(R.string.trail_gaps, store.gaps))
        }
        val text = lines.joinToString("\n")
        if (status.text != text) status.text = text
        status.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        if (recording != null) status.postDelayed(tick, 1000)
    }
}
