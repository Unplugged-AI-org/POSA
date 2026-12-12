package ai.unplugged.posa

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MapAreasActivity : PosaActivity() {
    private val store by lazy { MapPackStore.get(this) }
    private val searchWorker = Executors.newSingleThreadExecutor()
    private var unsubscribe: (() -> Unit)? = null
    private var searchTask: Future<*>? = null
    private var revision = 0
    private var submitted: String? = null
    private var restoredSearch: String? = null
    private lateinit var query: EditText
    private lateinit var results: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.map_areas)
        applyInsets(findViewById(R.id.page))
        query = findViewById(R.id.place_query)
        results = findViewById(R.id.place_results)
        status = findViewById(R.id.place_status)
        findViewById<TextView>(R.id.pack_title).text = MapPackStore.TITLE
        query.hint = getString(R.string.place_query_hint, MapPackStore.KNOWN_NAME)
        query.setText(savedInstanceState?.getString("query").orEmpty())
        restoredSearch = savedInstanceState?.getString("submitted")
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (submitted == null || submitted == s.toString().trim()) return
                submitted = null
                revision++
                searchTask?.cancel(false)
                results.removeAllViews()
                status.visibility = View.GONE
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.pack_action).setOnClickListener {
            when (store.state.status) {
                PackStatus.DOWNLOADING -> store.cancel()
                PackStatus.NOT_INSTALLED, PackStatus.INTERRUPTED -> store.download()
                PackStatus.READY -> Unit
            }
        }
        findViewById<Button>(R.id.open_pack_map).setOnClickListener { openMap() }
        findViewById<Button>(R.id.place_search).setOnClickListener { search() }
        query.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                search()
                true
            } else false
        }
    }

    override fun onStart() {
        super.onStart()
        unsubscribe = store.observe(::render)
    }

    override fun onStop() {
        unsubscribe?.invoke()
        unsubscribe = null
        super.onStop()
    }

    private fun render(state: PackState) {
        val total = Formatter.formatShortFileSize(this, state.totalBytes)
        findViewById<TextView>(R.id.pack_version).text = getString(R.string.pack_version, MapPackStore.VERSION, total)
        val ready = state.status == PackStatus.READY
        val downloading = state.status == PackStatus.DOWNLOADING
        findViewById<Button>(R.id.pack_action).apply {
            visibility = if (ready) View.GONE else View.VISIBLE
            isEnabled = !ready
            setText(when (state.status) {
                PackStatus.DOWNLOADING -> R.string.pause_download
                PackStatus.INTERRUPTED -> R.string.retry_download
                else -> R.string.download_area
            })
        }
        findViewById<ProgressBar>(R.id.pack_progress).apply {
            visibility = if (downloading) View.VISIBLE else View.GONE
            progress = (state.downloadedBytes * 100 / state.totalBytes.coerceAtLeast(1)).toInt()
        }
        findViewById<TextView>(R.id.pack_status).text = when (state.status) {
            PackStatus.NOT_INSTALLED -> getString(R.string.pack_not_installed)
            PackStatus.DOWNLOADING -> if (state.downloadedBytes >= state.totalBytes)
                getString(R.string.pack_verifying)
                else getString(R.string.pack_downloading, Formatter.formatShortFileSize(this, state.downloadedBytes), total)
            PackStatus.INTERRUPTED -> state.message ?: getString(R.string.pack_interrupted)
            PackStatus.READY -> getString(R.string.pack_ready)
        }
        findViewById<Button>(R.id.open_pack_map).isEnabled = ready
        findViewById<View>(R.id.place_search_panel).visibility = if (ready) View.VISIBLE else View.GONE
        if (ready && restoredSearch != null && restoredSearch == query.text.toString().trim()) {
            restoredSearch = null
            search()
        }
    }

    private fun search() {
        if (store.state.status != PackStatus.READY) return
        val term = query.text.toString().trim()
        if (term.isEmpty()) {
            query.error = getString(R.string.place_query_empty)
            return
        }
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(query.windowToken, 0)
        submitted = term
        val request = ++revision
        searchTask?.cancel(false)
        results.removeAllViews()
        status.visibility = View.VISIBLE
        status.setText(R.string.place_searching)
        searchTask = searchWorker.submit {
            val matches = try {
                MapPoiSearchService.search(store.poiFile, term)
            } catch (error: Exception) {
                Log.e("POSA", "Could not search the verified area", error)
                null
            }
            runOnUiThread {
                if (isDestroyed || isFinishing || request != revision) return@runOnUiThread
                if (matches == null) {
                    status.setText(R.string.place_search_failed)
                    return@runOnUiThread
                }
                status.text = if (matches.isEmpty()) getString(R.string.place_no_matches)
                    else resources.getQuantityString(R.plurals.place_result_count, matches.size, matches.size)
                for (place in matches) {
                    val coordinates = getString(R.string.waypoint_coordinates, place.latitude, place.longitude)
                    results.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                        isAllCaps = false
                        text = getString(R.string.map_place_details, place.name, coordinates)
                        setOnClickListener { openMap(place) }
                    })
                }
            }
        }
    }

    private fun openMap(place: MapPoiResult? = null) {
        if (store.state.status != PackStatus.READY) return
        val mapIntent = Intent(this, MapActivity::class.java).putExtra(MapActivity.EXTRA_DOWNLOADED, true)
        if (place != null) {
            mapIntent.putExtra(MapActivity.EXTRA_PLACE_NAME, place.name)
            mapIntent.putExtra(MapActivity.EXTRA_LATITUDE, place.latitude)
            mapIntent.putExtra(MapActivity.EXTRA_LONGITUDE, place.longitude)
        }
        startActivityForResult(mapIntent, SELECT_PLACE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SELECT_PLACE && resultCode == RESULT_OK && data != null) {
            setResult(RESULT_OK, data)
            finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", query.text.toString())
        outState.putString("submitted", submitted ?: restoredSearch)
    }

    override fun onDestroy() {
        revision++
        searchTask?.cancel(false)
        searchWorker.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val SELECT_PLACE = 1
    }
}
