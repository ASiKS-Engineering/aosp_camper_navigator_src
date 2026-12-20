package com.example.campernavigator.country

import com.example.campernavigator.service.GraphHopperRoutingService
import com.graphhopper.GraphHopper
import com.graphhopper.routing.lm.LMApproximator
import com.graphhopper.routing.util.EdgeFilter
import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.PMap
import org.maplibre.android.geometry.LatLng
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap

/** A loaded country pack: its graph and the queries the router needs on it. */
class CountryGraph(val pack: CountryPack, val hopper: GraphHopper) {
    val code: String get() = pack.code
    val service = GraphHopperRoutingService(hopper)

    /** Graph node for a point, -1 if the point is outside the pack's graph area or far from any road. */
    fun node(lat: Double, lon: Double): Int {
        // The polygon first: a snap far outside the graph searches the location index for seconds.
        if (!pack.inGraph(lat, lon)) return -1
        val snap = hopper.locationIndex.findClosest(lat, lon, EdgeFilter.ALL_EDGES)
        return if (snap.isValid && snap.queryDistance < MAX_SNAP_M) snap.closestNode else -1
    }

    fun weighting(hasTrailer: Boolean): Weighting {
        val profile = GraphHopperRoutingService.profileName(hopper, hasTrailer)
        return hopper.createWeighting(hopper.getProfile(profile), PMap())
    }

    /** Landmark lower bound of the weight from node [from] to node [to]; MAX_VALUE if unknown or unreachable. */
    fun lowerBound(from: Int, to: Int, weighting: Weighting, hasTrailer: Boolean): Double {
        if (from < 0 || to < 0) return Double.MAX_VALUE
        if (from == to) return 0.0
        val lms = hopper.landmarks[GraphHopperRoutingService.profileName(hopper, hasTrailer)] ?: return 0.0
        return try {
            val a = LMApproximator.forLandmarks(hopper.baseGraph, weighting, lms, minOf(ACTIVE_LANDMARKS, lms.landmarkCount))
            a.setTo(to)
            val v = a.approximate(from)
            if (v.isFinite()) LB_SLACK * v else Double.MAX_VALUE
        } catch (e: Exception) {
            0.0
        }
    }

    /** Weight, time and distance of the best route, without geometry; null if there is none. */
    fun leg(from: LatLng, to: LatLng, hasTrailer: Boolean): LegCost? {
        val resp = hopper.route(GraphHopperRoutingService.newRequest(hopper, listOf(from, to), hasTrailer, full = false))
        if (resp.hasErrors()) return null
        val p = resp.best
        return LegCost(p.routeWeight, p.time, p.distance)
    }

    companion object {
        const val MAX_SNAP_M = 500.0
        const val ACTIVE_LANDMARKS = 8
        /** Rounding of the stored landmark weights. */
        const val LB_SLACK = 0.99
    }
}

data class LegCost(val weight: Double, val timeMs: Long, val distanceM: Double) {
    operator fun plus(o: LegCost) = LegCost(weight + o.weight, timeMs + o.timeMs, distanceM + o.distanceM)
}

/** A shared major crossing of two installed countries: the same OSM node in both graphs. */
class Gate(val id: Int, val lat: Double, val lon: Double, val a: String, val b: String, val roadClass: String) {
    val point = LatLng(lat, lon)
    /** Node id per country graph. */
    val node = HashMap<String, Int>()
    /** Index into the country's transit matrix; missing if the crossing is not major there. */
    val transit = HashMap<String, Int>()
    fun touches(c: String) = a == c || b == c
    fun other(c: String) = if (a == c) b else a
    override fun toString() = "$a/$b %.4f,%.4f $roadClass".format(java.util.Locale.ROOT, lat, lon)
}

/** One part of a stitched route: routed in [country]'s graph from [from] to [to]. */
data class PlanLeg(val country: String, val from: LatLng, val to: LatLng, val gateFrom: Gate? = null, val gateTo: Gate? = null)

/** Result of the search: the legs and their exact cost with the current vehicle model. */
data class Plan(val legs: List<PlanLeg>, val cost: LegCost) {
    val gates: List<Gate> get() = legs.mapNotNull { it.gateTo }
    val description: String get() = if (legs.size == 1) "einzeln ${legs[0].country}" else gates.joinToString(" → ")
}

