package ai.unplugged.posa

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.TextView
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.overlay.FixedPixelCircle
import java.util.Date
import kotlin.math.roundToInt

internal fun isRecentMapFix(fixElapsedNanos: Long, nowElapsedNanos: Long): Boolean =
    fixElapsedNanos > 0 && fixElapsedNanos <= nowElapsedNanos &&
        nowElapsedNanos - fixElapsedNanos <= 30_000_000_000L

internal fun isGpsFixFromRequest(fixElapsedNanos: Long, startElapsedNanos: Long, nowElapsedNanos: Long): Boolean =
    fixElapsedNanos >= startElapsedNanos && isRecentMapFix(fixElapsedNanos, nowElapsedNanos)

private fun Location.hasValidCoordinates() = latitude in -90.0..90.0 && longitude in -180.0..180.0

internal class MapLocation(private val activity: MapActivity, private val map: MapView) {
    private val button = activity.findViewById<Button>(R.id.my_location)
    private val status = activity.findViewById<TextView>(R.id.location_status)
    private val fill = AndroidGraphicFactory.INSTANCE.createPaint().apply {
        color = Color.rgb(21, 101, 192)
    }
    private val outline = AndroidGraphicFactory.INSTANCE.createPaint().apply {
        color = Color.WHITE
        setStyle(Style.STROKE)
        strokeWidth = 3f * activity.resources.displayMetrics.density
    }
    private val dot = FixedPixelCircle(null, 7f, fill, outline)
    private val pending = mutableSetOf<CancellationSignal>()
    private val handler = Handler(Looper.getMainLooper())
    private var timeout: Runnable? = null
    private var deadlineElapsedMillis = 0L
    var wasRequested = false
        private set
    private var fixCenter: LatLong? = null
    private var previousCenter: LatLong? = null

