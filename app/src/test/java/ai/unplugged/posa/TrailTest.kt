package ai.unplugged.posa

import org.junit.Assert.*
import org.junit.Test
import org.mapsforge.core.model.LatLong
import java.io.File

class TrailTest {
    private val second = 1_000_000_000L
    private val start = 100 * second
    private val origin = LatLong(40.44, -80.0)
    private val turn = LatLong(40.4401, -80.0)
    private val recorder = TrailRecorder(start)

    @Test fun onlyFreshAccurateOrderedSamplesCanSetTheStart() {
        assertNull(recorder.sample(origin, 2f, start - 1, start, true))
        assertNull(recorder.sample(origin, 2f, start + 1, start, true))
        assertNull(recorder.sample(origin, 2f, start, start + 15 * second, true))
        assertNull(recorder.sample(origin, Float.NaN, start, start, true))
        assertNull(recorder.sample(origin, 26f, start, start, true))
        assertTrue(recorder.waiting(start))
        assertEquals(TrailPoint(origin, 0, false), recorder.sample(origin, 5f, start, start, true))
        assertNull(recorder.sample(turn, 2f, start, start, true))
    }

    @Test fun stationaryFixesKeepContinuityButAnOutageBreaksTheLine() {
        fun fix(t: Long, position: LatLong, accuracy: Float = 4f) =
            recorder.sample(position, accuracy, start + t * second, start + t * second, true)
        fix(0, origin)
        assertNull(fix(12, LatLong(40.44001, -80.0)))
        assertFalse(fix(18, turn)!!.gapBefore)
        assertNull(fix(29, origin, 50f))
        assertTrue(recorder.waiting(start + 33 * second))
        assertTrue(fix(33, origin)!!.gapBefore)
        assertFalse(fix(40, turn)!!.gapBefore)
        assertTrue(fix(42, LatLong(40.45, -80.0))!!.gapBefore)
    }

    @Test fun pixelDeskOffsetsDoNotCreateDistanceOrEraseAnOutage() {
        val window = MotionWindow()
        // Rounded offsets in metres from the stationary Pixel, translated to a test origin.
        val offsets = listOf(0 to 0, -6 to 13, -12 to 1, -4 to 3, -4 to -8, -3 to 4, -10 to 7, -2 to 8)
        val times = listOf(0, 32, 44, 70, 188, 202, 244, 286)
        val saved = offsets.mapIndexedNotNull { i, (north, east) ->
            val t = start + times[i] * second
            window.sample(t, 9.81)
            val point = LatLong(origin.latitude + north / 111195.0, origin.longitude + east / 84600.0)
            recorder.sample(point, 5f, t, t, window.moving(t))
        }
        assertEquals(listOf(TrailPoint(origin, 0, false)), saved)
        assertFalse(recorder.waiting(start + 287 * second))
        val walk = start + 288 * second
        assertTrue(recorder.sample(turn, 4f, walk, walk, true)!!.gapBefore)
    }

    @Test fun singleBumpIsIgnoredAndWalkingExpiresWhenStill() {
        val motion = MotionWindow()
        assertNull(motion.moving(start))
        for (i in 0..100) {
            val t = start + i * 50_000_000L
            motion.sample(t, if (i == 5) 11.0 else 9.81)
            assertEquals(false, motion.moving(t))
        }
        for (i in 101..120) motion.sample(start + i * 50_000_000L, if (i % 2 == 0) 10.6 else 9.0)
        assertEquals(true, motion.moving(start + 6 * second))
        for (i in 121..220) motion.sample(start + i * 50_000_000L, 9.81)
        assertEquals(false, motion.moving(start + 11 * second))
        assertNull(motion.moving(start + 13 * second))
    }

    @Test fun simulatedWalkRecordsATurnThenStopsAddingDistanceAtRest() {
        val motion = MotionWindow()
        val saved = mutableListOf<TrailPoint>()
        for (i in 0..800) {
            val t = start + i * 50_000_000L
            val walking = i in 1..400
            val acceleration = if (!walking) 9.81 else 9.81 + kotlin.math.sin(i * Math.PI / 5)
            motion.sample(t, acceleration)
            if (i % 40 != 0) continue
            val north = minOf(10.0, i / 20.0)
            val east = (i / 20.0 - 10).coerceIn(0.0, 10.0)
            val drift = if (i >= 500) 12.0 else 0.0
            val position = LatLong(origin.latitude + (north + drift) / 111195.0, origin.longitude + east / 84600.0)
            recorder.sample(position, 4f, t, t, motion.moving(t))?.let { saved += it }
        }
        assertTrue(saved.size >= 5)
        assertTrue(saved.none { it.gapBefore || it.elapsedMs > 20_000 })
        val distance = saved.zipWithNext().sumOf { (a, b) -> a.position.sphericalDistance(b.position) }
        assertTrue(distance in 16.0..21.0)
    }

    @Test fun missingMotionSensorRequiresProgressAndRejectsStationarySpeed() {
        fun fix(i: Int, speed: Float?): TrailPoint? {
            val t = start + i * second
            return recorder.sample(LatLong(origin.latitude + i * 0.00005, origin.longitude), 4f, t, t, null, speed)
        }
        assertNotNull(fix(0, null))
        assertNull(fix(1, 0f))
        assertNull(fix(2, null))
        assertNotNull(fix(3, null))
    }

    @Test fun imperialUnitsChangeAtOneTenthOfAMile() {
        assertEquals("0 ft", trailDistance(0.0))
        assertEquals("93 ft", trailDistance(28.33))
        assertEquals("525 ft", trailDistance(160.0))
        assertEquals("0.10 mi", trailDistance(160.9344))
        assertEquals("0.55 mi", trailDistance(888.7))
        assertEquals("1.00 mi", trailDistance(1609.344))
    }

    @Test fun savedDurationIncludesFinalPauseAndDoesNotAddAPoint() {
        val file = File.createTempFile("duration", ".bin")
        try {
            val point = TrailPoint(origin, 2345, false)
            TrailFile(file).append(point, first = true)
            assertNull(TrailFile(file).read().durationMs)
            TrailFile(file).finish(1172000)
            assertEquals(SavedTrail(listOf(point), 1172000), TrailFile(file).read())
            java.io.RandomAccessFile(file, "rw").use { it.setLength(file.length() - 1) }
            assertEquals(SavedTrail(listOf(point), null), TrailFile(file).read())
            TrailFile(file).append(point, first = true)
            assertNull(TrailFile(file).read().durationMs)
        } finally {
            file.delete()
        }
    }

    @Test fun offlineReplayRetainsSegmentsThroughATornFinalWriteAndClear() {
        val file = File.createTempFile("trail", ".bin")
        try {
            val points = listOf(TrailPoint(origin, 2000, false), TrailPoint(turn, 20000, true))
            points.forEach(TrailFile(file)::append)
            file.appendBytes(byteArrayOf(1, 2, 3))
            assertEquals(SavedTrail(points, null), TrailFile(file).read())
            TrailFile(file).clear()
            assertFalse(file.exists())
            assertTrue(TrailFile(file).read().points.isEmpty())
        } finally {
            file.delete()
        }
    }
}
