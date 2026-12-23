package com.example.campernavigator.country

import com.example.campernavigator.service.GraphHopperRoutingService
import com.example.campernavigator.service.PackRouting
import com.example.campernavigator.service.Route
import com.example.campernavigator.service.RouteFeature
import com.example.campernavigator.service.RouteLabels
import com.graphhopper.json.Statement
import com.graphhopper.util.CustomModel
import org.json.JSONObject
import com.example.campernavigator.model.VehicleProfile
import com.example.campernavigator.model.VehicleType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import java.io.File
import java.util.Locale

/**
 * Alternative routes on real country packs for a camper with trailer (80 km/h, as on the Pi). Skipped unless
 * CAMPER_TEST_COUNTRIES names a directory with extracted packs; CAMPER_TEST_OUT=<file> gets the output.
 */
class AlternativesRealDataTest {
    private val cases = listOf(
        "Haag>Rosenheim" to (LatLng(48.1437, 12.0970) to LatLng(47.8561, 12.1289)),
        "Muenchen>Flughafen" to (LatLng(48.1374, 11.5755) to LatLng(48.3538, 11.7861)),
        "Muenchen>Nuernberg" to (LatLng(48.1374, 11.5755) to LatLng(49.4521, 11.0767)),
        "Salzburg>Graz" to (LatLng(47.8095, 13.0550) to LatLng(47.0707, 15.4395)),
        "Zagreb>Split" to (LatLng(45.8150, 15.9819) to LatLng(43.5081, 16.4402)),
        "Hamburg>Muenchen" to (LatLng(53.5511, 9.9937) to LatLng(48.1374, 11.5755)),
        "Haag>Zaton" to (LatLng(48.14373, 12.09690) to LatLng(44.23389, 15.16885)),
        "Muenchen>Wien" to (LatLng(48.1374, 11.5755) to LatLng(48.2082, 16.3738)),
        "Muenchen>Venedig" to (LatLng(48.1374, 11.5755) to LatLng(45.4384, 12.3271)),
        "Hamburg>Split" to (LatLng(53.5511, 9.9937) to LatLng(43.5081, 16.4402)),
    )

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    /** The road refs (else names) with the most kilometres on [r] that [best] drives less. */
    private fun via(best: Route, r: Route): String {
        fun km(route: Route): Map<String, Double> {
            val out = HashMap<String, Double>()
            for (ins in route.instructions) {
                val n = ins.streetName?.takeIf { it.isNotBlank() } ?: continue
                out[n] = (out[n] ?: 0.0) + ins.distance / 1000
            }
            return out
        }
        val b = km(best)
        return km(r).entries.map { it.key to it.value - (b[it.key] ?: 0.0) }.filter { it.second > 1 }
            .sortedByDescending { it.second }.take(2).joinToString { "${it.first} ${it.second.toInt()} km" }
    }

    /** Runs [block] with all packs loaded for the camper with trailer (80 km/h); skipped without packs. */
    private fun withPacks(block: (CountrySnapshot, java.io.PrintStream) -> Unit) {
        val dir = env("CAMPER_TEST_COUNTRIES")
        assumeTrue(dir != null)
        val out = env("CAMPER_TEST_OUT")?.let { java.io.PrintStream(java.io.FileOutputStream(it, true), true, "UTF-8") } ?: System.out
        val packs = File(dir!!).listFiles { f -> File(f, "manifest.json").isFile }!!.sortedBy { it.name }.map {
            CountryPack(it, JSONObject(File(it, "manifest.json").readText()))
        }
        val vehicle = CustomModel.merge(PackRouting.dimensionModel(3.22, 2.35, 11.7, 4.4), CustomModel().apply {
            addToSpeed(Statement.If("true", Statement.Op.LIMIT, "80"))
        })
        val previousEpsilon = GraphHopperRoutingService.defaultEpsilon
        GraphHopperRoutingService.defaultEpsilon = GraphHopperRoutingService.epsilonFor(vehicle)
        val graphs = packs.associate { p ->
            val model = PackRouting.effectiveModel(PackRouting.loadModel(p.modelFile), vehicle, false)
            p.code to CountryGraph(p, PackRouting.load(p.graphDir, model, useLandmarks = true))
        }
        try {
            block(CountrySnapshot(graphs, BorderOverlay(packs)), out)
        } finally {
            GraphHopperRoutingService.defaultEpsilon = previousEpsilon
            graphs.values.forEach { runCatching { it.hopper.close() } }
        }
    }

