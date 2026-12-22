package com.example.campernavigator.country

import com.graphhopper.routing.ev.RoadClass
import com.graphhopper.routing.util.EdgeFilter
import com.graphhopper.util.FetchMode
import org.maplibre.android.geometry.LatLng
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Alternatives to a built route (no waypoints), from three sources that run in parallel:
 *  - penalty: the best route's edges cost [PENALTY_FACTOR] more, routed again; then also the first alternative's;
 *  - crossings: the cross-border search without the best route's border crossings (cross-border routes);
 *  - via points: the longest leg through a major road left and right of it (long legs; fast, each half uses the
 *    vehicle's A* epsilon, where the penalised search over hundreds of kilometres takes ~15 s on the Pi).
 * An alternative takes at most [MAX_TIME_FACTOR] times the best route's time and shares at most [MAX_SHARE] of its
 * length with the best route and every alternative taken before it (and they with it).
 */
class AlternativeRoutes(
    private val snap: CountrySnapshot,
    private val budgetMs: Long = BUDGET_MS,
    private val log: (String) -> Unit = {},
) {
    /** A route option and where it came from (for the log). */
    class Option(val built: RouteBuilder.Built, val source: String) {
        val route get() = built.route
        val segments: RouteOverlap.Segments by lazy { RouteOverlap.segments(built.route.points) }
    }

    /** Up to [MAX_ALTERNATIVES] alternatives to [best], fastest first; [onFound] gets every new selection. */
    fun find(best: RouteBuilder.Built, isActive: () -> Boolean = { true }, onFound: (List<Option>) -> Unit = {}): List<Option> {
        if (best.parts.size != 1) return emptyList()
        val t0 = System.currentTimeMillis()
        val builder = RouteBuilder(snap, best.hasTrailer)
        val bestOption = Option(best, "best")
        val legs = best.parts[0]
        val bestRepeatedM = RouteOverlap.repeatedM(best.route.points)
        val lock = Any()
        val candidates = ArrayList<Option>()
        var selected: List<Option> = emptyList()
        fun active() = isActive() && System.currentTimeMillis() - t0 < budgetMs

        fun attempt(source: String, block: () -> RouteBuilder.Built?): RouteBuilder.Built? {
            if (!active()) return null
            val t = System.currentTimeMillis()
            val built = try { block() } catch (e: Exception) {
                log("AlternativeRoutes: $source failed: ${e.message}")
                null
            }
            synchronized(lock) {
                if (built == null) {
                    log("AlternativeRoutes: $source: none (${System.currentTimeMillis() - t} ms)")
                    return null
                }
                val option = Option(built, source)
                candidates.add(option)
                val shares = (listOf(bestOption) + selected).joinToString("/") { "%.0f".format(100 * share(option, it)) }
                log("AlternativeRoutes: $source in ${System.currentTimeMillis() - t} ms: ${built.route.time / 60000} min " +
                    "(+${(built.route.time - best.route.time) / 60000}), ${(built.route.distance / 1000).toInt()} km, share $shares %")
                val next = select(bestOption, candidates)
                if (next.map { it.source } != selected.map { it.source }) {
                    selected = next
                    onFound(next)
                }
            }
            return built
        }

        val tasks = ArrayList<Callable<Unit>>()
        tasks.add(Callable {
            val p1 = attempt("penalty") {
                builder.build(best.parts, RouteBuilder.Penalty(best.edges.mapValues { listOf(it.value) }, PENALTY_FACTOR))
            }
            // a second round over hundreds of kilometres takes 15-20 s on the Pi and rarely beats the via points
            if (p1 != null && best.route.distance <= PENALTY2_MAX_M) attempt("penalty2") {
                val layers = (best.edges.keys + p1.edges.keys).associateWith { c -> listOfNotNull(best.edges[c], p1.edges[c]) }
                builder.build(best.parts, RouteBuilder.Penalty(layers, PENALTY_FACTOR))
            }
        })
        tasks.add(Callable {
            val gates = legs.mapNotNull { it.gateTo }
            if (gates.isNotEmpty()) attempt("crossings") {
                val router = CrossBorderRouter(snap.graphs, snap.overlay, log = log)
                router.solve(legs.first().from, legs.last().to, best.hasTrailer, excludeGates = gates.map { it.id }.toSet(),
                    isActive = { active() })?.let { builder.build(listOf(it.legs)) }
            }
            for (side in intArrayOf(1, -1)) attempt(if (side > 0) "via left" else "via right") { via(builder, legs, side, bestRepeatedM) }
        })
        executor.invokeAll(tasks).forEach { it.get() }
        log("AlternativeRoutes: ${selected.size} alternatives of ${candidates.size} candidates in ${System.currentTimeMillis() - t0} ms: " +
            selected.joinToString { it.source })
        return selected
    }

    /**
     * The longest leg through a point on a major road [VIA_OFFSETS] × its length to one side of its middle; the
     * next offset if the route would drive to the point and back.
     */
    private fun via(builder: RouteBuilder, legs: List<PlanLeg>, side: Int, bestRepeatedM: Double): RouteBuilder.Built? {
        val i = legs.indices.maxByOrNull { CrossBorderRouter.distanceM(legs[it].from, legs[it].to) } ?: return null
        val leg = legs[i]
        val length = CrossBorderRouter.distanceM(leg.from, leg.to)
        if (length < VIA_MIN_M) return null
        val g = snap.graphs[leg.country] ?: return null
        for (offset in VIA_OFFSETS) {
            val v = viaPoint(g, leg.from, leg.to, side * offset * length, builder) ?: continue
            val split = legs.subList(0, i) + PlanLeg(leg.country, leg.from, v, leg.gateFrom, null) +
                PlanLeg(leg.country, v, leg.to, null, leg.gateTo) + legs.subList(i + 1, legs.size)
            val built = builder.build(listOf(split))
            // a spur to the point and back is no alternative (beyond what the best route drives twice already)
            val spur = RouteOverlap.repeatedM(built.route.points) - bestRepeatedM
            if (spur <= VIA_MAX_SPUR_M) return built
            log("AlternativeRoutes: via ${fmt(v)} drives ${spur.toInt()} m twice")
        }
        return null
    }

    /**
     * Point on a motorway, trunk or primary road near the point [offsetM] (> 0: left) beside the middle of [from]–[to];
     * on a one-way road only if it runs in the direction of travel. Null if there is none close enough.
     */
    private fun viaPoint(g: CountryGraph, from: LatLng, to: LatLng, offsetM: Double, builder: RouteBuilder): LatLng? {
        val em = g.hopper.encodingManager
        if (!em.hasEncodedValue(RoadClass.KEY)) return null
        val rc = em.getEnumEncodedValue(RoadClass.KEY, RoadClass::class.java)
        val cosLat = Math.cos(Math.toRadians((from.latitude + to.latitude) / 2))
        // travel direction in metres (east, north), and the point left/right of the middle
        val dx = (to.longitude - from.longitude) * cosLat * M_PER_DEG
        val dy = (to.latitude - from.latitude) * M_PER_DEG
        val len = Math.hypot(dx, dy)
        if (len <= 0.0) return null
        val lat = (from.latitude + to.latitude) / 2 + (dx / len) * offsetM / M_PER_DEG
        val lon = (from.longitude + to.longitude) / 2 + (-dy / len) * offsetM / (M_PER_DEG * cosLat)
        if (!g.pack.inGraph(lat, lon)) return null
        val weighting = g.weighting(builder.hasTrailer)
        val filter = EdgeFilter { e ->
            val cls = e.get(rc)
            if (cls != RoadClass.MOTORWAY && cls != RoadClass.TRUNK && cls != RoadClass.PRIMARY) return@EdgeFilter false
            val fwd = weighting.calcEdgeWeight(e, false).isFinite()
            val bwd = weighting.calcEdgeWeight(e, true).isFinite()
            when {
                fwd && bwd -> true
                !fwd && !bwd -> false
                else -> {
                    val pts = e.fetchWayGeometry(FetchMode.ALL)
                    if (pts.size() < 2) return@EdgeFilter false
                    var ex = (pts.getLon(pts.size() - 1) - pts.getLon(0)) * cosLat
                    var ey = pts.getLat(pts.size() - 1) - pts.getLat(0)
                    if (!fwd) { ex = -ex; ey = -ey }
                    ex * dx + ey * dy > 0   // within 90° of the direction of travel
                }
            }
        }
        val snapped = g.hopper.locationIndex.findClosest(lat, lon, filter)
        if (!snapped.isValid || snapped.queryDistance > VIA_MAX_SNAP_FACTOR * Math.abs(offsetM)) return null
        return LatLng(snapped.snappedPoint.lat, snapped.snappedPoint.lon)
    }

    private fun fmt(p: LatLng) = "%.4f,%.4f".format(java.util.Locale.ROOT, p.latitude, p.longitude)

    companion object {
        const val MAX_ALTERNATIVES = 2
        /** An alternative may take at most this factor of the best route's time. */
        const val MAX_TIME_FACTOR = 1.3
        /** Routes sharing more of their length than this are too similar. */
        const val MAX_SHARE = 0.7
        const val PENALTY_FACTOR = 1.2
        /** Longer routes get one penalty round only. */
        const val PENALTY2_MAX_M = 300_000.0
        /** Search time limit; a running query still finishes. */
        const val BUDGET_MS = 30_000L
        /** Legs shorter than this get no via point alternatives (the penalty finds the local ones). */
        const val VIA_MIN_M = 100_000.0
        /** The via point lies this fraction of the leg's length beside its middle (tried in this order). */
        val VIA_OFFSETS = doubleArrayOf(0.12, 0.06)
        /** The major road must be within this fraction of the offset of the point. */
        const val VIA_MAX_SNAP_FACTOR = 0.5
        /** Driving more than this twice (to the via point and back) disqualifies the route. */
        const val VIA_MAX_SPUR_M = 300.0
        private const val M_PER_DEG = 111_320.0

        fun share(a: Option, b: Option) = RouteOverlap.share(a.segments, b.segments)

        /** Fastest first; within the time limit and different enough from [best] and from each other. */
        fun select(best: Option, candidates: List<Option>): List<Option> {
            val out = ArrayList<Option>()
            for (c in candidates.sortedBy { it.route.time }) {
                if (out.size >= MAX_ALTERNATIVES) break
                if (c.route.time > best.route.time * MAX_TIME_FACTOR) continue
                if ((listOf(best) + out).any { maxOf(share(c, it), share(it, c)) > MAX_SHARE }) continue
                out.add(c)
            }
            return out
        }

        /** Two threads: the penalty rounds and the other sources; the cross-border search has its own pool. */
        private val executor: ExecutorService by lazy {
            val n = AtomicInteger()
            Executors.newFixedThreadPool(2) { r -> Thread(r, "AltRoute-${n.incrementAndGet()}").apply { isDaemon = true } }
        }
    }
}
