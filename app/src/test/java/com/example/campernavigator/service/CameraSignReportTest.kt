package com.example.campernavigator.service

import com.example.campernavigator.service.CameraSignReport.CameraSign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CameraSignReportTest {
    private val chosen = CameraSign(80, 0.9f, "Tempo 80", "overhead", 0.1f, 3.2f, 11f)

    @Test
    fun candidatesFromArrays() {
        val r = CameraSignReport.of(
            chosen,
            intArrayOf(80, 100),
            floatArrayOf(0.9f, 0.8f),
            arrayOf("Tempo 80", "Tempo 100"),
            arrayOf("overhead", "overhead"),
            floatArrayOf(0.1f, -3.1f),
            floatArrayOf(3.2f, 3.0f),
            floatArrayOf(11f, 9f),
        )
        assertEquals(2, r.candidates.size)
        assertSame(chosen, r.candidates[0])
        assertEquals(100, r.candidates[1].speed)
        assertEquals(-3.1f, r.candidates[1].lateralM, 0f)
        assertEquals(
            "80 (Tempo 80, 0.90) overhead x +0.1 m h +3.2 m d 11 m, also 100 (Tempo 100, 0.80) overhead x -3.1 m h +3.0 m d 9 m",
            r.describe()
        )
    }

    @Test
    fun onlySpeedFromOldSenderOrTestBroadcast() {
        val plain = CameraSign(50, 0f, null, null, Float.NaN, Float.NaN, Float.NaN)
        val r = CameraSignReport.of(plain, null, null, null, null, null, null, null)
        assertEquals(listOf(plain), r.candidates)
        assertEquals("50 (null, 0.00)", r.describe())
    }

    @Test
    fun inconsistentArraysAreIgnored() {
        val shortScores = CameraSignReport.of(
            chosen, intArrayOf(80, 100), floatArrayOf(0.9f), arrayOf("a", "b"), arrayOf("left", "right"),
            floatArrayOf(0f, 1f), floatArrayOf(0f, 1f), floatArrayOf(0f, 1f),
        )
        assertEquals(listOf(chosen), shortScores.candidates)
        val otherFirst = CameraSignReport.of(
            chosen, intArrayOf(100), floatArrayOf(0.9f), arrayOf("a"), arrayOf("left"),
            floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0f),
        )
        assertEquals(listOf(chosen), otherFirst.candidates)
    }
}
