package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng

class SpeedLimitResolverTest {

    private val lat0 = 48.0
    private val mPerDeg = 111_320.0

    /** Position [m] meters north of the start. */
    private fun at(m: Double) = LatLng(lat0 + m / mPerDeg, 11.0)

    /** Drives north from [from] to [to] meters in 10 m steps. */
    private fun SpeedLimitResolver.drive(from: Double, to: Double, street: String?, map: Int?) {
        var m = from
        while (m <= to) {
            onPosition(at(m), street, map)
            m += 10.0
        }
    }

    @Test
    fun mapLimitIsShownWithoutCameraSign() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        assertEquals(SpeedLimitResolver.Result(80, SpeedLimitSource.MAP), r.resolve())
    }

    @Test
    fun cameraLimitSurvivesRestartAtTheSamePlace() {
        val before = SpeedLimitResolver()
        before.drive(0.0, 100.0, "B2", 80)
        before.onCameraSign(50)
        before.drive(100.0, 400.0, "B2", 80)
        val saved = before.snapshot()!!
        assertEquals(300.0, saved.cameraDrivenM, 1.0)

        val after = SpeedLimitResolver()
        after.restore(saved)
        assertEquals(SpeedLimitResolver.Result(50, SpeedLimitSource.CAMERA), after.resolve())
        // first fix next to the parking place: still valid, and the 2 km budget continues (300 m used)
        after.drive(400.0, 2000.0, "B2", 80)
        assertEquals(SpeedLimitSource.CAMERA, after.resolve().source)
        after.drive(2000.0, 2200.0, "B2", 80)
        assertEquals(SpeedLimitResolver.Result(80, SpeedLimitSource.MAP), after.resolve())
    }

    @Test
    fun restoredCameraLimitIsDroppedWhenTheVehicleWasMoved() {
        val before = SpeedLimitResolver()
        before.drive(0.0, 100.0, "B2", 80)
        before.onCameraSign(50)
        val after = SpeedLimitResolver()
        after.restore(before.snapshot()!!)
        after.onPosition(at(5_000.0), "B2", 80) // first fix 5 km away
        assertEquals(SpeedLimitResolver.Result(80, SpeedLimitSource.MAP), after.resolve())
    }

    @Test
    fun restoredMapLimitKeepsItsOrigin() {
        val before = SpeedLimitResolver()
        before.onPosition(at(0.0), "Am Franzosenbach", 50, mapEstimated = true)
        val after = SpeedLimitResolver()
        after.restore(before.snapshot()!!)
        assertEquals(SpeedLimitResolver.Result(50, SpeedLimitSource.ESTIMATED), after.resolve())
        assertNull(SpeedLimitResolver().snapshot())
    }

    @Test
    fun cameraSignWithoutFixIsSavedAtTheFallbackPosition() {
        val before = SpeedLimitResolver()
        before.onCameraSign(30) // no position yet (no GPS fix)
        val saved = before.snapshot(fallbackPosition = at(0.0))!!
        assertEquals(30, saved.cameraLimit)
        val after = SpeedLimitResolver()
        after.restore(saved)
        assertEquals(SpeedLimitResolver.Result(30, SpeedLimitSource.CAMERA), after.resolve())
    }

    @Test
    fun estimatedMapLimitIsMarked() {
        val r = SpeedLimitResolver()
        r.onPosition(at(0.0), "Am Franzosenbach", 50, mapEstimated = true)
        assertEquals(SpeedLimitResolver.Result(50, SpeedLimitSource.ESTIMATED), r.resolve())
        r.onPosition(at(10.0), "Maitenbether Strasse", 30, mapEstimated = false)
        assertEquals(SpeedLimitResolver.Result(30, SpeedLimitSource.MAP), r.resolve())
        // no limit at all: no estimated flag left over
        r.onPosition(at(20.0), "Feldweg", null, mapEstimated = true)
        assertEquals(SpeedLimitResolver.Result(null, SpeedLimitSource.NONE), r.resolve())
    }

    @Test
    fun cameraSignWinsOverEstimatedMapLimit() {
        val r = SpeedLimitResolver()
        r.onPosition(at(0.0), "Am Franzosenbach", 50, mapEstimated = true)
        r.onCameraSign(30)
        assertEquals(SpeedLimitResolver.Result(30, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun cameraSignWinsOverMap() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        r.onCameraSign(50)
        r.drive(100.0, 1000.0, "B2", 80)
        assertEquals(SpeedLimitResolver.Result(50, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun endSignFallsBackToMap() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        r.onCameraSign(50)
        r.drive(100.0, 300.0, "B2", 80)
        r.onCameraSign(0)
        assertEquals(SpeedLimitResolver.Result(80, SpeedLimitSource.MAP), r.resolve())
    }

    @Test
    fun streetChangeAfterGraceDropsCameraValue() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        r.onCameraSign(50)
        r.drive(100.0, 400.0, "B2", 80)
        r.drive(410.0, 450.0, "Hauptstrasse", 80)
        assertEquals(SpeedLimitSource.MAP, r.resolve().source)
        assertEquals("street B2 -> Hauptstrasse", r.takeClearReason())
        assertNull(r.takeClearReason())
    }

    @Test
    fun mapChangeWithinGraceIsAdopted() {
        // The map section boundary lies a bit behind the sign: the new map value becomes the reference.
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        r.onCameraSign(50)
        r.drive(100.0, 200.0, "B2", 70)
        r.drive(210.0, 1000.0, "B2", 70)
        assertEquals(SpeedLimitResolver.Result(50, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun mapChangeAfterGraceDropsCameraValue() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "B2", 80)
        r.onCameraSign(50)
        r.drive(100.0, 500.0, "B2", 80)
        r.drive(510.0, 520.0, "B2", 100)
        assertEquals(SpeedLimitResolver.Result(100, SpeedLimitSource.MAP), r.resolve())
    }

    @Test
    fun cameraValueExpiresAfterMaxDistanceAndRepeatRefreshes() {
        val r = SpeedLimitResolver()
        r.onCameraSign(50)
        r.drive(0.0, 1500.0, "B2", 80)
        r.onCameraSign(50) // seen again
        r.drive(1510.0, 3000.0, "B2", 80)
        assertEquals(SpeedLimitSource.CAMERA, r.resolve().source)
        r.drive(3010.0, 3600.0, "B2", 80)
        assertEquals(SpeedLimitResolver.Result(80, SpeedLimitSource.MAP), r.resolve())
    }

    @Test
    fun positionJumpIsNoDrivenDistance() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, null, null)
        r.onCameraSign(30)
        r.onPosition(at(5000.0), null, null) // jump, e.g. demo drive ended
        assertEquals(SpeedLimitResolver.Result(30, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun nothingKnown() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 50.0, null, null)
        assertEquals(SpeedLimitResolver.Result(null, SpeedLimitSource.NONE), r.resolve())
    }

    @Test
    fun exitSignAppliesOnlyAfterLeavingTheMotorway() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "A 8", 130)
        r.onCameraSign(120)
        r.onPendingExitSign(60)
        r.drive(110.0, 400.0, "A 8", 130)
        assertEquals(SpeedLimitResolver.Result(120, SpeedLimitSource.CAMERA), r.resolve())
        assertEquals(60, r.pendingExitValue)
        // onto the slip road (no name): after 150 m the exit sign counts
        r.drive(410.0, 540.0, null, null)
        assertEquals(60, r.pendingExitValue)
        r.drive(550.0, 570.0, null, null)
        assertNull(r.pendingExitValue)
        assertEquals("exit sign 60 applies: A 8 -> null", r.takeEvent())
        assertEquals(SpeedLimitResolver.Result(60, SpeedLimitSource.CAMERA), r.resolve())
        // and stays on the slip road (the street change rule starts again from there)
        r.drive(580.0, 900.0, null, null)
        assertEquals(SpeedLimitResolver.Result(60, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun exitSignIsDroppedWhenStayingOnTheMotorway() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, "A 8", 130)
        r.onCameraSign(120)
        r.onPendingExitSign(60)
        // a short snap to the slip road beside the carriageway does not count
        r.drive(110.0, 200.0, null, null)
        r.drive(210.0, 1200.0, "A 8", 130)
        assertNull(r.pendingExitValue)
        val event = r.takeEvent()!!
        assertTrue(event, event.startsWith("exit sign 60 dropped (still on A 8 after 10"))
        assertEquals(SpeedLimitResolver.Result(120, SpeedLimitSource.CAMERA), r.resolve())
    }

    @Test
    fun exitSignWithoutKnownStreetIsDropped() {
        val r = SpeedLimitResolver()
        r.drive(0.0, 100.0, null, 130)
        r.onPendingExitSign(60)
        assertNull(r.pendingExitValue)
        assertEquals("exit sign 60 dropped (street unknown)", r.takeEvent())
    }
}