/**
 * Overlay of all installed countries: gates (shared major crossings) and, per country, the transit matrix between them.
 */
class BorderOverlay(packs: List<CountryPack>) {
    val gates: List<Gate>
    /** Gates touching a country. */
    private val byCountry: Map<String, List<Gate>>
    private val borders: Map<String, BorderData>

    init {
        val installed = packs.associateBy { it.code }
        borders = packs.mapNotNull { p -> p.borders?.let { p.code to it } }.toMap()
        // key: node coordinate and country pair (a node at a tripoint borders two countries)
        val byKey = LinkedHashMap<Triple<Long, String, String>, Gate>()
        for ((x, bx) in borders) {
            for (c in bx.clusters) {
                val xt = c.transit ?: continue
                val y = c.neighbour
                if (y !in installed) continue
                val by = borders[y] ?: continue
                val key = Triple(BorderData.key(c.nodeLat, c.nodeLon), minOf(x, y), maxOf(x, y))
                val existing = byKey[key]
                if (existing != null) {
                    existing.node[x] = c.node
                    existing.transit[x] = xt
                    continue
                }
                // The same node in the neighbour's pack: its crossing list has it with the neighbour's node id.
                val cy = by.crossingAt(c.nodeLat, c.nodeLon, x) ?: continue
                val gate = Gate(byKey.size, c.nodeLat, c.nodeLon, x, y, c.roadClass)
                gate.node[x] = c.node
                gate.transit[x] = xt
                gate.node[y] = cy.node
                by.clusters.getOrNull(cy.cluster)?.takeIf { it.id == cy.cluster }?.transit?.let { gate.transit[y] = it }
                byKey[key] = gate
            }
        }
        gates = byKey.values.toList()
        byCountry = gates.flatMap { g -> listOf(g.a to g, g.b to g) }.groupBy({ it.first }, { it.second })
    }

    fun gatesOf(country: String): List<Gate> = byCountry[country].orEmpty()

    /** Transit weight through [country] from gate [u] to gate [v] (base model, a lower bound); NaN if unknown. */
    fun transit(country: String, u: Gate, v: Gate): Double {
        val m = borders[country]?.transitWeight ?: return Double.NaN
        val i = u.transit[country] ?: return Double.NaN
        val j = v.transit[country] ?: return Double.NaN
        return m.getOrNull(i)?.getOrNull(j) ?: Double.NaN
    }

    /** A way from a start gate to an end gate: the gates and the countries crossed in between. */
    class Chain(val gates: List<Gate>, val countries: List<String>, val weight: Double)

    /**
     * Cheapest gate chains from [start] (a gate of [home]) to gates of [target], through countries other than [home]
     * and [target]. Key: end gate id.
     */
    fun chainsFrom(start: Gate, home: String, target: String): Map<Int, Chain> {
        data class State(val gate: Gate, val country: String)
        data class Entry(val state: State, val dist: Double)
        val first = start.other(home)
        val result = HashMap<Int, Chain>()
        if (first == target) {
            if (home != target) result[start.id] = Chain(listOf(start), emptyList(), 0.0)
            return result
        }
        val dist = HashMap<State, Double>()
        val prev = HashMap<State, State>()
        val queue = PriorityQueue<Entry>(compareBy { it.dist })
        val s0 = State(start, first)
        dist[s0] = 0.0
        queue.add(Entry(s0, 0.0))
        while (queue.isNotEmpty()) {
            val (state, d) = queue.poll()!!
            if (d > (dist[state] ?: Double.MAX_VALUE)) continue
            val c = state.country
            for (v in gatesOf(c)) {
                if (v === state.gate) continue
                val w = transit(c, state.gate, v)
                if (w.isNaN()) continue
                val next = v.other(c)
                val nd = d + w
                if (next == target) {
                    if (nd < (result[v.id]?.weight ?: Double.MAX_VALUE)) {
                        val gs = mutableListOf(v)
                        val cs = mutableListOf(c)
                        var s: State? = state
                        while (s != null) {
                            gs.add(0, s.gate)
                            prev[s]?.let { cs.add(0, it.country) }
                            s = prev[s]
                        }
                        result[v.id] = Chain(gs, cs, nd)
                    }
                    continue
                }
                if (next == home) continue
                val ns = State(v, next)
                if (nd < (dist[ns] ?: Double.MAX_VALUE)) {
                    dist[ns] = nd
                    prev[ns] = state
                    queue.add(Entry(ns, nd))
                }
            }
        }
        return result
    }
}

