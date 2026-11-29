package com.example.campernavigator.service

import com.graphhopper.GHRequest
import com.graphhopper.GHResponse
import com.graphhopper.GraphHopper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * End-to-end check of [PackRouting] on a real graph: with landmarks the result must equal plain A*, but visit far
 * fewer nodes. Skipped unless CAMPER_TEST_GRAPH and CAMPER_TEST_MODEL are set (see [PackCustomWeightingTest]).
 */
class PackRoutingTest {

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    private fun route(hopper: GraphHopper, from: DoubleArray, to: DoubleArray, lm: Boolean): GHResponse {
        val request = GHRequest(from[0], from[1], to[0], to[1]).setProfile(PackRouting.PROFILE_NAME)
        request.algorithm = "astarbi"
        request.putHint("ch.disable", true)
        request.putHint("lm.disable", !lm)
        return hopper.route(request)
    }

    private fun visited(r: GHResponse) = (r.hints.getInt("visited_nodes.sum", -1))

    private fun check(label: String, hopper: GraphHopper, from: DoubleArray, to: DoubleArray, expectFewer: Boolean = true) {
        val plain = route(hopper, from, to, lm = false)
        val withLm = route(hopper, from, to, lm = true)
        assertFalse("$label plain: ${plain.errors}", plain.hasErrors())
        assertFalse("$label lm: ${withLm.errors}", withLm.hasErrors())
        println("$label: plain dist=${plain.best.distance} time=${plain.best.time} visited=${visited(plain)} | lm dist=${withLm.best.distance} time=${withLm.best.time} visited=${visited(withLm)}")
        assertEquals("$label distance", plain.best.distance, withLm.best.distance, 1.0)
        assertEquals("$label time", plain.best.time.toDouble(), withLm.best.time.toDouble(), 1000.0)
        if (expectFewer) assertTrue("$label: landmarks should reduce visited nodes", visited(withLm) < visited(plain))
    }

    @Test
    fun landmarksGiveSameRouteWithFewerNodes() {
        val graph = env("CAMPER_TEST_GRAPH")
        val modelFile = env("CAMPER_TEST_MODEL")
        assumeTrue(graph != null && modelFile != null)
        val base = PackRouting.loadModel(File(modelFile!!))
        val vehicleFile = env("CAMPER_TEST_VEHICLE_MODEL")
        val vehicle = vehicleFile?.let { PackRouting.loadModel(File(it)) }
        for ((label, model) in listOf(
            "base" to PackRouting.effectiveModel(base, null, false),
            "vehicle" to PackRouting.effectiveModel(base, vehicle, false),
            "shortest" to PackRouting.effectiveModel(base, vehicle, true)
        )) {
            val hopper = PackRouting.load(File(graph!!), model, useLandmarks = true) { println(it) }
            try {
                val fewer = label != "shortest"
                check("$label Ljubljana-Koper", hopper, doubleArrayOf(46.0569, 14.5058), doubleArrayOf(45.5481, 13.7301), fewer)
                check("$label Ljubljana-MurskaSobota", hopper, doubleArrayOf(46.0569, 14.5058), doubleArrayOf(46.6581, 16.1610), fewer)
            } finally {
                hopper.close()
            }
        }
    }
}
