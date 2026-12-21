package ai.unplugged.posa

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.GeomagneticField
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.concurrent.TimeUnit

internal data class MapTrackingState(
    val active: Boolean = false,
    val unavailable: Boolean = false,
    val location: Location? = null,
    val heading: MapHeading? = null,
)

class MapTrackingService : Service() {
    private val manager by lazy { getSystemService(LocationManager::class.java) }
    private val listeners = mutableMapOf<String, LocationListener>()
    private val handler = Handler(Looper.getMainLooper())
    private val compass by lazy { MapCompass(this, ::onHeading) }
    private val trail by lazy { TrailStore.get(this) }
    private var stopWatchingTrail: (() -> Unit)? = null
    private var recording = false
    private var running = false
    private var precise = false
    private var locationEnabled = false
    private var currentFix: Location? = null
    private var declination = 0f
    private var magneticHeading: MapHeading? = null
    private var fixes = 0L
    private var headings = 0L
    private var lastFixNanos = 0L
    private var lastHeadingNanos = 0L
    private val expireFix = Runnable {
        currentFix = null
        publishState()
    }
    private val expireHeading = Runnable {
        magneticHeading = null
        publishState()
    }
    private val providerChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updateProviders()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission") // Updates the existing foreground notification, including when hidden.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        starting = false
        if (intent?.action == STOP) {
            finishTracking()
            return START_NOT_STICKY
        }
        if (!hasLocationPermission(this)) {
            finishTracking()
            return START_NOT_STICKY
        }
        if (!running) {
            val notification = notification()
            try {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } catch (_: SecurityException) {
                // A while-in-use grant can change between the visible Map and foreground promotion.
                finishTracking(unavailable = true)
                return START_NOT_STICKY
            } catch (_: IllegalStateException) {
                // Also covers ForegroundServiceStartNotAllowedException on Android 12 and later.
                finishTracking(unavailable = true)
                return START_NOT_STICKY
            }
            running = true
            stopWatchingTrail = trail.observe {
                val active = trail.recorder != null
                if (active != recording) {
                    recording = active
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification())
                }
            }
            val changes = IntentFilter(LocationManager.MODE_CHANGED_ACTION).apply {
                addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            }
            // Both actions are protected Android system broadcasts.
            registerReceiver(providerChanges, changes)
            updateProviders()
            if (running) compass.start()
        } else {
            // My location can retry an unavailable provider without replacing the compass session.
            updateProviders()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.tracking_channel), NotificationManager.IMPORTANCE_LOW))
        val openMap = PendingIntent.getActivity(this, 0, Intent(this, MapActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, MapTrackingService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tracking)
            .setContentTitle(getString(if (recording) R.string.trail_notification else R.string.tracking_title))
            .setContentText(getString(R.string.tracking_notification))
            .setContentIntent(openMap)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .addAction(Notification.Action.Builder(null, getString(R.string.tracking_stop), stop).build())
            .build()
    }

    private fun updateProviders() {
        if (!running) return
        val locationManager = manager
        locationEnabled = locationManager?.isLocationEnabled == true
        if (!hasLocationPermission(this) || !locationEnabled) {
            // Turning Location back on must not silently resume a previous session.
            finishTracking()
            return
        }
        val fine = checkSelfPermission(ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val providers = buildSet {
            if (locationManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                    add(LocationManager.FUSED_PROVIDER)
                } else if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
                if (fine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            }
        }
        if (listeners.keys != providers || fine != precise) {
            removeLocationUpdates()
            precise = fine
            if (!fine) trail.stop()
            val started = SystemClock.elapsedRealtimeNanos()
            if (locationManager != null) providers.forEach { subscribe(locationManager, it, started) }
        }
        publishState()
    }

    @SuppressLint("MissingPermission") // updateProviders checks coarse and fine before choosing providers.
    private fun subscribe(locationManager: LocationManager, provider: String, started: Long) {
        val listener = object : LocationListener {
            override fun onLocationChanged(fix: Location) {
                if (listeners[provider] !== this) return
                if (!hasLocationPermission(this@MapTrackingService) ||
                    precise != (checkSelfPermission(ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)) {
                    updateProviders()
                    return
                }
                val now = SystemClock.elapsedRealtimeNanos()
                val timestamp = fix.elapsedRealtimeNanos
                if (fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0) return
                // A fused update can share a timestamp with GPS. Record GPS independently.
                if (provider == LocationManager.GPS_PROVIDER && timestamp >= started) trail.accept(fix, now)
                if (!isNextFollowFix(timestamp, started, lastFixNanos, now)) return
                currentFix = fix
                lastFixNanos = timestamp
                fixes++
                val altitude = if (fix.hasAltitude() && fix.altitude.isFinite()) fix.altitude.toFloat() else 0f
                declination = GeomagneticField(fix.latitude.toFloat(), fix.longitude.toFloat(), altitude, System.currentTimeMillis()).declination
                scheduleExpiry(expireFix, timestamp, MAX_FIX_AGE_NANOS, now)
                publishState()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val request = LocationRequest.Builder(UPDATE_INTERVAL_MS)
                    .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
                locationManager.requestLocationUpdates(provider, request, mainExecutor, listener)
            } else {
                locationManager.requestLocationUpdates(provider, UPDATE_INTERVAL_MS, 0f, mainExecutor, listener)
            }
            listeners[provider] = listener
        } catch (_: SecurityException) {
            // The permission changed while registering.
        } catch (_: IllegalArgumentException) {
            // The provider disappeared while registering.
        }
    }

    private fun onHeading(sample: MapHeading?) {
        if (!running) return
        if (!hasLocationPermission(this)) {
            finishTracking()
            return
        }
        if (sample == null && magneticHeading == null) return
        magneticHeading = sample
        handler.removeCallbacks(expireHeading)
        if (sample != null) {
            headings++
            lastHeadingNanos = sample.elapsedRealtimeNanos
            scheduleExpiry(expireHeading, lastHeadingNanos, HEADING_MAX_AGE_NANOS, SystemClock.elapsedRealtimeNanos())
        }
        publishState()
    }

    private fun scheduleExpiry(action: Runnable, timestamp: Long, maxAge: Long, now: Long) {
        handler.removeCallbacks(action)
        handler.postDelayed(action, TimeUnit.NANOSECONDS.toMillis((maxAge - (now - timestamp)).coerceAtLeast(0L)) + 1)
    }

    private fun publishState() {
        if (!running) return
        val now = SystemClock.elapsedRealtimeNanos()
        val fix = currentFix?.takeIf { isRecentMapFix(it.elapsedRealtimeNanos, now) }
        val heading = magneticHeading?.takeIf { freshHeading(it.elapsedRealtimeNanos, now) }?.let {
            if (fix == null) it else it.copy(degrees = normalizedDegrees(it.degrees + declination), trueNorth = true)
        }
        publish(MapTrackingState(
            active = true,
            unavailable = locationEnabled && listeners.isEmpty(),
            location = fix,
            heading = heading,
        ))
    }

    private fun removeLocationUpdates() {
        listeners.values.forEach { manager?.removeUpdates(it) }
        listeners.clear()
        handler.removeCallbacks(expireFix)
        currentFix = null
    }

    private fun releaseTracking() {
        if (!running) return
        stopWatchingTrail?.invoke()
        stopWatchingTrail = null
        trail.stop()
        recording = false
        running = false
        unregisterReceiver(providerChanges)
        removeLocationUpdates()
        compass.stop()
        handler.removeCallbacks(expireHeading)
        magneticHeading = null
    }

    private fun finishTracking(unavailable: Boolean = false) {
        releaseTracking()
        publish(MapTrackingState(unavailable = unavailable))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running) {
            releaseTracking()
            publish(MapTrackingState())
        }
        super.onDestroy()
    }

    override fun dump(fd: FileDescriptor, writer: PrintWriter, args: Array<out String>) {
        writer.println("active=$running locationEnabled=$locationEnabled providers=${listeners.keys.joinToString()}")
        writer.println("acceptedFixes=$fixes lastFixElapsedNanos=$lastFixNanos")
        writer.println("acceptedHeadings=$headings lastHeadingElapsedNanos=$lastHeadingNanos")
    }

    companion object {
        private const val CHANNEL = "map_tracking"
        private const val STOP = "ai.unplugged.posa.STOP_MAP_TRACKING"
        private const val NOTIFICATION_ID = 921
        private const val UPDATE_INTERVAL_MS = 2_000L
        internal var starting = false
            private set
        private var state = MapTrackingState()
        private val observers = mutableSetOf<(MapTrackingState) -> Unit>()

        private fun hasLocationPermission(context: Context) =
            context.checkSelfPermission(ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Main-thread snapshot for one search. Reading the origin never starts a tracking session. */
        internal fun freshLocation(context: Context): Location? {
            if (!state.active || state.unavailable || !hasLocationPermission(context) ||
                context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true) return null
            val fix = state.location ?: return null
            if (!isRecentMapFix(fix.elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos())) return null
            return Location(fix)
        }

        /** Call only from the visible Map. All service state and observers run on the main looper. */
        internal fun start(context: Context): Boolean {
            if (starting || (state.active && !state.unavailable)) return true
            if (!hasLocationPermission(context) || context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true) return false
            starting = true
            return try {
                context.startForegroundService(Intent(context, MapTrackingService::class.java))
                true
            } catch (_: SecurityException) {
                starting = false
                false
            } catch (_: IllegalStateException) {
                starting = false
                false
            }
        }

        internal fun recordTrail(context: Context): Boolean {
            if (!state.active || state.unavailable ||
                context.checkSelfPermission(ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
                context.getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) != true
            ) return false
            val trail = TrailStore.get(context)
            trail.start()
            return trail.recorder != null
        }

        internal fun stop(context: Context) {
            if (state.active) context.startService(Intent(context, MapTrackingService::class.java).setAction(STOP))
        }

        internal fun observe(observer: (MapTrackingState) -> Unit): () -> Unit {
            observers.add(observer)
            val now = SystemClock.elapsedRealtimeNanos()
            observer(state.copy(
                location = state.location?.takeIf { isRecentMapFix(it.elapsedRealtimeNanos, now) },
                heading = state.heading?.takeIf { freshHeading(it.elapsedRealtimeNanos, now) },
            ))
            return { observers.remove(observer) }
        }

        private fun publish(next: MapTrackingState) {
            state = next
            observers.toList().forEach { it(next) }
        }
    }
}
