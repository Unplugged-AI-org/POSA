package ai.unplugged.posa

import org.junit.Assert.*
import org.junit.Test
import org.mapsforge.core.model.LatLong
import java.io.File
import java.io.RandomAccessFile

class AdaptiveTrailTest {
    private val start = 100_000_000_000L
    private fun time(seconds: Int) = start + seconds * 1_000_000_000L
    private fun point(north: Double, east: Double = 0.0) =
        LatLong(40.44 + north / 111195.0, -80.0 + east / 84600.0)

    // Two right turns, then a minute at rest. A straight line from start to finish
    // would measure only a third of the route.
    private fun route(pace: Float, motion: Boolean?, speed: Float?, uncertainty: Float?) {
        val recorder = TrailRecorder(start)
        val step = pace * 2.0
        val points = mutableListOf<TrailPoint>()
        for (i in 0..60) {
            val north = minOf(i, 20, 60 - i) * step
            val east = (i - 20).coerceIn(0, 20) * step
            val t = time(i * 2)
            recorder.sample(point(north, east), 4f, t, t, motion, speed, uncertainty)?.let(points::add)
            if (i == 6) assertTrue("No live line", points.size >= 2)
        }
        val meters = points.zipWithNext().sumOf { (a, b) -> a.position.sphericalDistance(b.position) }
        println("pace=$pace motion=$motion speed=$speed uncertainty=$uncertainty expected=${60 * step} measured=$meters points=${points.size} moving=${recorder.movingMs}")
        assertTrue(points.none { it.gapBefore })
        assertEquals(step * 60, meters, step * 1.2)
        assertTrue(recorder.movingMs in 116000L..120000L)
        val moving = recorder.movingMs
        for (i in 61..90) {
            val t = time(i * 2)
            val jitter = if (i % 2 == 0) 9.0 else -6.0
            assertNull(recorder.sample(point(jitter, 20 * step), 5f, t, t, false, speed?.let { 0f }, uncertainty))
        }
        assertEquals(moving, recorder.movingMs)
    }

    @Test fun walkWithStepsOrReliableGps() {
        route(1.4f, true, null, null)
        route(1.4f, false, 1.4f, 0.12f)
    }

    @Test fun cyclingAndDrivingWithQuietAccelerometer() {
        for (pace in listOf(6.7f, 13.4f, 24.6f, 31.3f)) {
            route(pace, false, pace, 0.3f)
            route(pace, false, pace, null)
            route(pace, null, null, null)
        }
    }

    @Test fun stationaryDriftAndOneSpuriousSpeedDoNotOverrideStillness() {
        for (motion in listOf(false, null)) {
            val recorder = TrailRecorder(start)
            val offsets = listOf(0 to 0, -6 to 13, -12 to 1, -4 to 3, -4 to -8, -3 to 4, -10 to 7, -2 to 8)
            repeat(300) { i ->
                val t = time(2 * i)
                val (n, e) = offsets[i % offsets.size]
                val uncertainty = if (i % 10 == 1) 0.1f else 8f
                val fix = recorder.sample(point(n.toDouble(), e.toDouble()), 5f, t, t, motion, 2f, uncertainty)
                if (i > 0) assertNull("Drift at $i, motion=$motion", fix)
            }
            assertEquals(0L, recorder.movingMs)
        }
    }

    @Test fun pixelDeskSizedOffsetsWithBriefFalseMotionOrSpeedStayAtZero() {
        // Match the observed timing and segment lengths. Sensor values are synthetic.
        for (source in listOf("speed", "motion", "uncertainZero")) {
            val recorder = TrailRecorder(start)
            for (t in 0..180 step 2) {
                val spike = t == 90 || t == 176
                val lead = t == 88 || t == 174
                val offset = when {
                    t >= 176 -> -7.78
                    t == 174 -> -5.0
                    t >= 90 -> 8.72
                    t == 88 -> 6.0
                    else -> 0.0
                }
                val motion = spike && source != "speed" || lead && source == "uncertainZero"
                val speed = when {
                    source == "motion" -> null
                    source == "speed" && (spike || lead) -> 1.4f
                    else -> 0f
                }
                val fix = recorder.sample(point(offset), 5f, time(t), time(t), motion, speed,
                    if (source == "uncertainZero") 2f else 0.1f)
                if (t > 0) assertNull("$source at $t", fix)
            }
            assertEquals(0L, recorder.movingMs)
        }
    }

