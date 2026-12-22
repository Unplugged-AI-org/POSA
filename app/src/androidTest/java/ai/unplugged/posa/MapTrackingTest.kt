package ai.unplugged.posa

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.mapsforge.core.model.LatLong
import org.mapsforge.map.android.view.MapView

class MapTrackingTest {
    @Test
    fun stopIsReachableOnMapAndTrackingStaysOffAfterReopening() {
        // Opt in only on a disposable emulator with Location enabled and permission granted.
        val arguments = InstrumentationRegistry.getArguments()
        val mode = arguments.getString("trackingNotifications")
        assumeTrue("Pass -e trackingNotifications allowed or blocked", mode != null)
        require(mode == "allowed" || mode == "blocked")
        require(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notifications = context.getSystemService(NotificationManager::class.java)!!
        assertEquals("Unexpected notification permission", mode == "allowed", notifications.areNotificationsEnabled())

        // Model an existing tester who already answered both prompts.
        val prefs = context.getSharedPreferences("map_location", Context.MODE_PRIVATE)
        val before = prefs.all
        val prompts = listOf("tracking_consent", "notification_prompted")
        val expectFix = arguments.getString("expectLocationFix").toBoolean()
        // On API 30, emulator "geo fix" can report wall time as elapsed time.
        // Use a framework test provider there so production freshness checks still apply.
        val mockGps = if (expectFix && Build.VERSION.SDK_INT == 30) {
            context.getSystemService(LocationManager::class.java)!!.apply { installTestGps() }
        } else null
        try {
            mockGps?.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
            prefs.edit().apply { prompts.forEach { putBoolean(it, true) } }.apply()
            ActivityScenario.launchActivityForResult(MapActivity::class.java).use { map ->
                // First open copies and verifies the 271 MB bundled map before location UI exists.
                map.await("Bundled map did not load", timeoutMs = 180_000) {
                    val status = it.findViewById<TextView>(R.id.map_status)
                    assertFalse("Bundled map failed to open", status.text.toString() == it.getString(R.string.map_failed))
                    it.findViewById<Button>(R.id.my_location).isShown
                }
                map.awaitStopped()
                map.onActivity { it.findViewById<Button>(R.id.my_location).performClick() }
                map.await("Tracking did not start") { it.findViewById<TextView>(R.id.tracking_notice).isShown }
                if (expectFix) {
                    // On API 31+ the emulator host supplies the fix.
                    val expected = mockGps?.sendFix()
                    map.await("No fresh location reached Map") {
                        val fix = MapTrackingService.freshLocation(it) ?: return@await false
                        (expected == null || (fix.provider == expected.provider &&
                            fix.elapsedRealtimeNanos == expected.elapsedRealtimeNanos)) &&
                            it.findViewById<Button>(R.id.my_location).text == it.getString(R.string.map_recenter)
                    }
                }
                map.await("Stop tracking is not visible on the active map") {
                    val stop = it.findViewById<Button>(R.id.stop_tracking)
                    stop.isShown && stop.isEnabled && stop.getGlobalVisibleRect(Rect())
                }
                map.onActivity { assertTrue(it.findViewById<Button>(R.id.stop_tracking).performClick()) }
                map.awaitStopped()
            }
            ActivityScenario.launchActivityForResult(MapActivity::class.java).use { it.awaitStopped() }
        } finally {
            context.stopService(Intent(context, MapTrackingService::class.java))
            mockGps?.removeTestProvider(LocationManager.GPS_PROVIDER)
            prefs.edit().apply {
                for (key in prompts) {
                    if (key in before) putBoolean(key, before[key] as Boolean) else remove(key)
                }
            }.apply()
        }
    }

    @Test
    fun adaptiveRoutesRecordLiveAndStopAtRest() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("adaptiveRoutes").toBoolean())
        require(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File(context.noBackupFilesDir, "trail-v1")
        require(!file.exists()) { "Use a clean disposable emulator" }
        val prefs = context.getSharedPreferences("map_location", Context.MODE_PRIVATE)
        require(prefs.all.isEmpty())
        val gps = context.getSystemService(LocationManager::class.java)!!
        gps.installTestGps()
        try {
            gps.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
            prefs.edit().putBoolean("tracking_consent", true).putBoolean("notification_prompted", true).apply()
            ActivityScenario.launchActivityForResult(MapActivity::class.java).use { map ->
                map.await("Map unavailable", 180_000) { it.findViewById<Button>(R.id.my_location).isShown }
                map.onActivity { it.findViewById<Button>(R.id.my_location).performClick() }
                map.await("Tracking unavailable") {
                    it.findViewById<Button>(R.id.stop_tracking).isShown && !TrailStore.get(it).busy
                }
                map.onActivity { assertTrue(MapTrackingService.recordTrail(it)) }
                var north = 0.0
                fun inject(speed: Float, offset: Double = 0.0, uncertainty: Float = 0.15f) {
                    north += speed * 2.1
                    gps.sendFix(north + offset, speed, uncertainty)
                    SystemClock.sleep(2100)
                }
                fun camera(): LatLong {
                    lateinit var center: LatLong
                    map.onActivity {
                        val view = it.findViewById<FrameLayout>(R.id.map_container).getChildAt(0) as MapView
                        center = view.model.mapViewPosition.center
                    }
                    return center
                }
                fun toggleFollow() {
                    map.onActivity {
                        val follow = it.findViewById<Button>(R.id.follow_location)
                        assertTrue(follow.isShown && follow.isEnabled && follow.performClick())
                    }
                }
                fun checkSegment() {
                    map.onActivity {
                        val store = TrailStore.get(it)
                        val status = it.findViewById<TextView>(R.id.trail_status)
                        assertNotNull(store.recorder)
                        assertTrue(status.isShown && status.text.contains("mph"))
                        assertTrue(status.text.contains(trailDistance(store.meters)))
                        assertEquals(north, store.meters, 1.5)
                        assertEquals(0, store.gaps)
                    }
                }
                val first = gps.sendFix(0.0, 1.4f)
                SystemClock.sleep(2100)
                val initial = camera()
                assertTrue(initial.sphericalDistance(LatLong(first.latitude, first.longitude)) < 5)
                repeat(6) { inject(1.4f) }
                checkSegment()
                assertEquals("Walking moved the default camera", initial, camera())

                map.onActivity { assertTrue(it.findViewById<Button>(R.id.my_location).performClick()) }
                val recentered = camera()
                assertTrue("Recenter did not move to the walker", initial.sphericalDistance(recentered) > 5)
                repeat(6) { inject(6.7f) }
                checkSegment()
                assertEquals("Recenter enabled continuous follow", recentered, camera())

                toggleFollow()
                val driveStart = camera()
                repeat(3) { inject(31.3f) }
                val followed = camera()
                assertTrue("Follow did not track the drive", driveStart.sphericalDistance(followed) > 50)
                toggleFollow()
                repeat(3) { inject(31.3f) }
                checkSegment()
                assertEquals("Camera moved after leaving Follow", followed, camera())

                toggleFollow()
                val stopped = camera()
                var panelHeight = 0
                lateinit var recorded: List<TrailPoint>
                map.onActivity {
                    recorded = TrailStore.get(it).points.toList()
                    panelHeight = it.findViewById<TextView>(R.id.trail_status).height
                }
                // Reproduce uncertain speed at rest without losing a line of the status panel.
                for ((index, offset) in listOf(12.0, -8.0, 15.0, 0.0).withIndex()) {
                    inject(0f, offset, if (index % 2 == 0) 20f else 0.15f)
                    assertEquals("Stationary GPS jitter moved the camera", stopped, camera())
                    map.onActivity {
                        assertEquals(
                            "Speed confidence resized the status panel", panelHeight,
                            it.findViewById<TextView>(R.id.trail_status).height,
                        )
                    }
                }
                map.onActivity {
                    assertEquals(north, TrailStore.get(it).meters, 1.5)
                    it.findViewById<Button>(R.id.trail_action).performClick()
                }
                map.await("Trail did not save") { !TrailStore.get(it).busy && TrailStore.get(it).recorder == null }
                val saved = TrailFile(file).read()
                // The first 14 m cycling step may wait for confirmation at the speed change.
                assertTrue(recorded.size >= 15 && recorded.none { it.gapBefore })
                assertEquals("Stationary samples or Stop changed the trail", recorded, saved.points)
                val distance = saved.points.zipWithNext().sumOf { (a, b) -> a.position.sphericalDistance(b.position) }
                assertEquals(north, distance, 1.5)
                assertTrue(saved.movingMs!! in 35000..(saved.durationMs!! - 8000))
                map.onActivity { it.findViewById<Button>(R.id.stop_tracking).performClick() }
                map.awaitStopped()
            }
        } finally {
            context.stopService(Intent(context, MapTrackingService::class.java))
            gps.removeTestProvider(LocationManager.GPS_PROVIDER)
            prefs.edit().clear().apply()
        }
    }

