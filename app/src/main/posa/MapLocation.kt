package ai.unplugged.posa

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.TextView
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.view.InputListener
import java.util.Date
import kotlin.math.roundToInt

internal const val MAX_FIX_AGE_NANOS = 30_000_000_000L

internal fun isRecentMapFix(fixElapsedNanos: Long, nowElapsedNanos: Long): Boolean =
    fixElapsedNanos > 0 && fixElapsedNanos <= nowElapsedNanos &&
        nowElapsedNanos - fixElapsedNanos <= MAX_FIX_AGE_NANOS

internal fun isNextFollowFix(fixNanos: Long, startNanos: Long, previousNanos: Long, nowNanos: Long): Boolean =
    fixNanos >= startNanos && fixNanos > previousNanos && isRecentMapFix(fixNanos, nowNanos)

internal class MapLocation(
    private val activity: MapActivity,
    private val map: MapView,
    followInitially: Boolean,
    private var newMapEntry: Boolean,
    private val canMoveCamera: () -> Boolean,
) {
    private val status = activity.findViewById<TextView>(R.id.location_status)
    private val notice = activity.findViewById<TextView>(R.id.tracking_notice)
    private val locationButton = activity.findViewById<Button>(R.id.my_location)
    private val stopTracking = activity.findViewById<Button>(R.id.stop_tracking)
    private val manager = activity.getSystemService(LocationManager::class.java)
    private val preferences = activity.getSharedPreferences("map_location", Context.MODE_PRIVATE)
    private val marker = MapUserMarker(activity.resources.displayMetrics.density)
    private var visible = false
    private var timeFormat = DateFormat.getTimeFormat(activity)
    private var permitted = false
    private var precise = false
    private var locationEnabled = false
    private var notificationVisible = true
    private var startFailed = false
    private var state: MapTrackingState? = null
    private var unsubscribe: (() -> Unit)? = null
    private var shownFixNanos = 0L
    private var pendingRecenter = false
    private var fixCenter: LatLong? = null
    private var previousCenter: LatLong? = null
    var followCamera = followInitially
        private set
    val canShowInitialWaypoint get() = fixCenter == null && followCamera

    private val providerChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    init {
        map.addLayer(marker)
        map.addInputListener(object : InputListener {
            override fun onMoveEvent() = browseMap()
            override fun onZoomEvent() = Unit
        })
        stopTracking.setOnClickListener { MapTrackingService.stop(activity) }
        locationButton.setOnClickListener {
            followCamera = true
            pendingRecenter = true
            refresh(userRequested = true)
        }
    }

    fun browseMap() {
        pendingRecenter = false
        followCamera = false
    }

    fun start() {
        if (visible) return
        visible = true
        activity.registerReceiver(providerChanges, IntentFilter(LocationManager.MODE_CHANGED_ACTION).apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        })
        unsubscribe = MapTrackingService.observe {
            state = it
            // The initial snapshot is synchronous. Refresh grants before rendering it.
            if (unsubscribe != null) render()
        }
        refresh()
    }

    // Map relinquishes its UI observer. The service continues to own its location session.
    fun stop() {
        if (!visible) return
        visible = false
        activity.unregisterReceiver(providerChanges)
        unsubscribe?.invoke()
        unsubscribe = null
        state = null
        shownFixNanos = 0L
        marker.show(null, null)
    }

    private fun hasPermission(permission: String) =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun refresh(userRequested: Boolean = false) {
        if (!visible) return
        permitted = hasPermission(ACCESS_COARSE_LOCATION)
        precise = hasPermission(ACCESS_FINE_LOCATION)
        locationEnabled = manager?.isLocationEnabled == true
        timeFormat = DateFormat.getTimeFormat(activity)
        val notifications = activity.getSystemService(NotificationManager::class.java)
        notificationVisible = notifications?.areNotificationsEnabled() == true &&
            notifications.getNotificationChannel(MapTrackingService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        if (!permitted) {
            render()
            val prompted = preferences.getBoolean("prompted", false)
            if (!prompted || userRequested) {
                if (prompted && !activity.shouldShowRequestPermissionRationale(ACCESS_COARSE_LOCATION)) {
                    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName)))
                } else {
                    preferences.edit().putBoolean("prompted", true).apply()
                    activity.requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), PERMISSION_REQUEST)
                }
            }
            return
        }
        val tracking = state
        val automaticStartAllowed = tracking?.stoppedByUser != true && tracking?.unavailable != true
        if (locationEnabled && (tracking?.active == true || newMapEntry || userRequested || automaticStartAllowed)) {
            val needsStart = tracking?.active != true || (userRequested && tracking.unavailable)
            startFailed = needsStart && !MapTrackingService.start(activity)
            if (!startFailed) {
                newMapEntry = false
                requestNotificationsOnce()
            }
        }
        render()
    }

    private fun requestNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33 || hasPermission(POST_NOTIFICATIONS) ||
            preferences.getBoolean("notification_prompted", false)) return
        preferences.edit().putBoolean("notification_prompted", true).apply()
        activity.requestPermissions(arrayOf(POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
    }

    private fun render() {
        if (!visible) return
        val tracking = state
        val fix = tracking?.location?.takeIf { isRecentMapFix(it.elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos()) }
        val message = when {
            !permitted -> R.string.location_denied
            !locationEnabled -> R.string.location_off
            tracking?.stoppedByUser == true -> R.string.map_tracking_stopped
            startFailed || tracking?.unavailable == true -> R.string.location_unavailable
            tracking?.active != true || fix == null -> R.string.follow_waiting
            else -> {
                showFix(fix, tracking.heading)
                null
            }
        }
        if (message != null) {
            shownFixNanos = 0L
            marker.show(null, null)
            status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setText(status, activity.getString(message))
        }
        // During a healthy session the tap moves the camera using the observed fix.
        val trackingAvailable = permitted && locationEnabled && tracking?.active == true && !tracking.unavailable
        setText(locationButton, activity.getString(if (trackingAvailable) R.string.map_recenter else R.string.my_location))
        val note = when {
            !permitted -> R.string.map_tracking_permission_note
            tracking?.active != true -> null
            !notificationVisible -> R.string.map_tracking_no_notification
            else -> R.string.map_tracking_notification
        }
        if (note == null) notice.visibility = View.GONE else setText(notice, activity.getString(note))
        stopTracking.visibility = if (tracking?.active == true && !notificationVisible) View.VISIBLE else View.GONE
    }

    private fun showFix(fix: Location, heading: MapHeading?) {
        val clock = timeFormat.format(Date(fix.time))
        val label = if (precise) R.string.location_fix else R.string.location_approximate_fix
        var description = activity.getString(label, clock)
        if (fix.hasAccuracy() && fix.accuracy.isFinite() && fix.accuracy >= 0f) {
            description = activity.getString(R.string.location_accuracy, description, fix.accuracy.roundToInt())
        }
        val direction = heading?.degrees?.takeIf(Float::isFinite)?.roundToInt()?.mod(360)
        if (direction != null) {
            val format = if (heading.trueNorth) R.string.map_facing_true else R.string.map_facing_magnetic
            description = activity.getString(format, description, direction)
        }
        if (map.model.mapViewPosition.mapLimit.contains(fix.latitude, fix.longitude)) {
            val point = LatLong(fix.latitude, fix.longitude)
            marker.show(point, direction)
            val newFixCanMoveCamera = shownFixNanos != fix.elapsedRealtimeNanos && canMoveCamera()
            if (followCamera && (pendingRecenter || newFixCanMoveCamera)) {
                pendingRecenter = false
                val center = map.model.mapViewPosition.center
                previousCenter = centerForSavedState(center)
                fixCenter = point
                if (center != point) map.setCenter(point)
            }
        } else {
            marker.show(null, null)
            val coordinates = activity.getString(R.string.waypoint_coordinates, fix.latitude, fix.longitude)
            description = activity.getString(R.string.location_outside, description, coordinates)
        }
        shownFixNanos = fix.elapsedRealtimeNanos
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
        setText(status, description)
    }

    private fun setText(view: TextView, value: String) {
        if (view.text != value) view.text = value
        view.visibility = View.VISIBLE
    }

    fun centerForSavedState(center: LatLong): LatLong =
        if (center == fixCenter) previousCenter ?: center else center

    companion object {
        const val PERMISSION_REQUEST = 801
        const val NOTIFICATION_REQUEST = 802
    }
}