/**
 * Routes between two points across the installed country graphs (each graph = country + buffer).
 *
 * 1. Every graph that contains both points routes alone.
 * 2. Otherwise (and for long routes within one country, which may be shorter through a neighbour): branch and bound
 *    over the gates. Candidates (start gate, gate chain, end gate) are sorted by a lower bound (landmarks for the first
 *    and last leg, transit matrices in between) and evaluated exactly until no candidate can beat the best route.
 *
 * Each better plan is reported through [onPlan], so the caller can show a route early and swap it later.
 */
class CrossBorderRouter(
    private val graphs: Map<String, CountryGraph>,
    private val overlay: BorderOverlay,
    private val log: (String) -> Unit = {},
) {
    class OutsideException(message: String) : Exception(message)

    /** Country whose area contains the point (falls back to a graph whose buffer contains it). */
    fun homeOf(p: LatLng): CountryGraph? =
        graphs.values.firstOrNull { it.pack.inCore(p.latitude, p.longitude) }
            ?: graphs.values.firstOrNull { it.pack.inGraph(p.latitude, p.longitude) }

    fun solve(
        a: LatLng,
        b: LatLng,
        hasTrailer: Boolean,
        seed: List<Gate>? = null,
        isActive: () -> Boolean = { true },
        onPlan: (Plan) -> Unit = {},
    ): Plan? {
        var best: Plan? = null
        var queries = 0
        fun offer(p: Plan) {
            if (best == null || p.cost.weight < best!!.cost.weight) {
                best = p
                onPlan(p)
            }
        }

        val nodeA = HashMap<String, Int>()
        val nodeB = HashMap<String, Int>()
        for ((c, g) in graphs) {
            g.node(a.latitude, a.longitude).takeIf { it >= 0 }?.let { nodeA[c] = it }
            g.node(b.latitude, b.longitude).takeIf { it >= 0 }?.let { nodeB[c] = it }
        }
        if (nodeA.isEmpty()) throw OutsideException("Der Startpunkt liegt außerhalb der installierten Länder.")
        if (nodeB.isEmpty()) throw OutsideException("Das Ziel liegt außerhalb der installierten Länder.")

        // 1. single graphs (home country first: its result is the first one shown)
        val homeA = homeOf(a)?.code?.takeIf { it in nodeA } ?: nodeA.keys.first()
        val homeB = homeOf(b)?.code?.takeIf { it in nodeB } ?: nodeB.keys.first()
        val singles = nodeA.keys.filter { it in nodeB }.sortedBy { if (it == homeA) 0 else if (it == homeB) 1 else 2 }
        for (c in singles) {
            if (!isActive()) return best
            val cost = graphs.getValue(c).leg(a, b, hasTrailer); queries++
            if (cost != null) offer(Plan(listOf(PlanLeg(c, a, b)), cost))
        }

        val sameCountry = homeA == homeB
        if (sameCountry && distanceM(a, b) < MIN_DETOUR_CHECK_M) return best

        // 2. gates
        val ga = graphs.getValue(homeA)
        val gb = graphs.getValue(homeB)
        val wa = ga.weighting(hasTrailer)
        val wb = if (gb === ga) wa else gb.weighting(hasTrailer)
        val startGates = overlay.gatesOf(homeA).filter { it.node.containsKey(homeA) }
        val endGates = overlay.gatesOf(homeB).filter { it.node.containsKey(homeB) }.associateBy { it.id }
        if (startGates.isEmpty() || endGates.isEmpty()) {
            if (best == null) log("CrossBorderRouter: no gates between $homeA and $homeB")
            return best
        }
        val lbStart = startGates.associate { it.id to ga.lowerBound(nodeA.getValue(homeA), it.node.getValue(homeA), wa, hasTrailer) }
        val lbEnd = endGates.values.associate { it.id to gb.lowerBound(it.node.getValue(homeB), nodeB.getValue(homeB), wb, hasTrailer) }

        data class Candidate(val start: Gate, val chain: BorderOverlay.Chain, val end: Gate, val lb: Double)
        val candidates = ArrayList<Candidate>()
        for (s in startGates) {
            val ls = lbStart.getValue(s.id)
            if (ls == Double.MAX_VALUE) continue
            for ((endId, chain) in overlay.chainsFrom(s, homeA, homeB)) {
                val e = endGates[endId] ?: continue
                if (sameCountry && e === s) continue
                val le = lbEnd.getValue(e.id)
                if (le == Double.MAX_VALUE) continue
                candidates.add(Candidate(s, chain, e, ls + chain.weight + le))
            }
        }
        candidates.sortBy { it.lb }
        // The crossing of the previous route (reroute) first: a good bound right away, and the route keeps its crossing.
        if (seed != null && seed.isNotEmpty()) {
            val i = candidates.indexOfFirst { it.chain.gates.map(Gate::id) == seed.map(Gate::id) }
            if (i > 0) candidates.add(0, candidates.removeAt(i))
        }

        val startCost = HashMap<Int, LegCost?>()
        val endCost = HashMap<Int, LegCost?>()
        val transitCost = HashMap<Triple<String, Int, Int>, LegCost?>()
        for ((index, cand) in candidates.withIndex()) {
            if (!isActive()) break
            val bestW = best?.cost?.weight ?: Double.MAX_VALUE
            if (cand.lb >= bestW) {
                if (index == 0) continue   // the seed may be out of order
                break
            }
            val sc = startCost.cached(cand.start.id) { queries++; ga.leg(a, cand.start.point, hasTrailer) } ?: continue
            if (sc.weight + cand.chain.weight + lbEnd.getValue(cand.end.id) >= bestW) continue
            val ec = endCost.cached(cand.end.id) { queries++; gb.leg(cand.end.point, b, hasTrailer) } ?: continue
            if (sc.weight + cand.chain.weight + ec.weight >= bestW) continue
            // exact transit legs (vehicle model may block or slow what the matrix assumed)
            var total = sc + ec
            val legs = ArrayList<PlanLeg>()
            legs.add(PlanLeg(homeA, a, cand.start.point, null, cand.start))
            var ok = true
            for (k in cand.chain.countries.indices) {
                val c = cand.chain.countries[k]
                val u = cand.chain.gates[k]
                val v = cand.chain.gates[k + 1]
                val tc = transitCost.cached(Triple(c, u.id, v.id)) {
                    queries++
                    graphs[c]?.leg(u.point, v.point, hasTrailer)
                }
                if (tc == null) { ok = false; break }
                total += tc
                legs.add(PlanLeg(c, u.point, v.point, u, v))
                if (total.weight >= bestW) { ok = false; break }
            }
            if (!ok) continue
            legs.add(PlanLeg(homeB, cand.end.point, b, cand.end, null))
            offer(Plan(legs, total))
        }
        log("CrossBorderRouter: $homeA→$homeB ${candidates.size} candidates, $queries queries, best ${best?.description}")
        return best
    }

    /** Like getOrPut, but also remembers "no route" (null). */
    private inline fun <K> HashMap<K, LegCost?>.cached(key: K, compute: () -> LegCost?): LegCost? =
        if (containsKey(key)) get(key) else compute().also { put(key, it) }

    companion object {
        /** Within one country, routes shorter than this are not checked for a way through a neighbour. */
        const val MIN_DETOUR_CHECK_M = 30_000.0

        fun distanceM(a: LatLng, b: LatLng): Double {
            val r = 6371e3
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val h = Math.sin(dLat / 2).let { it * it } +
                Math.cos(Math.toRadians(a.latitude)) * Math.cos(Math.toRadians(b.latitude)) * Math.sin(dLon / 2).let { it * it }
            return r * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h))
        }
    }
}
