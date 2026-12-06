package com.example.campernavigator.service

import com.graphhopper.GraphHopper
import com.graphhopper.GraphHopperConfig
import com.graphhopper.config.Profile
import com.graphhopper.json.Statement
import com.graphhopper.util.CustomModel
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * A motorway "A 8" running north along lon 11.0 (one-way, nodes every ~111 m from lat 48.000 to 48.020), with an
 * on-ramp joining at 48.004 and an exit leaving at 48.010. Imported once with and once without road_class_link.
 */
class ExitFinderTest {

    companion object {
        private const val LON = 11.0
        private const val STEP = 0.001 // ~111 m

        private lateinit var dir: File
        private lateinit var withLink: GraphHopper
        private lateinit var withoutLink: GraphHopper

        private fun osm(): String {
            val sb = StringBuilder("<?xml version='1.0' encoding='UTF-8'?>\n<osm version='0.6' generator='test'>\n")
            for (i in 0..20) sb.append("<node id='${i + 1}' lat='${48.0 + i * STEP}' lon='$LON'/>\n")
            // on-ramp from the west into node 48.004 (id 5), exit from node 48.010 (id 11) to the east
            sb.append("<node id='100' lat='48.002' lon='10.997'/>\n<node id='101' lat='48.003' lon='10.9985'/>\n")
            sb.append("<node id='200' lat='48.011' lon='11.0015'/>\n<node id='201' lat='48.012' lon='11.003'/>\n")
            sb.append("<way id='1'>")
            for (i in 0..20) sb.append("<nd ref='${i + 1}'/>")
            sb.append("<tag k='highway' v='motorway'/><tag k='ref' v='A 8'/><tag k='oneway' v='yes'/></way>\n")
            sb.append("<way id='2'><nd ref='100'/><nd ref='101'/><nd ref='5'/>" +
                "<tag k='highway' v='motorway_link'/><tag k='oneway' v='yes'/></way>\n")
            sb.append("<way id='3'><nd ref='11'/><nd ref='200'/><nd ref='201'/>" +
                "<tag k='highway' v='motorway_link'/><tag k='oneway' v='yes'/><tag k='destination' v='Irschenberg'/></way>\n")
            sb.append("</osm>\n")
            return sb.toString()
        }

        private fun import(osmFile: File, graphDir: File, encodedValues: String): GraphHopper {
            val model = CustomModel()
                .addToSpeed(Statement.If("true", Statement.Op.LIMIT, "car_average_speed"))
                .addToPriority(Statement.If("!car_access", Statement.Op.MULTIPLY, "0"))
            val hopper = GraphHopper()
            hopper.init(GraphHopperConfig().apply {
                putObject("datareader.file", osmFile.absolutePath)
                putObject("graph.location", graphDir.absolutePath)
                putObject("graph.encoded_values", encodedValues)
                putObject("import.osm.ignored_highways", "")
                setProfiles(listOf(Profile("car").setCustomModel(model)))
            })
            hopper.importOrLoad()
            return hopper
        }

        @BeforeClass
        @JvmStatic
        fun setUp() {
            dir = Files.createTempDirectory("exitfinder").toFile()
            val osmFile = File(dir, "map.osm").apply { writeText(osm()) }
            withLink = import(osmFile, File(dir, "with"), "car_access, car_average_speed, road_class, road_class_link")
            withoutLink = import(osmFile, File(dir, "without"), "car_access, car_average_speed, road_class")
        }

        @AfterClass
        @JvmStatic
        fun tearDown() {
            withLink.close()
            withoutLink.close()
            dir.deleteRecursively()
        }
    }

    private fun both(lat: Double, check: (RoadContext) -> Unit) {
        for (h in listOf(withLink, withoutLink)) check(ExitFinder.roadContext(h, lat, LON)!!)
    }

    @Test
    fun carriagewayIsAMotorwayWithItsNumber() = both(48.0065) {
        assertEquals("MOTORWAY", it.roadClass)
        assertEquals("A 8", it.ref)
    }

    @Test
    fun exitAheadIsFound() = both(48.0065) { assertTrue(it.exitNearby) } // ~390 m before the exit

    @Test
    fun exitJustPassedIsFound() = both(48.0115) { assertTrue(it.exitNearby) } // ~170 m after

    @Test
    fun onRampIsNoExit() = both(48.0015) { assertFalse(it.exitNearby) } // ~280 m before the on-ramp, ~950 m before the exit

    @Test
    fun farAfterTheExitNothing() = both(48.0175) { assertFalse(it.exitNearby) } // ~830 m after
}
