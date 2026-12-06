package com.example.campernavigator.service

import com.example.campernavigator.service.CameraSignReport.CameraSign
import org.junit.Assert.assertEquals
import org.junit.Test

class SignPlaceSelectorTest {
    private val motorwayExit = RoadContext("MOTORWAY", "A 8", exitNearby = true)

    private fun sign(speed: Int, mount: String, lateral: Float) =
        CameraSign(speed, 0.8f, "Tempo $speed", mount, lateral, 0.2f, 10f)

    /** Candidates nearest to the own lane first, as HailoVision sends them. */
    private fun place(vararg s: CameraSign): CameraSignReport {
        val sorted = s.sortedBy { Math.abs(it.lateralM) }
        return CameraSignReport(sorted[0], sorted)
    }

    @Test
    fun withoutExitHailoVisionsChoiceIsKept() {
        val p = place(sign(120, "right", 4f), sign(60, "right", 11f))
        assertEquals(120, SignPlaceSelector.choose(p, RoadContext("MOTORWAY", "A 8", exitNearby = false)).apply)
        assertEquals(null, SignPlaceSelector.choose(p, RoadContext("MOTORWAY", "A 8", exitNearby = false)).pendingExit)
        assertEquals(120, SignPlaceSelector.choose(p, null).apply)
        assertEquals(120, SignPlaceSelector.choose(p, RoadContext("PRIMARY", null, exitNearby = true)).apply)
    }

    @Test
    fun exitSignBesideMainRoadSignIsPending() {
        val c = SignPlaceSelector.choose(place(sign(120, "right", 4f), sign(60, "right", 11f), sign(120, "left", -9f)), motorwayExit)
        assertEquals(120, c.apply)
        assertEquals(60, c.pendingExit)
    }

    @Test
    fun inTheExitLaneTheMainRoadSignOnTheLeftStillApplies() {
        // HailoVision picks the exit sign (nearest), but it is right of the main road sign by more than a lane
        val c = SignPlaceSelector.choose(place(sign(60, "right", 3f), sign(120, "left", -3f)), motorwayExit)
        assertEquals(120, c.apply)
        assertEquals(60, c.pendingExit)
    }

    @Test
    fun loneSignFarRightIsAnExitSign() {
        val c = SignPlaceSelector.choose(place(sign(80, "right", 10f)), motorwayExit)
        assertEquals(null, c.apply)
        assertEquals(80, c.pendingExit)
    }

    @Test
    fun loneSignNearTheLaneIsAMainRoadSign() {
        val c = SignPlaceSelector.choose(place(sign(100, "right", 5f)), motorwayExit)
        assertEquals(100, c.apply)
        assertEquals(null, c.pendingExit)
    }

    @Test
    fun sameValueOnBothSidesIsAMainRoadSign() {
        // from the left lane the right sign is far away, but the copy on the left shows it is the main road's
        val c = SignPlaceSelector.choose(place(sign(100, "right", 12f), sign(100, "left", -2f)), motorwayExit)
        assertEquals(100, c.apply)
        assertEquals(null, c.pendingExit)
    }

    @Test
    fun gantryIsNotTouched() {
        val c = SignPlaceSelector.choose(
            place(sign(80, "overhead", 0f), sign(100, "overhead", -3.5f), sign(120, "overhead", -7f)), motorwayExit)
        assertEquals(80, c.apply)
        assertEquals(null, c.pendingExit)
    }

    @Test
    fun signsWithoutPositionAreKept() {
        val plain = CameraSign(50, 0f, null, null, Float.NaN, Float.NaN, Float.NaN)
        val c = SignPlaceSelector.choose(CameraSignReport(plain, listOf(plain)), motorwayExit)
        assertEquals(50, c.apply)
        assertEquals(null, c.pendingExit)
    }
}