    @Suppress("DEPRECATION") // API 30 predates ProviderProperties.Builder.
    private fun LocationManager.installTestGps() {
        addTestProvider(
            LocationManager.GPS_PROVIDER, false, true, false, false, true, true, true,
            android.location.Criteria.POWER_HIGH, android.location.Criteria.ACCURACY_FINE,
        )
    }

    private fun LocationManager.sendFix(
        north: Double = 0.0, velocity: Float? = null, uncertainty: Float = 0.15f,
    ): Location {
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 40.44068 + north / 111195.0
            if (velocity != null) {
                speed = velocity
                speedAccuracyMetersPerSecond = uncertainty
            }
            longitude = -80.00966
            accuracy = 5f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        setTestProviderLocation(LocationManager.GPS_PROVIDER, fix)
        return fix
    }

    private fun ActivityScenario<MapActivity>.awaitStopped() {
        await("Expected tracking to be off") {
            it.findViewById<TextView>(R.id.location_status).text.toString() == it.getString(R.string.map_tracking_stopped)
        }
        onActivity {
            assertFalse(it.findViewById<Button>(R.id.stop_tracking).isShown)
            assertNull(MapTrackingService.freshLocation(it))
        }
    }

    private fun ActivityScenario<MapActivity>.await(
        message: String,
        timeoutMs: Long = 20_000,
        ready: (MapActivity) -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        do {
            var done = false
            onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError(message)
    }
}
