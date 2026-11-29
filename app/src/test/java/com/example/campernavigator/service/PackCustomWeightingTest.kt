package com.example.campernavigator.service

import com.graphhopper.GraphHopper
import com.graphhopper.GraphHopperConfig
import com.graphhopper.config.Profile
import com.graphhopper.routing.DefaultWeightingFactory
import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.CustomModel
import com.graphhopper.util.PMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Compares [PackCustomWeighting] with GraphHopper's real (Janino based) CustomWeighting edge by edge.
 * Needs a real graph, so it is skipped unless these environment variables are set:
 *   CAMPER_TEST_GRAPH          GraphHopper graph directory built with the base model
 *   CAMPER_TEST_MODEL          base custom model json (the model shipped in the map pack)
 *   CAMPER_TEST_VEHICLE_MODEL  optional vehicle custom model json (models/custom_model.json of a .vpk)
 */
class PackCustomWeightingTest {

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    private fun load(graphDir: String, model: CustomModel): GraphHopper {
        fun open(): GraphHopper {
            val hopper = GraphHopper()
            hopper.init(GraphHopperConfig().apply {
                putObject("graph.location", graphDir)
                putObject("graph.dataaccess.default_type", "MMAP")
                putObject("graph.profiles.check", false)
                putObject("graph.encoded_values.check", false)
                putObject("import.osm.ignored_highways", "")
                setProfiles(listOf(Profile("camper").setCustomModel(model)))
            })
            return hopper
        }
        val first = open()
        try {
            check(first.load()) { "Graph could not be loaded from $graphDir" }
            return first
        } catch (e: IllegalStateException) {
            // Same hash sync as PackRouting: the import used a profile with a different config hash.
            val expected = Regex("""config: ([\w|,-]+)""").find(e.message ?: "")?.groupValues?.get(1) ?: throw e
            first.close()
            patchProfiles(File(graphDir), expected)
            val hopper = open()
            check(hopper.load()) { "Graph could not be loaded from $graphDir after hash sync" }
            return hopper
        }
    }

    private fun patchProfiles(dir: File, newProfiles: String) {
        val propsFile = File(dir, "properties")
        val bytes = propsFile.readBytes()
        val text = String(bytes, 100, bytes.size - 100, Charsets.UTF_8)
        val patched = text.split("\n").joinToString("\n") { if (it.startsWith("profiles=")) "profiles=$newProfiles" else it }
        val body = patched.toByteArray(Charsets.UTF_8)
        val header = bytes.copyOfRange(0, 100)
        java.nio.ByteBuffer.wrap(header).putLong(4, body.size.toLong())
        propsFile.writeBytes(header + body)
    }

    private fun ghWeighting(hopper: GraphHopper, model: CustomModel): Weighting =
        DefaultWeightingFactory(hopper.baseGraph, hopper.encodingManager)
            .createWeighting(Profile("camper").setCustomModel(model), PMap(), false)

    private fun close(a: Double, b: Double) =
        (a.isInfinite() && b.isInfinite()) || Math.abs(a - b) <= 1e-9 * Math.max(1.0, Math.abs(a))

    private fun compare(label: String, hopper: GraphHopper, model: CustomModel): Weighting {
        val expected = ghWeighting(hopper, model)
        val actual = PackCustomWeighting(hopper.encodingManager, model)
        val iter = hopper.baseGraph.allEdges
        var edges = 0
        var blocked = 0
        var diffs = 0
        while (iter.next()) {
            edges++
            for (reverse in booleanArrayOf(false, true)) {
                val we = expected.calcEdgeWeight(iter, reverse)
                val wa = actual.calcEdgeWeight(iter, reverse)
                if (we.isInfinite()) blocked++
                val me = if (we.isInfinite()) 0L else expected.calcEdgeMillis(iter, reverse)
                val ma = if (wa.isInfinite()) 0L else actual.calcEdgeMillis(iter, reverse)
                if (!close(we, wa) || me != ma) {
                    if (diffs++ < 10) println("$label DIFF edge ${iter.edge} rev=$reverse gh=$we/$me mine=$wa/$ma")
                }
            }
        }
        println("$label: edges=$edges blockedDirections=$blocked diffs=$diffs minWeightPerDistance gh=${expected.calcMinWeightPerDistance()} mine=${actual.calcMinWeightPerDistance()}")
        assertEquals("$label: weight differences", 0, diffs)
        assertEquals("$label: min weight per distance", expected.calcMinWeightPerDistance(), actual.calcMinWeightPerDistance(), 1e-12)
        return actual
    }

    @Test
    fun baseModelMatchesGraphHopper() {
        val graph = env("CAMPER_TEST_GRAPH")
        val modelFile = env("CAMPER_TEST_MODEL")
        assumeTrue(graph != null && modelFile != null)
        val base = PackCustomWeighting.parseModel(File(modelFile!!).readText())
        val hopper = load(graph!!, base)
        try {
            compare("base", hopper, base)
        } finally {
            hopper.close()
        }
    }

    @Test
    fun mergedVehicleModelMatchesGraphHopperAndOnlyRaisesWeights() {
        val graph = env("CAMPER_TEST_GRAPH")
        val modelFile = env("CAMPER_TEST_MODEL")
        val vehicleFile = env("CAMPER_TEST_VEHICLE_MODEL")
        assumeTrue(graph != null && modelFile != null && vehicleFile != null)
        val base = PackCustomWeighting.parseModel(File(modelFile!!).readText())
        val vehicle = PackCustomWeighting.parseModel(File(vehicleFile!!).readText())
        val merged = CustomModel.merge(base, vehicle)
        val hopper = load(graph!!, base)
        try {
            val mine = compare("merged", hopper, merged)
            val baseWeighting = PackCustomWeighting(hopper.encodingManager, base)
            val iter = hopper.baseGraph.allEdges
            while (iter.next()) {
                for (reverse in booleanArrayOf(false, true)) {
                    val wb = baseWeighting.calcEdgeWeight(iter, reverse)
                    val wm = mine.calcEdgeWeight(iter, reverse)
                    assertTrue("vehicle model lowered weight on edge ${iter.edge}: $wb -> $wm", wm >= wb - 1e-9)
                }
            }
        } finally {
            hopper.close()
        }
    }
}