    @Test fun diagnosticsExplainEachDecisionWithoutCoordinates() {
        val log = mutableListOf<String>()
        val recorder = TrailRecorder(start) { log.add(it) }
        recorder.sample(point(0.0), 4f, start, start, false)
        recorder.sample(point(9.0), 4f, time(2), time(2), true, 0f, 1f)
        recorder.sample(point(10.0), 4f, time(4), time(4), false, 1.4f, 0.1f)
        recorder.sample(point(30.0), 30f, time(6), time(6), false)
        assertEquals(4, log.size)
        assertTrue(log[0].contains("saved=true reason=start"))
        assertTrue(log[1].contains("saved=false reason=stationary_speed motion=true"))
        assertTrue(log[2].contains("reason=unconfirmed"))
        assertTrue(log[3].contains("reason=poor_accuracy"))
        assertTrue(log.none { "40.44" in it || "-80.0" in it || "LatLong" in it })
    }

    @Test fun slowWanderAndContradictorySpeedCannotOverrideStillness() {
        val recorder = TrailRecorder(start)
        recorder.sample(point(0.0), 5f, start, start, false)
        for (i in 1..10) {
            val t = time(i * 10)
            assertNull(recorder.sample(point(i * 11.0), 5f, t, t, false))
        }
        for (i in 1..10) {
            val t = time(100 + i * 2)
            val north = if (i % 2 == 0) 0.0 else 14.0
            assertNull(recorder.sample(point(north), 5f, t, t, false, 1.2f, 0.1f))
        }
        assertEquals(0L, recorder.movingMs)
    }

    @Test fun relocationAfterLongStopCannotBecomeARecordedShortcut() {
        val recorder = TrailRecorder(start)
        for (i in 0..30) recorder.sample(point(0.0), 4f, time(2 * i), time(2 * i), false, 0f, 0.1f)
        assertNull(recorder.sample(point(900.0), 4f, time(62), time(62), false, 10f, 0.1f))
        assertTrue(recorder.sample(point(920.0), 4f, time(64), time(64), false, 10f, 0.1f)!!.gapBefore)
    }

    @Test fun trafficLightAndTunnelExcludeIdleTimeAndUnknownDistance() {
        val recorder = TrailRecorder(start)
        fun fix(t: Int, north: Double, speed: Float) =
            recorder.sample(point(north), 4f, time(t), time(t), false, speed, 0.2f)
        fix(0, 0.0, 25f)
        assertFalse(fix(2, 50.0, 25f)!!.gapBefore)
        for (t in 4..62 step 2) assertNull(fix(t, 50.0 + t % 13, 0f))
        assertEquals(2000L, recorder.movingMs)
        fix(64, 100.0, 25f)
        assertFalse(fix(66, 150.0, 25f)!!.gapBefore)
        assertEquals(25f, recorder.speedAt(time(66)))
        assertNull(recorder.speedAt(time(72)))
        assertTrue(recorder.waiting(time(82)))
        fix(86, 650.0, 25f)
        assertTrue(fix(88, 700.0, 25f)!!.gapBefore)
        assertFalse(fix(90, 750.0, 25f)!!.gapBefore)
        assertTrue(recorder.movingMs in 6000L..8000L)
    }

    @Test fun savedMovingTimeSurvivesReopenAndPartialFooterKeepsPoints() {
        val file = File.createTempFile("adaptive", ".bin")
        try {
            val point = TrailPoint(point(0.0), 0, false)
            TrailFile(file).append(point, true)
            TrailFile(file).finish(10000, 6000)
            assertEquals(SavedTrail(listOf(point), 10000, 6000), TrailFile(file).read())
            RandomAccessFile(file, "rw").use { it.setLength(file.length() - 8) }
            assertEquals(SavedTrail(listOf(point), null), TrailFile(file).read())
        } finally {
            file.delete()
        }
    }
}
