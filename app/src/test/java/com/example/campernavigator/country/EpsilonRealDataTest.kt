package com.example.campernavigator.country

import com.example.campernavigator.service.GraphHopperRoutingService
import com.example.campernavigator.service.PackRouting
import com.graphhopper.json.Statement
import com.graphhopper.util.CustomModel
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import java.io.File
import java.util.Locale
import kotlin.random.Random

/**
 * Route quality with the app's A* epsilon ([GraphHopperRoutingService.epsilonFor]) against the exact search, on random
 * routes in every real country pack, for a camper and a camper with trailer (80 km/h). CAMPER_TEST_VEHICLES=trailer80
 * limits the variants. Skipped unless
 * CAMPER_TEST_COUNTRIES names the extracted packs; CAMPER_TEST_OUT=<file> gets the report.
 */
class EpsilonRealDataTest {

    private fun env(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }

    @Test
    fun epsilonKeepsRoutesNearOptimal() {
        val dir = env("CAMPER_TEST_COUNTRIES")
        assumeTrue(dir != null)
        val out = env("CAMPER_TEST_OUT")?.let { java.io.PrintStream(java.io.FileOutputStream(it), true, "UTF-8") } ?: System.out
        val packs = File(dir!!).listFiles { f -> File(f, "manifest.json").isFile }!!.sortedBy { it.name }.map {
            CountryPack(it, JSONObject(File(it, "manifest.json").readText()))
        }
        val camper = PackRouting.dimensionModel(3.2, 2.3, 7.0, 3.5)
        val trailer = CustomModel.merge(PackRouting.dimensionModel(3.22, 2.35, 11.7, 4.4), CustomModel().apply {
            addToSpeed(Statement.If("true", Statement.Op.LIMIT, "80"))
        })
        val failures = ArrayList<String>()
        val variants = listOf("camper" to camper, "trailer80" to trailer).filter { env("CAMPER_TEST_VEHICLES")?.split(",")?.contains(it.first) ?: true }
        for ((vehicleName, vehicle) in variants) {
            // the app's policy: epsilon only for vehicles with a speed limit
            val epsilon = GraphHopperRoutingService.epsilonFor(vehicle)
            if (epsilon == 1.0) { out.println("$vehicleName: exact search (no speed limit), nothing to compare"); continue }
            for (p in packs) {
                val model = PackRouting.effectiveModel(PackRouting.loadModel(p.modelFile), vehicle, false)
                val g = CountryGraph(p, PackRouting.load(p.graphDir, model, useLandmarks = true))
                try {
                    val rnd = Random(p.code.hashCode())
                    val b = p.bounds
                    fun randomPoint(): LatLng? {
                        repeat(200) {
                            val q = LatLng(b.minLat + rnd.nextDouble() * (b.maxLat - b.minLat), b.minLon + rnd.nextDouble() * (b.maxLon - b.minLon))
                            if (p.inCore(q.latitude, q.longitude) && g.node(q.latitude, q.longitude) >= 0) return q
                        }
                        return null
                    }
                    var n = 0
                    var sumRatio = 0.0
                    var maxRatio = 1.0
                    var exactMs = 0L
                    var epsMs = 0L
                    var maxEpsMs = 0L
                    var minDiff = 0.0
                    var tries = 0
                    var slower = 0
                    var worstSlowdown = 0.0
                    while (n < PAIRS && tries++ < PAIRS * 5) {
                        val a = randomPoint() ?: break
                        val c = randomPoint() ?: break
                        if (CrossBorderRouter.distanceM(a, c) < 20_000) continue
                        fun route(eps: Double) = g.hopper.route(GraphHopperRoutingService.newRequest(g.hopper, listOf(a, c), false, full = false, epsilon = eps))
                        // alternate the order: the first query warms the memory-mapped pages for the second
                        fun timed(eps: Double): Pair<com.graphhopper.GHResponse, Long> {
                            val t = System.nanoTime()
                            return route(eps) to (System.nanoTime() - t) / 1_000_000
                        }
                        val epsFirst = n % 2 == 1
                        val first = timed(if (epsFirst) epsilon else 1.0)
                        val second = timed(if (epsFirst) 1.0 else epsilon)
                        val (exact, te) = if (epsFirst) second else first
                        val (eps, tq) = if (epsFirst) first else second
                        if (exact.hasErrors() || eps.hasErrors()) continue   // e.g. island without ferry access
                        val ratio = eps.best.routeWeight / exact.best.routeWeight
                        n++
                        sumRatio += ratio
                        maxRatio = maxOf(maxRatio, ratio)
                        minDiff = maxOf(minDiff, (eps.best.time - exact.best.time) / 60000.0)
                        exactMs += te
                        epsMs += tq
                        maxEpsMs = maxOf(maxEpsMs, tq)
                        if (tq > 2 * te + 50) slower++
                        worstSlowdown = maxOf(worstSlowdown, (tq + 1.0) / (te + 1.0))
                    }
                    if (n == 0) continue
                    val mean = sumRatio / n
                    out.println(String.format(Locale.ROOT, "%-9s %s: %2d routes | weight +%.2f%% mean, +%.2f%% max | time +%.1f min max | " +
                        "exact %6d ms, eps %5d ms (max %4d ms) | %d routes >2x slower, worst x%.1f", vehicleName, p.code, n, 100 * (mean - 1),
                        100 * (maxRatio - 1), minDiff, exactMs, epsMs, maxEpsMs, slower, worstSlowdown))
                    if (mean > 1.01 || maxRatio > 1.05) failures.add("$vehicleName ${p.code}: mean $mean max $maxRatio")
                } finally {
                    g.hopper.close()
                }
            }
        }
        assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    companion object {
        const val PAIRS = 30
    }
}
