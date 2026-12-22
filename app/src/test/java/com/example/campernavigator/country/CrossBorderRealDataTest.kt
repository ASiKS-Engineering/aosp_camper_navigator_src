package com.example.campernavigator.country

import com.example.campernavigator.service.GraphHopperRoutingService
import com.example.campernavigator.service.PackRouting
import com.example.campernavigator.service.Route
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import java.io.File
import java.util.Locale

/**
 * Routing across real country packs, as the app does it (without Android: no CountryRoutingService/FileLogger).
 * Skipped unless CAMPER_TEST_COUNTRIES names a directory with extracted packs (<dir>/<CC>/manifest.json, graph/, …).
 * Optional CAMPER_TEST_CASES: "Name:lat,lon>Name:lat,lon;…" instead of the built-in cases.
 */
class CrossBorderRealDataTest {

    private val places = mapOf(
        "Muenchen" to LatLng(48.1374, 11.5755), "Wien" to LatLng(48.2082, 16.3738), "Hamburg" to LatLng(53.5511, 9.9937),
        "Graz" to LatLng(47.0707, 15.4395), "Innsbruck" to LatLng(47.2692, 11.4041), "Salzburg" to LatLng(47.8095, 13.0550),
        "Klagenfurt" to LatLng(46.6247, 14.3053), "Stuttgart" to LatLng(48.7758, 9.1829), "Bregenz" to LatLng(47.5025, 9.7390),
        "Riezlern" to LatLng(47.3570, 10.1900), "Venedig" to LatLng(45.4384, 12.3271), "Ljubljana" to LatLng(46.0569, 14.5058),
        "Zagreb" to LatLng(45.8150, 15.9819), "Triest" to LatLng(45.6495, 13.7768), "Rijeka" to LatLng(45.3271, 14.4422),
        "Pula" to LatLng(44.8666, 13.8496), "Split" to LatLng(43.5081, 16.4402), "Bozen" to LatLng(46.4983, 11.3548),
        "Mailand" to LatLng(45.4642, 9.1900), "Koper" to LatLng(45.5481, 13.7301), "Berlin" to LatLng(52.5200, 13.4050),
        "Rom" to LatLng(41.9028, 12.4964), "Kufstein" to LatLng(47.5830, 12.1700), "Rosenheim" to LatLng(47.8561, 12.1289),
    )