    init {
        map.addLayer(dot)
        button.visibility = View.VISIBLE
        button.setOnClickListener {
            wasRequested = true
            if (hasPermission(ACCESS_COARSE_LOCATION)) {
                locate()
            } else {
                activity.requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), PERMISSION_REQUEST)
            }
        }
    }

    private fun hasPermission(permission: String) =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun availableManager(): LocationManager? {
        if (!hasPermission(ACCESS_COARSE_LOCATION)) {
            message(activity.getString(R.string.location_denied))
            return null
        }
        val manager = activity.getSystemService(LocationManager::class.java)
        if (manager == null || !manager.isLocationEnabled) {
            message(activity.getString(R.string.location_off))
            return null
        }
        return manager
    }

    @SuppressLint("MissingPermission") // availableManager checks the runtime grant.
    fun locate() {
        cancelPending()
        button.isEnabled = true
        dot.setLatLong(null)
        dot.requestRedraw()
        val manager = availableManager() ?: return
        val precise = hasPermission(ACCESS_FINE_LOCATION)
        val fused = LocationManager.FUSED_PROVIDER
        val candidates = buildList {
            add(if (manager.isProviderEnabled(fused)) fused else LocationManager.NETWORK_PROVIDER)
            if (precise) add(LocationManager.GPS_PROVIDER)
        }
        // Some fused providers give no fix offline. A precise grant can also use GNSS directly.
        val requests = candidates.filter(manager::isProviderEnabled).associateWith { CancellationSignal() }
        if (requests.isEmpty()) {
            message(activity.getString(R.string.location_unavailable))
            return
        }
        pending.addAll(requests.values)
        button.isEnabled = false
        message(activity.getString(R.string.location_searching))
        val started = SystemClock.elapsedRealtimeNanos()
        val duration = if (LocationManager.GPS_PROVIDER in requests) GPS_TIMEOUT_MILLIS else CURRENT_TIMEOUT_MILLIS
        deadlineElapsedMillis = SystemClock.elapsedRealtime() + duration
        val onTimeout = Runnable {
            if (requests.values.any { it in pending }) finishWithoutLiveFix()
        }
        timeout = onTimeout
        handler.postDelayed(onTimeout, duration)
        for ((provider, signal) in requests) {
            if (signal !in pending) continue
            try {
                if (provider == LocationManager.GPS_PROVIDER) {
                    requestGps(manager, signal, started)
                } else {
                    val parameters = LocationRequest.Builder(0L)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                        .setDurationMillis(CURRENT_TIMEOUT_MILLIS)
                        .build()
                    manager.getCurrentLocation(provider, parameters, signal, activity.mainExecutor) { fix ->
                        val fresh = fix?.takeIf {
                            it.hasValidCoordinates() && isRecentMapFix(it.elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos())
                        }
                        received(signal, fresh, precise)
                    }
                }
            } catch (_: SecurityException) {
                received(signal, null, precise)
            } catch (_: IllegalArgumentException) {
                // A provider can disappear between enumeration and the request.
                received(signal, null, precise)
            }
        }
    }

    @SuppressLint("MissingPermission") // Called only with an enabled GPS provider and a precise grant.
    private fun requestGps(manager: LocationManager, signal: CancellationSignal, started: Long) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                // A subscription may deliver a historical sample before the first new satellite fix.
                val fresh = isGpsFixFromRequest(location.elapsedRealtimeNanos, started, SystemClock.elapsedRealtimeNanos())
                if (location.hasValidCoordinates() && fresh) {
                    received(signal, location, requestedPrecise = true)
                }
            }

            override fun onProviderDisabled(provider: String) {
                received(signal, null, requestedPrecise = true)
            }
        }
        signal.setOnCancelListener { manager.removeUpdates(listener) }
        val parameters = LocationRequest.Builder(1_000L)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setDurationMillis(GPS_TIMEOUT_MILLIS)
            .build()
        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, parameters, activity.mainExecutor, listener)
    }

    private fun received(signal: CancellationSignal, fix: Location?, requestedPrecise: Boolean) {
        if (!pending.remove(signal)) return
        signal.cancel()
        if (SystemClock.elapsedRealtime() >= deadlineElapsedMillis) {
            finishWithoutLiveFix()
        } else if (fix != null && (!requestedPrecise || hasPermission(ACCESS_FINE_LOCATION))) {
            cancelPending()
            button.isEnabled = true
            if (availableManager() != null) showFix(fix, cached = false)
        } else if (pending.isEmpty()) {
            finishWithoutLiveFix()
        }
    }

    private fun finishWithoutLiveFix() {
        cancelPending()
        button.isEnabled = true
        showRecentFixOrFailure()
    }

    @SuppressLint("MissingPermission") // Read the platform's permission-filtered cache with the current grant.
    private fun showRecentFixOrFailure() {
        val manager = availableManager() ?: return
        val precise = hasPermission(ACCESS_FINE_LOCATION)
        val providers = buildList {
            add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (precise) add(LocationManager.GPS_PROVIDER)
        }
        val fixes = providers.mapNotNull { provider ->
            try {
                if (manager.isProviderEnabled(provider)) manager.getLastKnownLocation(provider) else null
            } catch (_: IllegalArgumentException) {
                null // The provider disappeared.
            } catch (_: SecurityException) {
                null // The grant changed while reading this provider.
            }
        }
        val now = SystemClock.elapsedRealtimeNanos()
        val newest = fixes.filter { it.hasValidCoordinates() && isRecentMapFix(it.elapsedRealtimeNanos, now) }
            .maxByOrNull { it.elapsedRealtimeNanos }
        if (availableManager() == null) return
        if (newest != null && (!precise || hasPermission(ACCESS_FINE_LOCATION))) {
            showFix(newest, cached = true)
        } else {
            message(activity.getString(R.string.location_unavailable))
        }
    }

    private fun showFix(fix: Location, cached: Boolean) {
        val clock = DateFormat.getTimeFormat(activity).format(Date(fix.time))
        val label = if (hasPermission(ACCESS_FINE_LOCATION)) R.string.location_fix else R.string.location_approximate_fix
        var description = activity.getString(label, clock)
        if (cached) description = activity.getString(R.string.location_recent_fix, description)
        if (fix.hasAccuracy() && fix.accuracy.isFinite() && fix.accuracy >= 0f) {
            description = activity.getString(R.string.location_accuracy, description, fix.accuracy.roundToInt())
        }
        if (map.model.mapViewPosition.mapLimit.contains(fix.latitude, fix.longitude)) {
            previousCenter = centerForSavedState(map.model.mapViewPosition.center)
            val point = LatLong(fix.latitude, fix.longitude)
            fixCenter = point
            dot.setLatLong(point)
            dot.requestRedraw()
            map.setCenter(point)
        } else {
            val coordinates = activity.getString(R.string.waypoint_coordinates, fix.latitude, fix.longitude)
            description = activity.getString(R.string.location_outside, description, coordinates)
        }
        message(description)
    }

    // The activity saves its viewport across rotations. Keep the one-shot fix out of that bundle.
    fun centerForSavedState(center: LatLong): LatLong =
        if (center == fixCenter) previousCenter ?: center else center

    private fun message(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    private fun cancelPending() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
        val active = pending.toList()
        pending.clear()
        active.forEach { it.cancel() }
    }

    fun stop() {
        cancelPending()
        button.isEnabled = true
        dot.setLatLong(null)
        dot.requestRedraw()
        status.text = ""
        status.visibility = View.GONE
    }

    companion object {
        const val PERMISSION_REQUEST = 801
        private const val CURRENT_TIMEOUT_MILLIS = 30_000L
        private const val GPS_TIMEOUT_MILLIS = 90_000L
    }
}