    /** The app's way: CountryRoutingService gives alternatives for the route it returned last, and only for that. */
    @Test
    fun serviceGivesAlternativesForItsLastRoute() = withPacks { snap, out ->
        val service = CountryRoutingService { snap }
        val profile = VehicleProfile("Test", VehicleType.CAMPER, 3.22, 2.35, 11.7, 4.4)
        runBlocking {
            val route = service.calculateRoute(LatLng(48.1374, 11.5755), LatLng(48.2082, 16.3738), profile, hasTrailer = false)!!
            val updates = ArrayList<Int>()
            val alts = service.alternatives(route) { updates.add(it.size) }
            out.println("service: Muenchen>Wien ${alts.size} alternatives, updates $updates")
            assertTrue(alts.isNotEmpty())
            assertEquals(alts.size, updates.last())
            assertTrue(service.alternatives(route.copy()).isEmpty())   // not the route it returned
            // a new route replaces the old one
            val other = service.calculateRoute(LatLng(48.1437, 12.0970), LatLng(47.8561, 12.1289), profile, hasTrailer = false)!!
            assertTrue(service.alternatives(route).isEmpty())
            assertTrue(service.alternatives(other).isNotEmpty())
        }
        service.close()
    }

    /** With waypoints: alternatives found the app's way, and every one still drives through all waypoints. */
    @Test
    fun alternativesKeepTheWaypoints() = withPacks { snap, out ->
        val muenchen = LatLng(48.1374, 11.5755)
        val waypointCases = listOf(
            Triple("Muenchen>Nuernberg via Ingolstadt", listOf(muenchen, LatLng(48.8000, 11.4200)), LatLng(49.4521, 11.0767)),
            Triple("Muenchen>Wien via Salzburg", listOf(muenchen, LatLng(47.8095, 13.0550)), LatLng(48.2082, 16.3738)),
            Triple("Haag>Zaton via Ljubljana", listOf(LatLng(48.14373, 12.09690), LatLng(46.0569, 14.5058)), LatLng(44.23389, 15.16885)),
            Triple("Salzburg>Graz via Liezen", listOf(LatLng(47.8095, 13.0550), LatLng(47.5667, 14.2333)), LatLng(47.0707, 15.4395)),
        )
        val service = CountryRoutingService { snap }
        val profile = VehicleProfile("Test", VehicleType.CAMPER, 3.22, 2.35, 11.7, 4.4)
        var withAlternatives = 0
        runBlocking {
            for ((name, startAndVia, end) in waypointCases) {
                val t0 = System.currentTimeMillis()
                val route = service.calculateRoute(startAndVia[0], end, profile, hasTrailer = false, waypoints = startAndVia.drop(1))!!
                val t1 = System.currentTimeMillis()
                val alts = service.alternatives(route)
                out.println(String.format(Locale.ROOT, "%s: best %.0f min %.0f km in %d ms, %d alternatives in %d ms", name,
                    route.time / 60000.0, route.distance / 1000, t1 - t0, alts.size, System.currentTimeMillis() - t1))
                val labels = RouteLabels.describe(route, alts, 4.4)
                for (c in labels) {
                    out.println("    | %-26s %-22s %8s %5d km | %s".format(Locale.ROOT, c.title, c.subtitle,
                        RouteLabels.formatDuration(c.route.time), (c.route.distance / 1000).toInt(), c.features.joinToString(" · ") { it.text }))
                }
                for (r in listOf(route) + alts) for (w in startAndVia.drop(1)) {
                    val d = r.points.minOf { CrossBorderRouter.distanceM(it, w) }
                    assertTrue("$name: waypoint $w ${d.toInt()} m off the route", d < 1500)
                }
                if (alts.isNotEmpty()) withAlternatives++
            }
        }
        service.close()
        out.println("$withAlternatives of ${waypointCases.size} routes with waypoints with alternatives")
        assertTrue("$withAlternatives of ${waypointCases.size}", withAlternatives >= waypointCases.size - 1)
    }

