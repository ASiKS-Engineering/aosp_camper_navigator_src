package com.example.campernavigator.country

import com.example.campernavigator.service.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import java.util.BitSet

class RouteOverlapTest {
    /** Points along a line of latitude, 0.01° apart. */
    private fun line(lat: Double, fromLon: Int, toLon: Int) = (fromLon..toLon).map { LatLng(lat, it / 100.0) }

    @Test
    fun shareCountsCommonSegmentsInEitherDirection() {
        val a = RouteOverlap.segments(line(48.0, 0, 10))
        val b = RouteOverlap.segments(line(48.0, 5, 15).reversed())
        assertEquals(0.5, RouteOverlap.share(a, b), 1e-6)
        assertEquals(0.5, RouteOverlap.share(b, a), 1e-6)
        assertEquals(0.0, RouteOverlap.share(a, RouteOverlap.segments(line(48.1, 0, 10))), 1e-9)
        assertEquals(1.0, RouteOverlap.share(a, a), 1e-9)
    }

    @Test
    fun repeatedFindsSpurs() {
        val out = line(48.0, 0, 10)
        assertEquals(0.0, RouteOverlap.repeatedM(out), 0.0)
        val spur = out + line(48.0, 8, 10).reversed().drop(1)   // two segments back
        val seg = CrossBorderRouter.distanceM(out[0], out[1])
        assertEquals(2 * seg, RouteOverlap.repeatedM(spur), 1.0)
    }

    private fun option(points: List<LatLng>, minutes: Int, source: String) = AlternativeRoutes.Option(
        RouteBuilder.Built(Route(points, 0.0, minutes * 60_000L), emptyList(), emptyMap<String, BitSet>(), false), source)

    @Test
    fun selectKeepsFastDifferentRoutes() {
        // best along lat 48.0; the alternatives share the first half (lon 0..5) and go elsewhere after it
        val start = line(48.0, 0, 5)
        val best = option(line(48.0, 0, 10), 100, "best")
        val similar = option(start + line(48.0, 6, 10).map { LatLng(48.0, it.longitude) }, 101, "same")          // = best
        val north = option(start + LatLng(48.05, 0.06) + line(48.05, 7, 10), 110, "north")
        val north2 = option(start + LatLng(48.05, 0.06) + line(48.05, 7, 10), 112, "north again")                // = north
        val south = option(start + LatLng(47.95, 0.06) + line(47.95, 7, 10), 120, "south")
        val slow = option(line(47.9, 0, 10), 131, "slow")                                                       // > +30 %
        val third = option(line(47.8, 0, 10), 125, "third")                                                     // limit 2
        val picked = AlternativeRoutes.select(best, listOf(slow, third, south, north2, similar, north))
        assertEquals(listOf("north", "south"), picked.map { it.source })
    }

    @Test
    fun spurAtTheJoinIsFound() {
        // prev drives east along a road to the gate at x=10; next drives back to x=6 and then turns north
        fun p(x: Int, y: Int = 0) = LatLng(48.0 + y * 0.001, 11.0 + x * 0.001)
        val prev = (0..10).map { p(it) }
        val next = (10 downTo 6).map { p(it) } + (1..5).map { p(6, it) }
        val spur = RouteOverlap.spur(prev, next)!!
        assertEquals(p(6), spur.first)
        assertEquals(6, spur.second)
        assertEquals(4, spur.third)
        // a vertex only one graph has does not end the common stretch
        val withExtra = listOf(p(10), LatLng(48.0, 11.0085), p(8), p(7), p(6)) + (1..5).map { p(6, it) }
        assertEquals(p(6), RouteOverlap.spur(prev, withExtra)!!.first)
        // a leg that goes on straight has none
        assertNull(RouteOverlap.spur(prev, (10..20).map { p(it) }))
        // nor one that turns off right at the gate
        assertNull(RouteOverlap.spur(prev, (0..5).map { p(10, it) }))
    }
}
