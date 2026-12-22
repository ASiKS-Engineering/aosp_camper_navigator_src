package com.example.campernavigator.service

import com.graphhopper.json.Statement
import com.graphhopper.util.CustomModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpsilonPolicyTest {
    private fun limited(vararg kmh: Int) = CustomModel().apply {
        kmh.forEach { addToSpeed(Statement.If("true", Statement.Op.LIMIT, "$it")) }
        addToSpeed(Statement.If("road_class == MOTORWAY", Statement.Op.LIMIT, "60"))   // conditional: not a general limit
    }

    @Test
    fun speedLimitIsTheLowestUnconditionalLimit() {
        assertEquals(80.0, PackRouting.speedLimit(limited(100, 80))!!, 0.0)
        assertNull(PackRouting.speedLimit(limited()))
        assertNull(PackRouting.speedLimit(PackRouting.dimensionModel(3.2, 2.3, 7.0, 3.5)))
    }

    @Test
    fun epsilonOnlyForSpeedLimitedVehicles() {
        assertEquals(GraphHopperRoutingService.ROUTING_EPSILON, GraphHopperRoutingService.epsilonFor(limited(80)), 0.0)
        assertEquals(GraphHopperRoutingService.ROUTING_EPSILON, GraphHopperRoutingService.epsilonFor(limited(100)), 0.0)
        assertEquals(1.0, GraphHopperRoutingService.epsilonFor(limited(120)), 0.0)
        assertEquals(1.0, GraphHopperRoutingService.epsilonFor(limited()), 0.0)
    }
}
