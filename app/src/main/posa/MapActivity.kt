package ai.unplugged.posa

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.cache.InMemoryTileCache
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MapActivity : PosaActivity() {
    private var mapView: MapView? = null
    private var waypoints: MapWaypoints? = null
    private var location: MapLocation? = null
    private var started = false
    private var stopWatchingPack: (() -> Unit)? = null
    private val downloaded by lazy { intent.getBooleanExtra(EXTRA_DOWNLOADED, false) }
    private val selectedPlace by lazy {
        intent.getStringExtra(EXTRA_PLACE_NAME)?.let {
            Waypoint(it, LatLong(intent.getDoubleExtra(EXTRA_LATITUDE, 0.0), intent.getDoubleExtra(EXTRA_LONGITUDE, 0.0)))
        }
    }
    private var loading: Future<*>? = null
    private var center = LatLong(40.4417, -80.0051) // Downtown Pittsburgh, near Point State Park
    private var zoom: Byte = 15

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A tracking notification can open a new map after the original map was closed.
        // Reopen through Main so this map can return a place to the current Ask draft.
        if (callingActivity == null) {
            startActivity(Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_MAP
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            finish()
            return
        }
        setContentView(R.layout.offline_map)
        applyInsets(findViewById(R.id.page))
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.map_areas).apply {
            visibility = if (downloaded) View.GONE else View.VISIBLE
            setOnClickListener { startActivityForResult(Intent(this@MapActivity, MapAreasActivity::class.java), SELECT_PLACE) }
        }
        if (downloaded) findViewById<TextView>(R.id.map_heading).text = MapPackStore.TITLE
        findViewById<Button>(R.id.map_attribution).setOnClickListener {
            val notice = if (downloaded) getString(R.string.pack_attribution, MapPackStore.TITLE, MapPackStore.VERSION)
                else assets.open("notices/PENNSYLVANIA-MAP.txt").bufferedReader().use { it.readText() }
            AlertDialog.Builder(this).setTitle(R.string.map_notice).setMessage(notice)
                .setPositiveButton(android.R.string.ok, null).show()
        }
        if (savedInstanceState != null) {
            center = LatLong(savedInstanceState.getDouble("latitude"), savedInstanceState.getDouble("longitude"))
            zoom = savedInstanceState.getByte("zoom")
        }
        if (downloaded) {
            val store = MapPackStore.get(this)
            stopWatchingPack = store.observe { state ->
                if (loading == null && !isFinishing && !isDestroyed) {
                    if (state.status == PackStatus.READY) loadMap(savedInstanceState) { store.mapFile }
                    else findViewById<TextView>(R.id.map_status).setText(R.string.pack_map_failed)
                }
            }
        } else {
            loadMap(savedInstanceState) { cachedMap(applicationContext) }
        }
    }

    private fun loadMap(savedInstanceState: Bundle?, file: () -> File) {
        findViewById<TextView>(R.id.map_status).setText(R.string.map_loading)
        loading = mapWorker.submit {
            val data = try {
                MapFile(file())
            } catch (failure: Exception) {
                Log.e("POSA", "Offline map could not be opened", failure)
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    data?.close()
                } else if (data != null) {
                    displayMap(data, savedInstanceState)
                } else {
                    findViewById<TextView>(R.id.map_status).setText(if (downloaded) R.string.pack_map_failed else R.string.map_failed)
                }
            }
        }
    }

    private fun displayMap(data: MapFile, savedInstanceState: Bundle?) {
        AndroidGraphicFactory.createInstance(applicationContext)
        val map = MapView(this)
        mapView = map
        val position = map.model.mapViewPosition
        position.mapLimit = data.boundingBox()
        map.setZoomLevelMin(6)
        map.setZoomLevelMax(20)
        if (downloaded && savedInstanceState == null) {
            center = selectedPlace?.point ?: data.boundingBox().centerPoint
            zoom = 17
        }
        map.setCenter(center)
        position.setZoomLevel(zoom, false)
        map.isClickable = true
        map.touchGestureHandler.isRotationEnabled = false
        map.setBuiltInZoomControls(true)
        map.mapZoomControls.isAutoHide = false
        map.mapZoomControls.buttonZoomIn.contentDescription = getString(R.string.zoom_in)
        map.mapZoomControls.buttonZoomOut.contentDescription = getString(R.string.zoom_out)
        val cacheSize = AndroidUtil.getMinimumCacheSize(
            this, map.model.displayModel.tileSize, map.model.frameBufferModel.overdrawFactor, 1f,
        )
        map.addLayer(AndroidUtil.createTileRendererLayer(InMemoryTileCache(cacheSize), position, data, MapsforgeThemes.DEFAULT))
        findViewById<TextView>(R.id.map_status).visibility = View.GONE
        findViewById<FrameLayout>(R.id.map_container).addView(map, 0)
        waypoints = MapWaypoints(this, map, mapWorker) { location?.browseMap() }.also {
            it.open(savedInstanceState) { !downloaded && location?.canShowInitialWaypoint != false }
        }
        selectedPlace?.let { place ->
            map.addLayer(WaypointLayer(resources.displayMetrics) { false }.also { it.waypoints = listOf(place) })
            findViewById<TextView>(R.id.map_place).apply {
                val coordinates = getString(R.string.waypoint_coordinates, place.point.latitude, place.point.longitude)
                text = getString(R.string.map_place_details, place.name, coordinates)
                visibility = View.VISIBLE
            }
            findViewById<Button>(R.id.ask_about_place).apply {
                visibility = View.VISIBLE
                setOnClickListener { askAboutPlace(place) }
            }
        }
        val followCamera = savedInstanceState?.getBoolean("follow_camera", selectedPlace == null) ?: (selectedPlace == null)
        location = MapLocation(this, map, followCamera, newMapEntry = savedInstanceState == null) { waypoints?.selecting != true }
        if (started) location?.start()
    }

    private fun askAboutPlace(place: Waypoint) {
        val attachment = Intent()
            .putExtra(EXTRA_DOWNLOADED, downloaded)
            .putExtra(EXTRA_PLACE_NAME, place.name)
            .putExtra(EXTRA_LATITUDE, place.point.latitude)
            .putExtra(EXTRA_LONGITUDE, place.point.longitude)
        setResult(RESULT_OK, attachment)
        finish()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SELECT_PLACE && resultCode == RESULT_OK && data != null) {
            setResult(RESULT_OK, data)
            finish()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == MapLocation.PERMISSION_REQUEST || requestCode == MapLocation.NOTIFICATION_REQUEST) {
            location?.refresh()
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        location?.start()
    }

    override fun onResume() {
        super.onResume()
        location?.refresh()
    }

    override fun onStop() {
        started = false
        location?.stop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        waypoints?.saveState(outState)
        location?.let { outState.putBoolean("follow_camera", it.followCamera) }
        val position = mapView?.model?.mapViewPosition?.mapPosition
        val mapCenter = position?.latLong ?: center
        val savedCenter = location?.centerForSavedState(mapCenter) ?: mapCenter
        outState.putDouble("latitude", savedCenter.latitude)
        outState.putDouble("longitude", savedCenter.longitude)
        outState.putByte("zoom", position?.zoomLevel ?: zoom)
    }

    override fun onDestroy() {
        stopWatchingPack?.invoke()
        loading?.cancel(false)
        mapView?.destroyAll()
        super.onDestroy()
    }

    companion object {
        private const val SELECT_PLACE = 1
        internal const val EXTRA_DOWNLOADED = "downloaded_area"
        internal const val EXTRA_PLACE_NAME = "place_name"
        internal const val EXTRA_LATITUDE = "place_latitude"
        internal const val EXTRA_LONGITUDE = "place_longitude"


        // Serializes first-open preparation across rotations and repeated opens.
        private val mapWorker = Executors.newSingleThreadExecutor()

        // Mapsforge needs a seekable standalone file. Keep a verified, replaceable copy in private cache.
        private fun cachedMap(context: Context): File {
            val assets = context.assets
            val checksum = assets.open("maps/pennsylvania.sha256").bufferedReader().use { it.readText().trim() }
            require(checksum.matches(Regex("[a-f0-9]{64}")))
            val directory = File(context.cacheDir, "bundled-map").apply { mkdirs() }
            val target = File(directory, "pennsylvania-$checksum.map")
            val mapAsset = "maps/pennsylvania.map"
            val size = assets.openFd(mapAsset).use { it.length }
            if (target.isFile && target.length() == size) return target

            val pending = File(directory, "installing.tmp")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val copied = DigestInputStream(assets.open(mapAsset), digest).use { input ->
                    pending.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
                }
                check(copied == size && digest.digest().joinToString("") { "%02x".format(it) } == checksum)
                Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } finally {
                pending.delete()
            }
            directory.listFiles()?.filter { it != target && it.extension == "map" }?.forEach { it.delete() }
            return target
        }
    }
}
