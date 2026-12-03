package com.example.campernavigator.ui.ar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng

class ArGeometryTest {
    private val metersPerDegree = 111_320.0
    private val lat0 = 48.0
    private val lon0 = 11.0

    /** Point [east]/[north] meters from (lat0, lon0). */
    private fun at(east: Double, north: Double) = LatLng(
        lat0 + north / metersPerDegree,
        lon0 + east / (metersPerDegree * Math.cos(Math.toRadians(lat0))),
    )

    @Test
    fun straightRouteNorth_headingZero_andLength() {
        val path = ArPath.build(listOf(at(0.0, 0.0), at(0.0, 200.0)), 0, at(0.0, 0.0), 0.0, null)!!
        assertEquals(0.0, path.headingRad(), 1e-3)
        assertEquals(200.0, path.length, 0.5)
    }

    @Test
    fun advanceMovesAlongRouteAcrossSegments() {
        val route = listOf(at(0.0, 0.0), at(0.0, 10.0), at(100.0, 10.0))
        // 15 m from the start: 10 m north, then 5 m east -> on the second segment, heading east.
        val path = ArPath.build(route, 0, at(0.0, 0.0), 15.0, null)!!
        assertEquals(95.0, path.length, 0.5)
        assertEquals(Math.PI / 2, path.headingRad(), 1e-2)
    }

    @Test
    fun maneuverDistanceAlongPath() {
        val route = listOf(at(0.0, 0.0), at(0.0, 80.0), at(60.0, 80.0))
        val path = ArPath.build(route, 0, at(0.0, 0.0), 0.0, at(0.0, 80.0))!!
        assertEquals(80.0, path.maneuverS!!, 0.5)
        // Far from the route: no maneuver on this part.
        val far = ArPath.build(route, 0, at(0.0, 0.0), 0.0, at(500.0, 500.0))!!
        assertNull(far.maneuverS)
    }

    @Test
    fun projection_pointAheadOnAxis_isCentredAndBelowHorizon() {
        val settings = ArSettings(cameraHeightM = 1.5f, pitchDeg = 0f, hfovDeg = 90f, yawDeg = 0f)
        val projector = ArProjector(settings, 1000f, 500f, 0.0)
        val p = projector.project(projector.toVehicle(0.0, 15.0))!!
        assertEquals(500f, p.first, 0.01f)
        // focal = 500 px; 1.5 m below at 15 m -> 50 px below the centre.
        assertEquals(250f + 50f, p.second, 0.01f)
    }

    @Test
    fun projection_rightOfRoute_isRightInImage_andBehindIsNull() {
        val projector = ArProjector(ArSettings(pitchDeg = 5f), 1280f, 720f, Math.PI / 2) // driving east
        val right = projector.project(projector.toVehicle(20.0, -3.0))!! // south of an eastward route = right
        assertTrue(right.first > 640f)
        assertNull(projector.project(projector.toVehicle(-20.0, 0.0)))
    }

    @Test
    fun pitchDownMovesHorizonUp() {
        val flat = ArProjector(ArSettings(pitchDeg = 0f), 1280f, 720f, 0.0)
        val down = ArProjector(ArSettings(pitchDeg = 8f), 1280f, 720f, 0.0)
        val far = flat.toVehicle(0.0, 10_000.0)
        assertNotNull(flat.project(far))
        assertTrue(down.project(far)!!.second < flat.project(far)!!.second)
    }
}
