package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RouteChoiceStateTest {
    private fun route(minutes: Int, ref: String) =
        Route(emptyList(), minutes * 1000.0, minutes * 60_000L, attributes = RouteAttributes(refKm = mapOf(ref to minutes.toDouble())))

    private val best = route(100, "A 1")
    private val a = route(110, "B 2")
    private val b = route(120, "B 3")
    private val c = route(125, "B 4")

    @Test
    fun newRouteAloneThenAlternativesArrive() {
        val s0 = RouteChoiceState.of(best)
        assertEquals(1, s0.choices.size)
        assertSame(best, s0.selectedRoute)
        val s1 = s0.withAlternatives(best, listOf(a))!!
        assertEquals(listOf(best, a), s1.choices.map { it.route })
        assertSame(best, s1.selectedRoute)
    }

    @Test
    fun selectionStaysWithItsRoute() {
        val s = RouteChoiceState.of(best).withAlternatives(best, listOf(a, b))!!.select(2)!!
        assertSame(b, s.selectedRoute)
        // a faster alternative comes in front: the selected route keeps its selection at its new index
        val next = s.withAlternatives(best, listOf(c, b))!!
        assertEquals(2, next.selected)
        assertSame(b, next.selectedRoute)
        // the selected route is dropped: back to the recommended one
        val dropped = next.withAlternatives(best, listOf(a))!!
        assertSame(best, dropped.selectedRoute)
    }

    @Test
    fun alternativesOfAnOldRouteAreIgnored() {
        val s = RouteChoiceState.of(best)
        assertNull(s.withAlternatives(route(90, "A 9"), listOf(a)))
    }

    @Test
    fun selectOnlyExistingOtherRoutes() {
        val s = RouteChoiceState.of(best).withAlternatives(best, listOf(a))!!
        assertNull(s.select(0))
        assertNull(s.select(2))
        assertNull(s.select(-1))
        assertSame(a, s.select(1)!!.selectedRoute)
    }
}