    private val defaultCases = listOf(
        "Muenchen>Wien", "Hamburg>Graz", "Wien>Bregenz", "Klagenfurt>Stuttgart", "Salzburg>Innsbruck", "Innsbruck>Riezlern",
        "Rosenheim>Kufstein", "Muenchen>Venedig", "Muenchen>Ljubljana", "Wien>Zagreb", "Ljubljana>Triest", "Zagreb>Rijeka",
        "Bozen>Innsbruck", "Triest>Pula", "Mailand>Wien", "Koper>Triest", "Hamburg>Split", "Berlin>Rom",
    )

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    @Test
    fun routesAcrossCountries() {
        val dir = env("CAMPER_TEST_COUNTRIES")
        assumeTrue(dir != null)
        // optional: CAMPER_TEST_OUT=<file> gets the output (gradle keeps test stdout in its reports only)
        env("CAMPER_TEST_OUT")?.let { System.setOut(java.io.PrintStream(java.io.FileOutputStream(it), true, "UTF-8")) }
        val packs = File(dir!!).listFiles { f -> File(f, "manifest.json").isFile }!!.sortedBy { it.name }.map {
            CountryPack(it, JSONObject(File(it, "manifest.json").readText()))
        }
        println("packs: ${packs.joinToString { "${it.code} ${it.packageId}" }}")
        val vehicle = PackRouting.dimensionModel(3.2, 2.3, 7.0, 3.5)
        var t0 = System.currentTimeMillis()
        val graphs = packs.associate { p ->
            val model = PackRouting.effectiveModel(PackRouting.loadModel(p.modelFile), vehicle, false)
            p.code to CountryGraph(p, PackRouting.load(p.graphDir, model, useLandmarks = true) { println("${p.code}: $it") })
        }
        println("graphs loaded in ${System.currentTimeMillis() - t0} ms")
        t0 = System.currentTimeMillis()
        val overlay = BorderOverlay(packs)
        println("overlay: ${overlay.gates.size} gates in ${System.currentTimeMillis() - t0} ms; per country " +
            packs.joinToString { "${it.code}=${overlay.gatesOf(it.code).size}" })
        val router = CrossBorderRouter(graphs, overlay) { println("  $it") }

        val cases = env("CAMPER_TEST_CASES")?.split(";")?.map { c ->
            val (a, b) = c.split(">").map { p -> p.substringBefore(":") to p.substringAfter(":").split(",").let { LatLng(it[0].toDouble(), it[1].toDouble()) } }
            Triple("${a.first}>${b.first}", a.second, b.second)
        } ?: defaultCases.map { c -> c.split(">").let { Triple(c, places.getValue(it[0]), places.getValue(it[1])) } }

        val failures = ArrayList<String>()
        try {
            for (pass in 0..1) {   // pass 0 warms the memory-mapped graphs and the JIT
                if (pass == 1) println(String.format(Locale.ROOT, "%-22s | %7s %7s | %8s %6s %6s | %s", "case", "first", "final", "min", "km", "legs", "via"))
                for ((name, a, b) in cases) {
                    val start = System.nanoTime()
                    var first = -1L
                    var firstMin = 0.0
                    val plan = try {
                        router.solve(a, b, hasTrailer = false) { p ->
                            if (first < 0) { first = (System.nanoTime() - start) / 1_000_000; firstMin = p.cost.timeMs / 60000.0 }
                        }
                    } catch (e: CrossBorderRouter.OutsideException) {
                        if (pass == 1) println("$name: ${e.message}")
                        continue
                    }
                    val total = (System.nanoTime() - start) / 1_000_000
                    if (pass == 0) continue
                    if (plan == null) {
                        for (g in graphs.values) {
                            if (g.node(a.latitude, a.longitude) < 0 || g.node(b.latitude, b.longitude) < 0) continue
                            val r = g.hopper.route(GraphHopperRoutingService.newRequest(g.hopper, listOf(a, b), false, full = false))
                            println("  debug $name in ${g.code}: ${r.errors}")
                        }
                    }
                    if (plan == null) { failures.add("$name: no route"); continue }
                    val route = build(graphs, plan)
                    checkContinuous(name, route)
                    println(String.format(Locale.ROOT, "%-22s | %5d ms %5d ms | %8.1f %6.0f %6d | %s%s", name, first, total,
                        route.time / 60000.0, route.distance / 1000, plan.legs.size, plan.description,
                        if (firstMin > plan.cost.timeMs / 60000.0 + 0.5) String.format(Locale.ROOT, "  (first route %.1f min)", firstMin) else ""))
                }
            }
        } finally {
            graphs.values.forEach { it.hopper.close() }
        }
        assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    /** Without a route within the no-route time limit the search ends with a readable error instead of going on. */
    @Test
    fun givesUpWithoutRoute() {
        val dir = env("CAMPER_TEST_COUNTRIES")
        assumeTrue(dir != null)
        val packs = File(dir!!).listFiles { f -> File(f, "manifest.json").isFile }!!.sortedBy { it.name }.map {
            CountryPack(it, JSONObject(File(it, "manifest.json").readText()))
        }
        assumeTrue(packs.any { it.code == "DE" } && packs.any { it.code == "HR" })
        val vehicle = PackRouting.dimensionModel(3.2, 2.3, 7.0, 3.5)
        val graphs = packs.associate { p ->
            val model = PackRouting.effectiveModel(PackRouting.loadModel(p.modelFile), vehicle, false)
            p.code to CountryGraph(p, PackRouting.load(p.graphDir, model, useLandmarks = true) {})
        }
        try {
            // no time at all: the search stops before the first candidate (DE→HR has no single-graph route)
            val router = CrossBorderRouter(graphs, BorderOverlay(packs), noRouteTimeoutMs = 0)
            try {
                router.solve(places.getValue("Muenchen"), places.getValue("Split"), hasTrailer = false)
                fail("no NoRouteException")
            } catch (e: CrossBorderRouter.NoRouteException) {
                assertTrue(e.message!!, e.message!!.startsWith("Keine Route gefunden"))
            }
        } finally {
            graphs.values.forEach { it.hopper.close() }
        }
    }

    private fun build(graphs: Map<String, CountryGraph>, plan: Plan): Route {
        val routes = plan.legs.map { leg ->
            val g = graphs.getValue(leg.country)
            val resp = g.hopper.route(GraphHopperRoutingService.newRequest(g.hopper, listOf(leg.from, leg.to), false, full = true))
            assertTrue("leg ${leg.country}: ${resp.errors}", !resp.hasErrors())
            GraphHopperRoutingService.toRoute(g.hopper, resp.best)
        }
        return RouteStitcher.concat(routes, List(routes.size - 1) { RouteStitcher.Join.BORDER })
    }

    /** No jumps between consecutive points at the joins. */
    private fun checkContinuous(name: String, route: Route) {
        val maxGap = route.points.zipWithNext().maxOf { (p, q) -> CrossBorderRouter.distanceM(p, q) }
        assertTrue("$name: gap of $maxGap m", maxGap < 20_000)   // ferries/long straight motorway edges stay well below
        assertTrue("$name: speeds ${route.segmentSpeedKmh?.size} for ${route.points.size} points",
            route.segmentSpeedKmh == null || route.segmentSpeedKmh!!.size == route.points.size - 1)
    }
}
