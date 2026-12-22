package com.example.campernavigator.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OffRouteDetectorTest {
    @Test
    fun threeUpdatesBesideTheRouteTriggerOnce() {
        val d = OffRouteDetector()
        assertFalse(d.update(80.0, 500.0, 1_000))
        assertFalse(d.update(80.0, 500.0, 2_000))
        assertTrue(d.update(80.0, 500.0, 3_000))
        // still off the new route while it is being joined: cooldown
        assertFalse(d.update(80.0, 500.0, 4_000))
        assertFalse(d.update(80.0, 500.0, 5_000))
        assertFalse(d.update(80.0, 500.0, 6_000))
        assertFalse(d.update(80.0, 500.0, 12_000))
        assertTrue(d.update(80.0, 500.0, 13_001))
    }

    @Test
    fun backOnTheRouteStartsCountingAgain() {
        val d = OffRouteDetector()
        assertFalse(d.update(80.0, 500.0, 1_000))
        assertFalse(d.update(80.0, 500.0, 2_000))
        assertFalse(d.update(5.0, 500.0, 3_000))   // GPS jump only
        assertFalse(d.update(80.0, 500.0, 4_000))
        assertFalse(d.update(80.0, 500.0, 5_000))
        assertTrue(d.update(80.0, 500.0, 6_000))
        assertEquals(40.0, OffRouteDetector.OFF_ROUTE_M, 0.0)
    }

    @Test
    fun resetEndsTheCooldown() {
        val d = OffRouteDetector(updates = 1)
        assertTrue(d.update(50.0, 500.0, 1_000))
        assertFalse(d.update(50.0, 500.0, 2_000))
        d.reset()
        assertTrue(d.update(50.0, 500.0, 2_500))
    }

    @Test
    fun aStandingVehicleBesideTheRoadIsNotRerouted() {
        val d = OffRouteDetector()
        for (t in 1..60) assertFalse(d.update(111.0, 10.0, t * 1_000L))
        // drives off: the count has long been reached, the move decides
        assertTrue(d.update(111.0, 60.0, 61_000))
    }
}
