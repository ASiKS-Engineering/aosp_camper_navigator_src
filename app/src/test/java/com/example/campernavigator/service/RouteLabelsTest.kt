package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.maplibre.android.geometry.LatLng

class RouteLabelsTest {
    private fun route(minutes: Int, km: Double, attrs: RouteAttributes, crossings: List<BorderCrossing> = emptyList()) =
        Route(emptyList(), km * 1000, minutes * 60_000L, borderCrossings = crossings, attributes = attrs)

    @Test
    fun viaIsTheRoadThatSetsARouteApart() {
        val best = route(130, 170.0, RouteAttributes(refKm = mapOf("A 9" to 142.0, "A 73" to 13.0), motorwayKm = 155.0))
        val b13 = route(148, 171.0, RouteAttributes(refKm = mapOf("A 9" to 60.0, "B 13" to 66.0, "A 73" to 13.0)))
        val b2 = route(150, 181.0, RouteAttributes(refKm = mapOf("A 9" to 50.0, "B 13" to 30.0, "B 2" to 70.0)))
        // the recommended route: its main road; an alternative: what sets it apart (A 9 is taken)
        val choices = RouteLabels.describe(best, listOf(b13, b2))
        assertEquals(listOf("A 9", "B 13", "B 2"), choices.map { it.via })
        assertEquals(listOf("Empfohlen", "Über B 13", "Über B 2"), choices.map { it.title })
        assertEquals("über A 9", choices[0].subtitle)
        assertEquals("+18 min · +1 km", choices[1].subtitle)
        assertEquals("+20 min · +11 km", choices[2].subtitle)
    }

    @Test
    fun namesOnlyWithoutRoadNumbersAndNothingBelowTheMinimum() {
        val best = route(40, 40.0, RouteAttributes(nameKm = mapOf("Rosenheimer Straße" to 20.0)))
        val alt = route(42, 43.0, RouteAttributes(nameKm = mapOf("Salzburger Straße" to 1.5, "Rosenheimer Straße" to 19.0)))
        val choices = RouteLabels.describe(best, listOf(alt))
        assertEquals("Rosenheimer Straße", choices[0].via)
        assertNull(choices[1].via)   // Salzburger Straße: 1.5 km < 2 km; Rosenheimer Straße is taken
        assertEquals("Alternative", choices[1].title)
    }

    @Test
    fun sameNumberInTwoCountriesIsTwoRoads() {
        val a = RouteAttributes(refKm = mapOf("A1" to 100.0)).withCountry("AT") +
            RouteAttributes(refKm = mapOf("A1" to 150.0)).withCountry("HR") + RouteAttributes(refKm = mapOf("A 7" to 200.0)).withCountry("DE")
        val choices = RouteLabels.describe(route(600, 700.0, a), emptyList())
        assertEquals("A 7", choices[0].via)
    }

    @Test
    fun features() {
        val r = route(300, 400.0, RouteAttributes(tollKm = 120.4, ferryKm = 3.0, unpavedKm = 0.2, motorwayKm = 300.0),
            listOf(BorderCrossing(10, "DE", "AT"), BorderCrossing(12, "AT", "DE"), BorderCrossing(15, "DE", "AT"), BorderCrossing(20, "AT", "SI")))
        assertEquals(listOf("Maut 120 km", "Fähre", "Autobahn 75 %", "DE → AT → SI"), RouteLabels.features(r).map { it.text })
    }

    @Test
    fun formats() {
        assertEquals("gleich schnell", RouteLabels.formatDeltaTime(20_000))
        assertEquals("+1 h 05 min", RouteLabels.formatDeltaTime(65 * 60_000L))
        assertEquals("−3 min", RouteLabels.formatDeltaTime(-3 * 60_000L))
        assertEquals("−3 km", RouteLabels.formatDeltaKm(-3200.0))
    }

    @Test
    fun attributesFromDetails() {
        val pts = (0..4).map { LatLng(48.0, 11.0 + it * 0.01) }   // 4 segments of ~744 m
        val seg = com.example.campernavigator.country.CrossBorderRouter.distanceM(pts[0], pts[1]) / 1000
        val S = RouteAttributes.Companion::Span
        val a = RouteAttributes.from(pts, mapOf(
            "street_ref" to listOf(S(0, 2, "A 8;E 52"), S(2, 4, "")),
            "toll" to listOf(S(0, 1, "all"), S(1, 4, "no")),
            "surface" to listOf(S(0, 3, "asphalt"), S(3, 4, "gravel")),
            "road_class" to listOf(S(0, 2, "MOTORWAY"), S(2, 4, "primary")),
        ))
        assertEquals(2 * seg, a.refKm.getValue("A 8"), 1e-6)
        assertEquals(2 * seg, a.refKm.getValue("E 52"), 1e-6)
        assertEquals(seg, a.tollKm, 1e-6)
        assertEquals(seg, a.unpavedKm, 1e-6)
        assertEquals(2 * seg, a.motorwayKm, 1e-6)
        assertEquals(2, a.refKm.size)
    }
}
