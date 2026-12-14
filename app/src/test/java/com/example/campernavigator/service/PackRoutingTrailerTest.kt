package com.example.campernavigator.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackRoutingTrailerTest {

    private val vehicleModel = """
        {"distance_influence": 70,
         "priority": [
           {"if": "max_length > 0 && max_length < 7.2", "multiply_by": 0},
           {"if": "road_access == PRIVATE", "multiply_by": 0},
           {"else": "", "multiply_by": 1}
         ],
         "speed": [{"if": "true", "limit_to": 80}]}
    """.trimIndent()

    @Test
    fun trailerAddsCombinationRulesAndKeepsVehicleModel() {
        val vehicle = PackCustomWeighting.parseModel(vehicleModel)
        val merged = PackRouting.withTrailer(vehicle, 3.22, 2.35, 11.7, 4.4)
        val conditions = merged.priority.map { it.condition }
        assertTrue(conditions.contains("max_length > 0 && max_length < 11.7"))
        assertTrue(conditions.contains("max_weight > 0 && max_weight < 4.4"))
        assertTrue(conditions.contains("road_access == PRIVATE"))
        assertEquals(70.0, merged.distanceInfluence!!, 0.0)
        assertEquals(1, merged.speed.size)
        // the vehicle model itself is not modified
        assertEquals(3, vehicle.priority.size)
    }

    @Test
    fun effectiveModelWithTrailerKeepsPackDistanceInfluence() {
        val base = PackCustomWeighting.parseModel("""{"distance_influence": 70, "priority": [], "speed": [{"if": "true", "limit_to": 100}]}""")
        val vehicle = PackRouting.withTrailer(PackCustomWeighting.parseModel(vehicleModel), 3.22, 2.35, 11.7, 4.4)
        val model = PackRouting.effectiveModel(base, vehicle, shortest = false)
        assertEquals(70.0, model.distanceInfluence!!, 0.0)
        assertTrue(model.priority.any { it.condition == "max_weight > 0 && max_weight < 4.4" })
    }
}
