package ai.unplugged.posa

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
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
import android.widget.Toast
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

internal enum class LocationEvent { REFRESH, TAP, TAP_RESULT }
internal enum class TrackingConsent { UNDECIDED, DECLINED, ACCEPTED }
internal enum class LocationAction { WAIT, DISCLOSE, REQUEST, OFFER_APP_SETTINGS, OFFER_LOCATION_SETTINGS, TRACK }

// Refresh attaches to a running session. Only a user action can start a new one.
internal fun locationAction(
    event: LocationEvent,
    permitted: Boolean,
    locationEnabled: Boolean,
    consent: TrackingConsent,
    showRationale: Boolean,
): LocationAction = when {
    consent != TrackingConsent.ACCEPTED -> when {
        event == LocationEvent.TAP -> LocationAction.DISCLOSE
        event == LocationEvent.REFRESH && consent == TrackingConsent.UNDECIDED -> LocationAction.DISCLOSE
        else -> LocationAction.WAIT
    }
    event == LocationEvent.REFRESH -> LocationAction.WAIT
    permitted -> if (locationEnabled) LocationAction.TRACK else LocationAction.OFFER_LOCATION_SETTINGS
    event == LocationEvent.TAP -> LocationAction.REQUEST
    showRationale -> LocationAction.WAIT
    else -> LocationAction.OFFER_APP_SETTINGS
}

internal class MapLocation(
    private val activity: MapActivity,
    private val map: MapView,
    followInitially: Boolean,
    private val covers: (Double, Double) -> Boolean = { lat, lon -> map.model.mapViewPosition.mapLimit.contains(lat, lon) },
    private val canMoveCamera: () -> Boolean,
) {
    private val status = activity.findViewById<TextView>(R.id.location_status)
    private val notice = activity.findViewById<TextView>(R.id.tracking_notice)
    private val locationButton = activity.findViewById<Button>(R.id.my_location)
    private val locationHelp = activity.findViewById<Button>(R.id.location_help)
    private val stopTracking = activity.findViewById<Button>(R.id.stop_tracking)
    private val manager = activity.getSystemService(LocationManager::class.java)
    private val preferences = activity.getSharedPreferences("map_location", Context.MODE_PRIVATE)
    // A system permission or a prompt in an older version is not consent to ongoing tracking.
    private val consent: TrackingConsent
        get() = when {
            !preferences.contains(CONSENT) -> TrackingConsent.UNDECIDED
            preferences.getBoolean(CONSENT, false) -> TrackingConsent.ACCEPTED
            else -> TrackingConsent.DECLINED
        }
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
    private var requestedByTap = false
    private var consentPrompt: AlertDialog? = null
    private var settingsPrompt: AlertDialog? = null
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
        locationHelp.setOnClickListener { offerSettings(LocationAction.OFFER_APP_SETTINGS) }
        locationButton.setOnClickListener {
            followCamera = true
            pendingRecenter = true
            refresh(LocationEvent.TAP)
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
        consentPrompt?.dismiss()
        consentPrompt = null
        settingsPrompt?.dismiss()
        settingsPrompt = null
        activity.unregisterReceiver(providerChanges)
        unsubscribe?.invoke()
        unsubscribe = null
        state = null
        shownFixNanos = 0L
        marker.show(null, null)
    }

    private fun hasPermission(permission: String) =
        activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun onPermissionResult(answered: Boolean) {
        val fromTap = requestedByTap && answered
        requestedByTap = false
        refresh(if (fromTap) LocationEvent.TAP_RESULT else LocationEvent.REFRESH)
    }

    fun refresh(event: LocationEvent = LocationEvent.REFRESH) {
        if (!visible) return
        permitted = hasPermission(ACCESS_COARSE_LOCATION)
        if (permitted) locationHelp.visibility = View.GONE
        precise = hasPermission(ACCESS_FINE_LOCATION)
        locationEnabled = manager?.isLocationEnabled == true
        timeFormat = DateFormat.getTimeFormat(activity)
        val notifications = activity.getSystemService(NotificationManager::class.java)
        notificationVisible = notifications?.areNotificationsEnabled() == true &&
            notifications.getNotificationChannel(MapTrackingService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        val action = locationAction(
            event, permitted, locationEnabled,
            consent = consent,
            showRationale = event == LocationEvent.TAP_RESULT &&
                activity.shouldShowRequestPermissionRationale(ACCESS_COARSE_LOCATION),
        )
        when (action) {
            LocationAction.DISCLOSE -> offerTracking()
            LocationAction.REQUEST -> {
                requestedByTap = true
                activity.requestPermissions(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION), PERMISSION_REQUEST)
            }
            LocationAction.OFFER_APP_SETTINGS -> {
                // Android can return the same denial for Back as for a blocked prompt.
                // Let the user keep browsing or explicitly open the help dialog.
                locationHelp.visibility = View.VISIBLE
            }
            LocationAction.OFFER_LOCATION_SETTINGS -> offerSettings(action)
            LocationAction.TRACK -> {
                startFailed = !MapTrackingService.start(activity)
                if (!startFailed) requestNotificationsOnce()
            }
            LocationAction.WAIT -> Unit
        }
        render()
    }

    private fun offerTracking() {
        if (consentPrompt?.isShowing == true || activity.isFinishing || activity.isDestroyed) return
        fun decide(allow: Boolean) {
            preferences.edit().putBoolean(CONSENT, allow).apply()
            if (allow) refresh(LocationEvent.TAP)
        }
        consentPrompt = AlertDialog.Builder(activity)
            .setTitle(R.string.map_consent_title)
            .setMessage(R.string.map_consent_message)
            .setPositiveButton(R.string.map_start_tracking) { _, _ -> decide(true) }
            .setNegativeButton(R.string.map_without_location) { _, _ -> decide(false) }
            .setOnCancelListener { decide(false) }
            .show()
    }

    private fun offerSettings(action: LocationAction) {
        if (settingsPrompt?.isShowing == true || activity.isFinishing || activity.isDestroyed) return
        val permission = action == LocationAction.OFFER_APP_SETTINGS
        val message = if (permission) R.string.map_permission_help else R.string.map_location_help
        settingsPrompt = AlertDialog.Builder(activity)
            .setTitle(if (permission) R.string.map_permission_title else R.string.map_location_title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.map_open_settings) { _, _ ->
                val intent = if (permission) {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName))
                } else Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                try {
                    activity.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
                }
            }.show()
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
            startFailed || tracking?.unavailable == true -> R.string.location_unavailable
            tracking?.active != true && !MapTrackingService.starting -> R.string.map_tracking_stopped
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
        val trackingAvailable = permitted && locationEnabled && tracking?.active == true && !tracking.unavailable && fix != null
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
        if (covers(fix.latitude, fix.longitude)) {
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
        private const val CONSENT = "tracking_consent"
        const val PERMISSION_REQUEST = 801
        const val NOTIFICATION_REQUEST = 802
    }
}
