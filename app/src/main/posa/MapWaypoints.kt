package ai.unplugged.posa

import android.app.AlertDialog
import android.database.SQLException
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.view.MapView
import java.util.concurrent.Executor

internal class MapWaypoints(
    private val activity: MapActivity,
    private val map: MapView,
    private val worker: Executor,
    private val browseMap: () -> Unit,
) {
    private val add = activity.findViewById<Button>(R.id.add_waypoint)
    private val saved = activity.findViewById<Button>(R.id.saved_waypoints)
    private val hint = activity.findViewById<TextView>(R.id.waypoint_hint)
    private val target = activity.findViewById<View>(R.id.waypoint_target)
    var selecting = false
        private set
    private var selected: LatLong? = null
    private var nameInput: EditText? = null
    private var saving = false

    private val layer = WaypointLayer(activity.resources.displayMetrics) { point ->
        if (selecting) namePoint(point)
        selecting
    }

    fun open(state: Bundle?, centerOnNewest: () -> Boolean) {
        map.addLayer(layer)
        add.setOnClickListener {
            if (selecting) namePoint(map.model.mapViewPosition.center) else select(true)
        }
        saved.setOnClickListener {
            if (selecting) select(false) else listSaved()
        }
        val context = activity.applicationContext
        worker.execute {
            val points = try {
                WaypointStore(context).use { it.readAll() }
            } catch (error: SQLException) {
                Log.e("POSA", "Could not read saved waypoints", error)
                null
            }
            activity.runOnUiThread {
                if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                if (points == null) {
                    hint.setText(R.string.waypoint_read_failed)
                    hint.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                layer.waypoints = points.filter { map.model.mapViewPosition.mapLimit.contains(it.point) }
                layer.requestRedraw()
                if (state == null && centerOnNewest()) layer.waypoints.firstOrNull()?.let { map.setCenter(it.point) }
                select(state?.getBoolean("waypoint_selecting") == true)
                if (state?.containsKey("waypoint_latitude") == true) {
                    namePoint(
                        LatLong(state.getDouble("waypoint_latitude"), state.getDouble("waypoint_longitude")),
                        state.getString("waypoint_name").orEmpty(),
                    )
                }
            }
        }
    }

    fun saveState(out: Bundle) {
        out.putBoolean("waypoint_selecting", selecting && !saving)
        if (saving) return
        selected?.let {
            out.putDouble("waypoint_latitude", it.latitude)
            out.putDouble("waypoint_longitude", it.longitude)
            out.putString("waypoint_name", nameInput?.text.toString())
        }
    }

    private fun select(enabled: Boolean) {
        selecting = enabled
        if (enabled) browseMap()
        add.isEnabled = true
        add.setText(if (enabled) R.string.use_map_center else R.string.add_waypoint)
        saved.isEnabled = enabled || layer.waypoints.isNotEmpty()
        saved.text = if (enabled) activity.getString(android.R.string.cancel)
            else activity.getString(R.string.saved_waypoints, layer.waypoints.size)
        hint.setText(R.string.waypoint_select_hint)
        hint.visibility = if (enabled) View.VISIBLE else View.GONE
        target.visibility = hint.visibility
    }

    private fun listSaved() {
        val points = layer.waypoints
        val items = points.map { "${it.name}\n${coordinates(it.point)}" }.toTypedArray()
        AlertDialog.Builder(activity).setTitle(R.string.waypoint_list_title)
            .setItems(items) { _, which ->
                browseMap()
                map.setCenter(points[which].point)
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun coordinates(point: LatLong) =
        activity.getString(R.string.waypoint_coordinates, point.latitude, point.longitude)

    private fun namePoint(point: LatLong, draft: String = "") {
        if (selected != null) return
        if (!map.model.mapViewPosition.mapLimit.contains(point)) {
            Toast.makeText(activity, R.string.waypoint_outside, Toast.LENGTH_SHORT).show()
            return
        }
        selected = point
        val input = EditText(activity).apply {
            hint = activity.getString(R.string.waypoint_name)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(80))
            setText(draft)
            setSelection(length())
        }
        nameInput = input
        val padding = (24 * activity.resources.displayMetrics.density).toInt()
        val fields = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(TextView(activity).apply { text = coordinates(point) })
            addView(input)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.add_waypoint).setView(fields)
            .setPositiveButton(R.string.save_waypoint, null)
            .setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnDismissListener {
            selected = null
            nameInput = null
        }
        dialog.show()
        input.requestFocus()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) {
                input.error = activity.getString(R.string.waypoint_missing_name)
                return@setOnClickListener
            }
            saving = true
            save.isEnabled = false
            dialog.setCancelable(false)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
            val waypoint = Waypoint(name, point)
            val context = activity.applicationContext
            worker.execute {
                val success = try {
                    WaypointStore(context).use { it.save(waypoint) }
                    true
                } catch (error: SQLException) {
                    Log.e("POSA", "Could not save waypoint", error)
                    false
                }
                activity.runOnUiThread {
                    if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                    saving = false
                    if (success) {
                        dialog.dismiss()
                        layer.waypoints = listOf(waypoint) + layer.waypoints
                        layer.requestRedraw()
                        browseMap()
                        map.setCenter(point)
                        select(false)
                        Toast.makeText(activity, activity.getString(R.string.waypoint_saved, name), Toast.LENGTH_SHORT).show()
                    } else {
                        save.isEnabled = true
                        dialog.setCancelable(true)
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                        input.error = activity.getString(R.string.waypoint_save_failed)
                    }
                }
            }
        }
    }
}
