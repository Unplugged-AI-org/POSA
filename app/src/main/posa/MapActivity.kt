package ai.unplugged.posa

import android.app.AlertDialog
import android.content.Context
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
    private var loading: Future<*>? = null
    private var center = LatLong(40.4417, -80.0051) // Downtown Pittsburgh, near Point State Park
    private var zoom: Byte = 15

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.offline_map)
        applyInsets(findViewById(R.id.page))
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.map_attribution).setOnClickListener {
            val notice = assets.open("notices/PENNSYLVANIA-MAP.txt").bufferedReader().use { it.readText() }
            AlertDialog.Builder(this).setTitle(R.string.map_notice).setMessage(notice)
                .setPositiveButton(android.R.string.ok, null).show()
        }
        if (savedInstanceState != null) {
            center = LatLong(savedInstanceState.getDouble("latitude"), savedInstanceState.getDouble("longitude"))
            zoom = savedInstanceState.getByte("zoom")
        }
        loading = mapWorker.submit {
            val data = try {
                MapFile(cachedMap(applicationContext))
            } catch (failure: Exception) {
                Log.e("POSA", "Bundled map could not be opened", failure)
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    data?.close()
                } else if (data != null) {
                    displayMap(data, savedInstanceState)
                } else {
                    findViewById<TextView>(R.id.map_status).setText(R.string.map_failed)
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
        map.setCenter(center)
        position.setZoomLevel(zoom, false)
        map.isClickable = true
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
        waypoints = MapWaypoints(this, map, mapWorker).also { it.open(savedInstanceState) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        waypoints?.saveState(outState)
        val position = mapView?.model?.mapViewPosition?.mapPosition
        val savedCenter = position?.latLong ?: center
        outState.putDouble("latitude", savedCenter.latitude)
        outState.putDouble("longitude", savedCenter.longitude)
        outState.putByte("zoom", position?.zoomLevel ?: zoom)
    }

    override fun onDestroy() {
        loading?.cancel(false)
        mapView?.destroyAll()
        super.onDestroy()
    }

    companion object {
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
