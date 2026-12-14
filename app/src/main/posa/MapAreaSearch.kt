package ai.unplugged.posa

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.OperationCanceledException
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** Search every ready place index, independently of the area selected for download. */
internal class MapAreaSearch(
    private val activity: MapAreasActivity,
    saved: Bundle?,
    private val openPlace: (MapPoiResult) -> Unit,
    private val openAll: () -> Unit,
) {
    private val panel = activity.findViewById<View>(R.id.place_search_panel)
    private val library = activity.findViewById<View>(R.id.map_library)
    private val query = activity.findViewById<EditText>(R.id.place_query)
    private val clearButton = activity.findViewById<ImageButton>(R.id.clear_search)
    private val originButton = activity.findViewById<Button>(R.id.search_origin)
    private val radiusButton = activity.findViewById<Button>(R.id.search_radius)
    private val status = activity.findViewById<TextView>(R.id.place_status)
    private val results = activity.findViewById<LinearLayout>(R.id.place_results)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val afterTyping = Runnable { refreshSearch() }
    private var signal: CancellationSignal? = null
    private var stopTrackingObserver: (() -> Unit)? = null
    private var dialog: AlertDialog? = null
    private var areas = emptyList<MapPoiArea>()
    private var center = (saved ?: activity.intent.extras)?.mapCenter()
    private var useMap = saved?.getBoolean("use_map") == true
    private var radius = saved?.getInt("radius")?.takeIf { it in MapPoiSearchService.radiiMiles }
    private var usingFix = false

    init {
        panel.visibility = View.GONE
        query.setHint(R.string.all_place_hint)
        query.setText(saved?.getString("query").orEmpty())
        query.setSelection(query.length())
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshSearch(typing = true)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        query.setOnEditorActionListener { _, action, event ->
            if (action != EditorInfo.IME_ACTION_SEARCH && event?.keyCode != KeyEvent.KEYCODE_ENTER) false else {
                if (event == null || event.action == KeyEvent.ACTION_DOWN) submit()
                true
            }
        }
        activity.findViewById<ImageButton>(R.id.place_search).setOnClickListener { submit() }
        clearButton.setOnClickListener {
            query.text.clear()
            hideKeyboard()
            query.clearFocus()
        }
        originButton.setOnClickListener {
            hideKeyboard()
            chooseOrigin()
        }
        radiusButton.setOnClickListener {
            hideKeyboard()
            chooseRadius()
        }
        radiusButton.text = radiusLabel(radius)
        refreshSearch()
    }

    private fun hideKeyboard() {
        activity.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(query.windowToken, 0)
    }

    private fun submit() {
        if (query.text.isBlank()) {
            query.requestFocus()
            activity.getSystemService(InputMethodManager::class.java)?.showSoftInput(query, InputMethodManager.SHOW_IMPLICIT)
            return
        }
        hideKeyboard()
        refreshSearch()
    }

    fun setAreas(ready: List<MapPoiArea>) {
        if (areas == ready) return
        areas = ready
        panel.visibility = if (areas.isEmpty()) View.GONE else View.VISIBLE
        refreshSearch()
    }

    fun start() {
        var hadPosition: Boolean? = null
        stopTrackingObserver = MapTrackingService.observe { state ->
            // Pick up a first fix or its expiry without reordering results on every GPS tick.
            val hasPosition = state.location != null
            if (!useMap && hadPosition != hasPosition &&
                (MapTrackingService.freshLocation(activity) != null) != usingFix
            ) refreshSearch()
            hadPosition = hasPosition
        }
    }

    fun stop() {
        stopTrackingObserver?.invoke()
        stopTrackingObserver = null
    }

    private fun Bundle.mapCenter(): MapSearchOrigin? {
        val lat = getDouble(MapActivity.EXTRA_CENTER_LATITUDE, Double.NaN)
        val lon = getDouble(MapActivity.EXTRA_CENTER_LONGITUDE, Double.NaN)
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) MapSearchOrigin(lat, lon) else null
    }

    fun useCenter(data: Intent) {
        center = data.extras?.mapCenter() ?: return
        useMap = true
        refreshSearch()
    }

    private fun showOrigin(): MapSearchOrigin? {
        val fix = if (useMap) null else MapTrackingService.freshLocation(activity)
        usingFix = fix != null
        val origin = fix?.let { MapSearchOrigin(it.latitude, it.longitude) } ?: center
        val label = when {
            fix != null -> R.string.my_location
            origin != null -> R.string.search_map_center
            else -> R.string.set_search_origin
        }
        originButton.setText(label)
        return origin
    }

    private fun chooseOrigin() {
        val options = buildList {
            add(R.string.my_location)
            if (center != null) add(R.string.search_map_center)
            add(R.string.search_move_center)
        }
        val labels = options.map { option ->
            val label = activity.getString(option)
            val point = center
            if (option == R.string.search_map_center && point != null) {
                val coordinates = activity.getString(R.string.waypoint_coordinates, point.latitude, point.longitude)
                "$label\n$coordinates"
            } else label
        }
        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.search_from)
            .setItems(labels.toTypedArray()) { _, index ->
                when (options[index]) {
                    R.string.search_move_center -> {
                        Toast.makeText(activity, R.string.search_origin_instructions, Toast.LENGTH_LONG).show()
                        openAll()
                    }
                    R.string.my_location -> {
                        if (MapTrackingService.freshLocation(activity) == null) {
                            Toast.makeText(activity, R.string.search_no_fix, Toast.LENGTH_LONG).show()
                        } else {
                            useMap = false
                            refreshSearch()
                        }
                    }
                    R.string.search_map_center -> {
                        useMap = true
                        refreshSearch()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun radiusLabel(miles: Int?) = if (miles == null) activity.getString(R.string.search_any_distance)
        else activity.resources.getQuantityString(R.plurals.search_distance_limit, miles, miles)

    private fun chooseRadius() {
        val options = listOf(null) + MapPoiSearchService.radiiMiles
        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.search_distance_title)
            .setSingleChoiceItems(options.map(::radiusLabel).toTypedArray(), options.indexOf(radius)) { menu, index ->
                menu.dismiss()
                radius = options[index]
                radiusButton.text = radiusLabel(radius)
                refreshSearch()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshSearch(typing: Boolean = false) {
        // Invalidate both queued keystrokes and in-flight SQLite work before updating the UI.
        main.removeCallbacks(afterTyping)
        signal?.cancel()
        signal = null
        results.removeAllViews()
        status.visibility = View.GONE

        val term = query.text.toString().trim()
        clearButton.visibility = if (query.length() == 0) View.GONE else View.VISIBLE
        val searching = term.isNotEmpty() && areas.isNotEmpty()
        library.visibility = if (searching) View.GONE else View.VISIBLE
        if (typing) {
            if (searching) {
                main.postDelayed(afterTyping, 350L)
                return
            }
            activity.findViewById<View>(R.id.page).scrollTo(0, 0)
        }
        val snapshot = areas
        val origin = showOrigin()
        val miles = radius
        if (origin == null && miles != null) {
            status.visibility = View.VISIBLE
            status.setText(R.string.search_needs_center)
            return
        }
        if (!searching) return
        status.visibility = View.VISIBLE
        val request = CancellationSignal()
        signal = request
        status.setText(R.string.search_all_running)
        worker.submit {
            val matches = try {
                MapPoiSearchService.search(snapshot, term, origin, miles, request)
            } catch (_: OperationCanceledException) {
                return@submit
            } catch (error: Exception) {
                Log.e("POSA", "Could not search downloaded areas", error)
                null
            }
            activity.runOnUiThread {
                if (activity.isDestroyed || activity.isFinishing || request !== signal) return@runOnUiThread
                signal = null
                display(matches, origin != null, miles)
            }
        }
    }

    private fun display(matches: List<MapPoiResult>?, ranked: Boolean, miles: Int?) {
        if (matches == null) {
            status.setText(R.string.search_all_failed)
            return
        }
        status.text = when {
            matches.isEmpty() && miles != null -> activity.resources.getQuantityString(R.plurals.search_radius_empty, miles, miles)
            matches.isEmpty() -> activity.getString(R.string.search_all_empty)
            matches.size == MapPoiSearchService.RESULT_LIMIT ->
                activity.resources.getQuantityString(
                    if (ranked) R.plurals.search_nearest_limit else R.plurals.search_limit, matches.size, matches.size,
                )
            else -> activity.resources.getQuantityString(R.plurals.place_result_count, matches.size, matches.size)
        }
        for (place in matches) {
            val row = activity.layoutInflater.inflate(R.layout.place_row, results, false)
            row.findViewById<TextView>(R.id.result_name).text = place.name
            row.findViewById<TextView>(R.id.result_area).text =
                place.areaCode ?: activity.getString(R.string.search_pittsburgh)
            val distance = place.distanceMiles?.let {
                if (it < 0.1) activity.getString(R.string.search_place_near)
                else activity.getString(R.string.search_place_distance, it)
            }
            row.findViewById<TextView>(R.id.result_distance).apply {
                visibility = if (distance == null) View.GONE else View.VISIBLE
                text = distance
            }
            row.setOnClickListener {
                hideKeyboard()
                openPlace(place)
            }
            results.addView(row)
        }
    }

    fun save(out: Bundle) {
        out.putString("query", query.text.toString())
        out.putInt("radius", radius ?: 0)
        out.putBoolean("use_map", useMap)
        center?.let {
            out.putDouble(MapActivity.EXTRA_CENTER_LATITUDE, it.latitude)
            out.putDouble(MapActivity.EXTRA_CENTER_LONGITUDE, it.longitude)
        }
    }

    fun close() {
        dialog?.dismiss()
        main.removeCallbacks(afterTyping)
        signal?.cancel()
        signal = null
        worker.shutdown()
    }
}
