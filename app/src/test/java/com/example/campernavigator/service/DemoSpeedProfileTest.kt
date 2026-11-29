package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sqrt

class DemoSpeedProfileTest {

    private val mPerDeg = 111_320.0
    private val lat0 = 48.0

    // Route going north for [north] meters, then east for [east] meters; points every [step] meters.
    private fun route(north: Double, east: Double, step: Double = 25.0): Pair<DoubleArray, DoubleArray> {
        val lat = ArrayList<Double>()
        val lon = ArrayList<Double>()
        val cosLat = cos(Math.toRadians(lat0))
        var d = 0.0
        while (d < north) { lat.add(lat0 + d / mPerDeg); lon.add(11.0); d += step }
        val cornerLat = lat0 + north / mPerDeg
        lat.add(cornerLat); lon.add(11.0)
        d = step
        while (d <= east) { lat.add(cornerLat); lon.add(11.0 + d / (mPerDeg * cosLat)); d += step }
        return lat.toDoubleArray() to lon.toDoubleArray()
    }

    private fun speeds(profile: DemoSpeedProfile) = DoubleArray(profile.segmentLengths.size + 1) { profile.vertexSpeedMs(it) }

    @Test
    fun startsAndEndsStandingAndReachesRoadSpeed() {
        val (lat, lon) = route(5000.0, 0.0)
        val kmh = FloatArray(lat.size - 1) { 80f }
        val p = DemoSpeedProfile.build(lat, lon, kmh)
        val v = speeds(p)
        assertEquals(0.0, v.first(), 1e-9)
        assertEquals(0.0, v.last(), 1e-9)
        assertEquals(80 / 3.6, v.max(), 1e-6)
    }

    @Test
    fun neverAcceleratesOrBrakesHarderThanLimits() {
        val (lat, lon) = route(1500.0, 1500.0)
        val kmh = FloatArray(lat.size - 1) { if (it < 40) 90f else 50f }
        val params = DemoSpeedProfile.Params()
        val p = DemoSpeedProfile.build(lat, lon, kmh, params)
        val v = speeds(p)
        for (i in 0 until p.segmentLengths.size) {
            val d = p.segmentLengths[i]
            assertTrue("accel at $i", v[i + 1] * v[i + 1] - v[i] * v[i] <= 2 * params.accelMs2 * d + 1e-6)
            assertTrue("brake at $i", v[i] * v[i] - v[i + 1] * v[i + 1] <= 2 * params.brakeMs2 * d + 1e-6)
        }
    }

    @Test
    fun slowsDownForRightAngleCornerAndBrakesBeforeIt() {
        val (lat, lon) = route(2000.0, 2000.0)
        val kmh = FloatArray(lat.size - 1) { 90f }
        val p = DemoSpeedProfile.build(lat, lon, kmh)
        val v = speeds(p)
        val corner = lat.indexOfFirst { it >= lat0 + 2000.0 / mPerDeg - 1e-9 }
        assertTrue("corner speed ${v[corner] * 3.6} km/h", v[corner] * 3.6 < 30.0)
        // 8 vertices (200 m) before the corner it is still braking, 800 m before it is back at cruise speed.
        assertTrue(v[corner - 8] > v[corner])
        assertEquals(90 / 3.6, v[corner - 40], 1e-6)
        // It accelerates again after the corner.
        assertTrue(v[corner + 8] > v[corner])
    }

    @Test
    fun usesLowerSpeedOfSlowerRoadSegment() {
        val (lat, lon) = route(3000.0, 0.0)
        val half = lat.size / 2
        val kmh = FloatArray(lat.size - 1) { if (it < half) 100f else 30f }
        val p = DemoSpeedProfile.build(lat, lon, kmh)
        val v = speeds(p)
        assertEquals(30 / 3.6, v[half + 5], 1e-6)
        assertEquals(100 / 3.6, v.take(half - 20).max(), 1.0)
    }

    @Test
    fun speedInsideSegmentNeverZeroSoVehicleCanSetOff() {
        val (lat, lon) = route(500.0, 0.0)
        val p = DemoSpeedProfile.build(lat, lon, null)
        assertTrue(p.speedAt(0, 0.0) > 0.0)
        assertTrue(p.speedAt(0, p.segmentLengths[0]) > p.speedAt(0, 0.0))
        // Fallback speed (50 km/h) when the route carries no segment speeds.
        assertEquals(50 / 3.6, speeds(p).max(), 1e-6)
    }

    @Test
    fun tripTimeIsCloseToDistanceOverSpeedForLongStraightRoad() {
        val (lat, lon) = route(20000.0, 0.0)
        val p = DemoSpeedProfile.build(lat, lon, FloatArray(lat.size - 1) { 80f })
        var t = 0.0
        for (i in 0 until p.segmentLengths.size) {
            val a = p.speedAt(i, 0.0); val b = p.speedAt(i, p.segmentLengths[i])
            t += 2 * p.segmentLengths[i] / (a + b)
        }
        val cruise = p.totalLength / (80 / 3.6)
        val overhead = (80 / 3.6) / 2 * (1 / 1.0 + 1 / 1.6)  // time lost to accelerating and braking
        assertEquals(cruise + overhead, t, 15.0)
        assertTrue(sqrt(t) > 0)
    }
}
