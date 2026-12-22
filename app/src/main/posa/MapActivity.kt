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
    private var trail: MapTrail? = null
    private var started = false
    private var stopWatchingPack: (() -> Unit)? = null
    private val states by lazy { StatePackStore.get(this) }
    private val city by lazy { MapPackStore.get(this) }
    private val allAreas by lazy { intent.getBooleanExtra(EXTRA_ALL_AREAS, false) }
    private var stopWatchingStates: (() -> Unit)? = null
    private lateinit var installed: List<StatePack>
    private val downloaded by lazy { intent.getBooleanExtra(EXTRA_DOWNLOADED, false) }
    private val stateCode by lazy { intent.getStringExtra(EXTRA_STATE_CODE) }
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
        installed = states.installedPacks()
        findViewById<Button>(R.id.map_areas).setOnClickListener { openAreas() }
        val focus = states.pack(stateCode)
        val title = when {
            focus != null -> focus.name
            downloaded && !allAreas -> MapPackStore.TITLE
            installed.isNotEmpty() -> getString(R.string.offline_maps_heading)
            allAreas -> MapPackStore.TITLE
            else -> getString(R.string.map_title)
        }
        findViewById<TextView>(R.id.map_heading).text = title
        findViewById<Button>(R.id.map_attribution).setOnClickListener {
            val notices = buildList {
                if (installed.isNotEmpty()) {
                    add(getString(R.string.state_map_source))
                    add(installed.joinToString("\n") { "${it.name} · ${it.version}" })
                }
                if (downloaded && city.state.status == PackStatus.READY) {
                    add(getString(R.string.pack_attribution, MapPackStore.TITLE, MapPackStore.VERSION))
                }
                if (!downloaded && installed.none { it.code == BUNDLED_REGION }) {
                    add(assets.open("notices/PENNSYLVANIA-MAP.txt").bufferedReader().use { it.readText() })
                }
            }
            AlertDialog.Builder(this).setTitle(R.string.map_notice).setMessage(notices.joinToString("\n\n"))
                .setPositiveButton(android.R.string.ok, null).show()
        }
        if (savedInstanceState?.containsKey("zoom") == true) {
            center = LatLong(savedInstanceState.getDouble("latitude"), savedInstanceState.getDouble("longitude"))
            zoom = savedInstanceState.getByte("zoom")
        }
        if (stateCode != null && focus !in installed) {
            findViewById<TextView>(R.id.map_status).setText(R.string.state_map_missing)
        } else if (downloaded && stateCode == null && (!allAreas || installed.isEmpty())) {
            // A city-only map can reopen before its asynchronous startup check finishes.
            stopWatchingPack = city.observe { state ->
                if (loading == null && !isFinishing && !isDestroyed) {
                    if (state.status == PackStatus.READY) loadMap(savedInstanceState)
                    else findViewById<TextView>(R.id.map_status).setText(R.string.pack_map_failed)
                }
            }
        } else {
            loadMap(savedInstanceState)
        }
    }

    private fun openAreas() {
        val point = mapView?.model?.mapViewPosition?.center
        val target = Intent(this, MapAreasActivity::class.java).putExtra(EXTRA_STATE_CODE, stateCode)
            .putExtra(EXTRA_DOWNLOADED, downloaded && !allAreas)
        if (point != null) {
            target.putExtra(EXTRA_CENTER_LATITUDE, point.latitude)
                .putExtra(EXTRA_CENTER_LONGITUDE, point.longitude)
        }
        if (callingActivity?.className == MapAreasActivity::class.java.name) {
            // Keep the query and filters on the existing screen, even after several pans.
            setResult(RESULT_CENTER, target)
            finish()
        } else {
            startActivityForResult(target, SELECT_PLACE)
        }
    }

    private fun loadMap(savedInstanceState: Bundle?) {
        val sources = installed.associate { it.code to states.mapFiles(it.code) }.toMutableMap()
        // Prefer a single statewide render source when Pennsylvania is installed.
        // Downtown place search remains available through its own index.
        if (downloaded && BUNDLED_REGION !in sources && city.state.status == PackStatus.READY) {
            sources[CITY_REGION] = listOf(city.mapFile)
        }
        findViewById<TextView>(R.id.map_status).setText(R.string.map_loading)
        loading = mapWorker.submit {
            val offline = try {
                if (!downloaded && BUNDLED_REGION !in sources) {
                    sources[BUNDLED_REGION] = listOf(cachedMap(applicationContext))
                }
                openRegionMaps(sources)
            } catch (failure: Exception) {
                Log.e("POSA", "Offline map could not be opened", failure)
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    offline?.data?.close()
                } else if (offline != null) {
                    displayMap(offline, savedInstanceState)
                } else {
                    findViewById<TextView>(R.id.map_status).setText(if (downloaded) R.string.pack_map_failed else R.string.map_failed)
                }
            }
        }
    }

    private fun displayMap(offline: OfflineMap, savedInstanceState: Bundle?) {
        val data = offline.data
        val regionNames = offline.regions.keys.map { if (it == CITY_REGION) MapPackStore.TITLE else it }.sorted()
        findViewById<TextView>(R.id.map_coverage).apply {
            visibility = if (regionNames.size > 1) View.VISIBLE else View.GONE
            text = regionNames.joinToString(" · ")
        }
        AndroidGraphicFactory.createInstance(applicationContext)
        val map = MapView(this)
        mapView = map
        val position = map.model.mapViewPosition
        position.mapLimit = data.boundingBox()
        val container = findViewById<FrameLayout>(R.id.map_container)
        map.setZoomLevelMin(if (installed.isNotEmpty()) 1 else 6)
        map.setZoomLevelMax(20)
        val metrics = resources.displayMetrics
        val width = container.width.takeIf { it > 0 } ?: metrics.widthPixels
        val height = container.height.takeIf { it > 0 } ?: metrics.heightPixels / 2
        val display = map.model.displayModel
        // The packs start showing highways at zoom 6. On dense screens, a slightly
        // smaller tile can fit the same extent without dropping that detail level.
        if (installed.isNotEmpty() && stateCode == null && (!downloaded || allAreas) &&
            stateViewport(null, data.boundingBox(), width, height, display.tileSize).zoomLevel < 6 &&
            stateViewport(null, data.boundingBox(), width, height, display.tileSize * 3 / 4).zoomLevel >= 6
        ) {
            display.userScaleFactor = 0.75f
        }
        if (savedInstanceState?.containsKey("zoom") != true || !data.boundingBox().contains(center)) {
            val place = selectedPlace
            val cityFocus = downloaded && stateCode == null && !allAreas
            if (place != null || cityFocus || (allAreas && installed.isEmpty())) {
                center = place?.point ?: offline.regions[CITY_REGION]?.centerPoint ?: center
                zoom = 17
            } else if (installed.isNotEmpty()) {
                val code = stateCode ?: offline.regions.keys.singleOrNull()
                val bounds = offline.regions[code] ?: data.boundingBox()
                val view = stateViewport(code, bounds, width, height, display.tileSize)
                center = view.latLong
                zoom = view.zoomLevel
            }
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
        if (installed.isNotEmpty()) {
            // Distant downloads can fit together only below the road-detail zoom.
            map.addLayer(WaypointLayer(metrics, maxZoom = 5) { false }.also { labels ->
                labels.waypoints = offline.regions.map { (code, bounds) -> Waypoint(code, bounds.centerPoint) }
            })
        }
        findViewById<TextView>(R.id.map_status).visibility = View.GONE
        container.addView(map, 0)
        trail = MapTrail(
            this, map, offline::covers, savedInstanceState?.getBoolean("retracing") == true,
            browse = { location?.browseMap() }, follow = { location?.recenter() },
        )
        waypoints = MapWaypoints(this, map, mapWorker, { offline.covers(it.latitude, it.longitude) }) {
            location?.browseMap()
        }.also {
            it.open(savedInstanceState) { !downloaded && installed.isEmpty() && location?.canShowInitialWaypoint != false }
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
        // An explicit region, overview or search result stays in view until the user recenters.
        val centerOnce = savedInstanceState?.getBoolean("center_once", !downloaded) ?: !downloaded
        val followCamera = savedInstanceState?.getBoolean("follow_camera") == true
        location = MapLocation(this, map, centerOnce, followCamera, covers = offline::covers) {
            waypoints?.selecting != true
        }
        if (started) {
            location?.start()
            trail?.start()
        }
    }

    private fun askAboutPlace(place: Waypoint) {
        val attachment = Intent()
            .putExtra(EXTRA_DOWNLOADED, downloaded)
            .putExtra(EXTRA_STATE_CODE, stateCode)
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
        when (requestCode) {
            MapLocation.PERMISSION_REQUEST -> location?.onPermissionResult(grantResults.isNotEmpty())
            MapLocation.NOTIFICATION_REQUEST -> location?.refresh()
        }
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (isFinishing) return
        stopWatchingStates = states.observe {
            if (started && !isFinishing && installed != states.installedPacks()) {
                stopWatchingStates?.invoke()
                recreate()
            }
        }
        location?.start()
        trail?.start()
    }

    override fun onResume() {
        super.onResume()
        location?.refresh()
    }

    override fun onStop() {
        started = false
        stopWatchingStates?.invoke()
        stopWatchingStates = null
        trail?.stop()
        location?.stop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        waypoints?.saveState(outState)
        trail?.let { outState.putBoolean("retracing", it.retracing) }
        location?.let { outState.putBoolean("follow_camera", it.followCamera) }
        val position = mapView?.model?.mapViewPosition?.mapPosition ?: return
        val mapCenter = position.latLong
        location?.let { outState.putBoolean("center_once", it.centerOnRestore(mapCenter)) }
        val savedCenter = location?.centerForSavedState(mapCenter) ?: mapCenter
        outState.putDouble("latitude", savedCenter.latitude)
        outState.putDouble("longitude", savedCenter.longitude)
        outState.putByte("zoom", position.zoomLevel)
    }

    override fun onDestroy() {
        stopWatchingPack?.invoke()
        loading?.cancel(false)
        mapView?.destroyAll()
        super.onDestroy()
    }

    companion object {
        private const val SELECT_PLACE = 1
        private const val BUNDLED_REGION = "PA"
        private const val CITY_REGION = "pittsburgh"
        internal const val RESULT_CENTER = RESULT_FIRST_USER
        internal const val EXTRA_ALL_AREAS = "all_areas"
        internal const val EXTRA_CENTER_LATITUDE = "map_center_latitude"
        internal const val EXTRA_CENTER_LONGITUDE = "map_center_longitude"
        internal const val EXTRA_DOWNLOADED = "downloaded_area"
        internal const val EXTRA_STATE_CODE = "state_code"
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