    @Test
    fun findsAlternatives() = withPacks { snap, out ->
        val graphs = snap.graphs
        var withAlternatives = 0
        run {
            for ((name, ab) in cases) {
                val router = CrossBorderRouter(graphs, snap.overlay)
                if (router.homeOf(ab.first) == null || router.homeOf(ab.second) == null) continue
                val t0 = System.currentTimeMillis()
                val plan = router.solve(ab.first, ab.second, hasTrailer = false) ?: run { out.println("$name: no route"); null } ?: continue
                val best = RouteBuilder(snap, false).build(listOf(plan.legs))
                val t1 = System.currentTimeMillis()
                out.println(String.format(Locale.ROOT, "%s: best %.0f min %.0f km (%s) in %d ms", name, best.route.time / 60000.0,
                    best.route.distance / 1000, plan.description, t1 - t0))
                var firstMs = -1L
                val alts = AlternativeRoutes(snap, log = { out.println("    $it") }).find(best) {
                    if (firstMs < 0) firstMs = System.currentTimeMillis() - t1
                }
                out.println("  alternatives in ${System.currentTimeMillis() - t1} ms (first after $firstMs ms):")
                for (a in alts) {
                    val share = AlternativeRoutes.share(a, AlternativeRoutes.Option(best, "best"))
                    out.println(String.format(Locale.ROOT, "    %-10s %+5.0f min %5.0f km  share %3.0f%%  via %s", a.source,
                        (a.route.time - best.route.time) / 60000.0, a.route.distance / 1000, 100 * share, via(best.route, a.route)))
                    assertTrue(a.route.time <= best.route.time * AlternativeRoutes.MAX_TIME_FACTOR)
                }
                // different enough from each other, every one
                val all = listOf(AlternativeRoutes.Option(best, "best")) + alts
                for (i in all.indices) for (j in i + 1 until all.size) {
                    val s = maxOf(AlternativeRoutes.share(all[i], all[j]), AlternativeRoutes.share(all[j], all[i]))
                    assertTrue("$name: ${all[i].source}/${all[j].source} share $s", s <= AlternativeRoutes.MAX_SHARE + 1e-9)
                }
                val labels = RouteLabels.describe(best.route, alts.map { it.route })
                assertEquals("$name: titles ${labels.map { it.title }}", labels.size, labels.map { it.title }.toSet().size)
                for (c in labels) {
                    out.println("    | %-26s %-22s %8s %5d km | %s".format(Locale.ROOT, c.title, c.subtitle,
                        RouteLabels.formatDuration(c.route.time), (c.route.distance / 1000).toInt(), c.features.joinToString(" · ") { it.text }))
                    val heavy = RouteLabels.features(c.route, 4.4)
                    out.println("    | %-26s %-22s %8s %8s | %s".format(Locale.ROOT, "", "über 3,5 t:", "", "", heavy.joinToString(" · ") { it.text }))
                    // the German Lkw-Maut on motorways and federal roads is no toll for a motorhome
                    if (name.startsWith("Muenchen>Nuernberg") || name.startsWith("Haag>Rosenheim")) {
                        assertTrue("$name: $heavy", heavy.none { it.kind == RouteFeature.Kind.TOLL })
                    }
                }
                if (alts.isNotEmpty()) withAlternatives++
            }
        }
        out.println("$withAlternatives of ${cases.size} routes with alternatives")
        assertTrue("$withAlternatives of ${cases.size} routes with alternatives", withAlternatives >= cases.size - 2)
    }
}
