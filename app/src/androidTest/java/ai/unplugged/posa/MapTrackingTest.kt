package ai.unplugged.posa

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class MapTrackingTest {
    @Test
    fun stopIsReachableOnMapAndTrackingStaysOffAfterReopening() {
        // Opt in only on a disposable emulator with Location enabled and permission granted.
        val mode = InstrumentationRegistry.getArguments().getString("trackingNotifications")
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
        try {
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
            prefs.edit().apply {
                for (key in prompts) {
                    if (key in before) putBoolean(key, before[key] as Boolean) else remove(key)
                }
            }.apply()
        }
    }

    private fun ActivityScenario<MapActivity>.awaitStopped() {
        await("Expected tracking to be off") {
            it.findViewById<TextView>(R.id.location_status).text.toString() == it.getString(R.string.map_tracking_stopped)
        }
        onActivity { assertFalse(it.findViewById<Button>(R.id.stop_tracking).isShown) }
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
