package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedLimitDetailsTest {

    @Test
    fun withoutEstimationDetailsEverythingIsSignposted() {
        val r = mergeSpeedLimitDetails(
            segmentCount = 6,
            speeds = listOf(DetailSpan(0, 3, 50.0), DetailSpan(3, 6, 30.0)),
            estimated = emptyList(),
        )
        assertEquals(listOf(SpeedLimitInfo(50, 0, 3), SpeedLimitInfo(30, 3, 6)), r)
    }

    @Test
    fun equalSpeedIsSplitByOrigin() {
        // estimated 50 on the residential street, then a signposted 50: two entries
        val r = mergeSpeedLimitDetails(
            segmentCount = 5,
            speeds = listOf(DetailSpan(0, 5, 50.0)),
            estimated = listOf(DetailSpan(0, 2, true), DetailSpan(2, 5, false)),
        )
        assertEquals(listOf(SpeedLimitInfo(50, 0, 2, estimated = true), SpeedLimitInfo(50, 2, 5)), r)
    }

    @Test
    fun unknownAndUnlimitedSpeedsAreSkipped() {
        val r = mergeSpeedLimitDetails(
            segmentCount = 6,
            speeds = listOf(DetailSpan(0, 2, null), DetailSpan(2, 4, Double.POSITIVE_INFINITY), DetailSpan(4, 6, 100.0)),
            estimated = listOf(DetailSpan(0, 6, true)),
        )
        assertEquals(listOf(SpeedLimitInfo(100, 4, 6, estimated = true)), r)
    }

    @Test
    fun spansBeyondTheRouteAreClipped() {
        val r = mergeSpeedLimitDetails(
            segmentCount = 3,
            speeds = listOf(DetailSpan(0, 10, 70.0)),
            estimated = emptyList(),
        )
        assertEquals(listOf(SpeedLimitInfo(70, 0, 3)), r)
        assertEquals(emptyList<SpeedLimitInfo>(), mergeSpeedLimitDetails(0, listOf(DetailSpan(0, 1, 50.0)), emptyList()))
    }
}
