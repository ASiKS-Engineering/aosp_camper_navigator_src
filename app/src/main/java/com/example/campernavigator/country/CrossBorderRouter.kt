package com.example.campernavigator.country

import com.example.campernavigator.service.GraphHopperRoutingService
import com.graphhopper.GraphHopper
import com.graphhopper.routing.lm.LMApproximator
import com.graphhopper.routing.util.EdgeFilter
import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.PMap
import org.maplibre.android.geometry.LatLng
import java.util.PriorityQueue
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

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

    /** Weight, time and distance of the best route, without geometry; null if there is none ([onError] gets the reason). */
    fun leg(from: LatLng, to: LatLng, hasTrailer: Boolean, onError: (String) -> Unit = {}): LegCost? {
        val resp = hopper.route(GraphHopperRoutingService.newRequest(hopper, listOf(from, to), hasTrailer, full = false))
        if (resp.hasErrors()) {
            onError(resp.errors.joinToString("; ") { it.message ?: it.javaClass.simpleName })
            return null
        }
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
    /** Without any route after this long the search gives up (e.g. destination unreachable with the vehicle). */
    private val noRouteTimeoutMs: Long = NO_ROUTE_TIMEOUT_MS,
    /** Upper limit for proving the best route once one is known. */
    private val maxSearchMs: Long = MAX_SEARCH_MS,
    private val log: (String) -> Unit = {},
) {
    class OutsideException(message: String) : Exception(message)
    class NoRouteException(message: String) : Exception(message)

    /** Country whose area contains the point (falls back to a graph whose buffer contains it). */
    fun homeOf(p: LatLng): CountryGraph? =
        graphs.values.firstOrNull { it.pack.inCore(p.latitude, p.longitude) }
            ?: graphs.values.firstOrNull { it.pack.inGraph(p.latitude, p.longitude) }

    fun solve(
        a: LatLng,
        b: LatLng,
        hasTrailer: Boolean,
        seed: List<Gate>? = null,
        /** Gate ids the route must not use (alternatives over other crossings); also skips the single-graph routes. */
        excludeGates: Set<Int> = emptySet(),
        isActive: () -> Boolean = { true },
        onPlan: (Plan) -> Unit = {},
    ): Plan? {
        val solveStart = System.currentTimeMillis()
        var best: Plan? = null
        val stats = QueryStats()
        /** One exact leg query, timed; failures are logged (the first few) and counted per kind. Thread-safe. */
        fun query(kind: String, g: CountryGraph, from: LatLng, to: LatLng): LegCost? {
            val t = System.nanoTime()
            var error: String? = null
            val cost = g.leg(from, to, hasTrailer) { error = it }
            val logIt = stats.add(kind, (System.nanoTime() - t) / 1_000_000, cost != null)
            if (logIt) log("CrossBorderRouter: $kind leg in ${g.code} failed (${fmt(from)} → ${fmt(to)}): $error")
            return cost
        }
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
        log("CrossBorderRouter: solve ${fmt(a)} → ${fmt(b)} ($homeA→$homeB, trailer=$hasTrailer)")
        val singles = nodeA.keys.filter { it in nodeB }.sortedBy { if (it == homeA) 0 else if (it == homeB) 1 else 2 }
        for (c in if (excludeGates.isEmpty()) singles else emptyList()) {
            if (!isActive()) return best
            val cost = query("single", graphs.getValue(c), a, b)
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
                if (excludeGates.isNotEmpty() && chain.gates.any { it.id in excludeGates }) continue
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

        // Exact leg costs; a Leg holds null for "no route". Filled in parallel, read by the (sequential) bound check.
        val startCost = ConcurrentHashMap<Int, Leg>()
        val endCost = ConcurrentHashMap<Int, Leg>()
        val transitCost = ConcurrentHashMap<Triple<String, Int, Int>, Leg>()
        fun transitKeys(cand: Candidate) = cand.chain.countries.indices.map { k ->
            Triple(cand.chain.countries[k], cand.chain.gates[k].id, cand.chain.gates[k + 1].id)
        }
        val gateById = overlay.gates.associateBy { it.id }

        /** Runs [tasks] on up to [PARALLELISM] threads and waits for all of them. */
        fun runAll(tasks: List<Callable<Unit>>) {
            if (tasks.size == 1) tasks[0].call()
            else if (tasks.isNotEmpty()) executor.invokeAll(tasks).forEach { it.get() }
        }

        /** Start and end legs of [batch] that are not known yet. */
        fun prefetchEnds(batch: List<Candidate>) {
            val tasks = ArrayList<Callable<Unit>>()
            val starts = HashSet<Int>()
            val ends = HashSet<Int>()
            for (cand in batch) {
                if (!startCost.containsKey(cand.start.id) && starts.add(cand.start.id)) tasks.add(Callable {
                    startCost[cand.start.id] = Leg(query("start", ga, a, cand.start.point))
                })
                if (!endCost.containsKey(cand.end.id) && ends.add(cand.end.id)) tasks.add(Callable {
                    endCost[cand.end.id] = Leg(query("end", gb, cand.end.point, b))
                })
            }
            runAll(tasks)
        }

        /** Transit legs of [cands] that are not known yet. */
        fun prefetchTransits(cands: List<Candidate>) {
            val tasks = ArrayList<Callable<Unit>>()
            val seen = HashSet<Triple<String, Int, Int>>()
            for (cand in cands) for (key in transitKeys(cand)) {
                if (transitCost.containsKey(key) || !seen.add(key)) continue
                tasks.add(Callable {
                    val g = graphs[key.first]
                    transitCost[key] = Leg(g?.let { query("transit", it, gateById.getValue(key.second).point, gateById.getValue(key.third).point) })
                })
            }
            runAll(tasks)
        }

        /** Exact start + end cost plus the transit lower bound; MAX_VALUE if a leg has no route. */
        fun boundWithEnds(cand: Candidate): Double {
            val sc = startCost[cand.start.id]?.cost ?: return Double.MAX_VALUE
            val ec = endCost[cand.end.id]?.cost ?: return Double.MAX_VALUE
            return sc.weight + cand.chain.weight + ec.weight
        }

        /** Exact evaluation of one candidate from the computed legs; offers the plan if it beats the best. */
        fun evaluate(cand: Candidate) {
            val bestW = best?.cost?.weight ?: Double.MAX_VALUE
            val sc = startCost[cand.start.id]?.cost ?: return
            val ec = endCost[cand.end.id]?.cost ?: return
            var total = sc + ec
            if (total.weight + cand.chain.weight >= bestW) return
            val legs = ArrayList<PlanLeg>()
            legs.add(PlanLeg(homeA, a, cand.start.point, null, cand.start))
            // exact transit legs (vehicle model may block or slow what the matrix assumed)
            for ((k, key) in transitKeys(cand).withIndex()) {
                val tc = transitCost[key]?.cost ?: return
                total += tc
                if (total.weight >= bestW) return
                legs.add(PlanLeg(key.first, cand.chain.gates[k].point, cand.chain.gates[k + 1].point, cand.chain.gates[k], cand.chain.gates[k + 1]))
            }
            legs.add(PlanLeg(homeB, cand.end.point, b, cand.end, null))
            offer(Plan(legs, total))
        }

        // Branch and bound in lower-bound order, in batches: the batch's missing legs are computed in parallel (ends
        // first, then the transit legs of the candidates still in the race), then its candidates are evaluated in
        // order. A candidate whose bound cannot beat the best route ends the search.
        var index = 0
        var stopReason: String? = null
        search@ while (index < candidates.size) {
            if (!isActive()) { stopReason = "cancelled"; break }
            val elapsed = System.currentTimeMillis() - solveStart
            if (best == null && elapsed > noRouteTimeoutMs) { stopReason = "no route after $elapsed ms"; break }
            if (elapsed > maxSearchMs) { stopReason = "time limit after $elapsed ms"; break }
            val bestW = best?.cost?.weight ?: Double.MAX_VALUE
            val batch = ArrayList<Candidate>()
            var end = index
            // the first batch is the most promising candidate alone: the first route comes as fast as possible
            val batchSize = if (best == null && index == 0) 1 else BATCH_SIZE
            while (end < candidates.size && batch.size < batchSize) {
                val cand = candidates[end]
                if (cand.lb >= bestW && end != 0) break   // the seed (index 0) may be out of order
                // known legs that already rule the candidate out need no new queries
                val sc = startCost[cand.start.id]
                val ec = endCost[cand.end.id]
                val hopeless = (sc != null && (sc.cost == null || sc.cost.weight + cand.chain.weight + lbEnd.getValue(cand.end.id) >= bestW)) ||
                    (ec != null && ec.cost == null)
                if (!hopeless) batch.add(cand)
                end++
            }
            if (end == index) break   // next candidate's bound is no better than the best route
            // 1. start/end legs in parallel; 2. transit legs only where the exact ends still leave a chance
            prefetchEnds(batch)
            val bestNow = best?.cost?.weight ?: Double.MAX_VALUE
            val promising = batch.filter { boundWithEnds(it) < bestNow }
            prefetchTransits(promising)
            for (cand in promising) evaluate(cand)
            index = end
        }
        if (stopReason != null) log("CrossBorderRouter: search stopped ($stopReason)")
        if (best == null && stopReason?.startsWith("no route") == true) {
            throw NoRouteException("Keine Route gefunden: Die Suche wurde nach ${noRouteTimeoutMs / 1000} s ohne Ergebnis " +
                "abgebrochen. Möglicherweise ist das Ziel mit den Fahrzeugmaßen nicht erreichbar.")
        }
        log("CrossBorderRouter: $homeA→$homeB ${candidates.size} candidates, ${stats.total} queries ($stats) in " +
            "${System.currentTimeMillis() - solveStart} ms, best ${best?.description}")
        return best
    }

    /** An exact leg cost; [cost] null means there is no route for the leg. */
    private class Leg(val cost: LegCost?)

    /** Query count, failures and time per kind (single/start/transit/end), for the log. Thread-safe. */
    private class QueryStats {
        private val count = LinkedHashMap<String, IntArray>()   // kind -> [queries, failed, ms]
        private var failures = 0
        var total = 0
            private set
        /** Records a query; true if it failed and is among the first [MAX_LOGGED_FAILURES] failures (to be logged). */
        @Synchronized fun add(kind: String, ms: Long, ok: Boolean): Boolean {
            val c = count.getOrPut(kind) { IntArray(3) }
            c[0]++; c[2] += ms.toInt(); total++
            if (ok) return false
            c[1]++; failures++
            return failures <= MAX_LOGGED_FAILURES
        }
        @Synchronized override fun toString() =
            count.entries.joinToString(", ") { (k, c) -> "$k ${c[0]}/${c[1]} failed/${c[2]} ms" }
    }

    private fun fmt(p: LatLng) = "%.5f,%.5f".format(java.util.Locale.ROOT, p.latitude, p.longitude)


    companion object {
        /** Within one country, routes shorter than this are not checked for a way through a neighbour. */
        const val MIN_DETOUR_CHECK_M = 30_000.0
        private const val MAX_LOGGED_FAILURES = 12
        /** Leg queries run in parallel on this many threads (the Pi 5 has 4 cores). */
        val PARALLELISM = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        /** Candidates per batch: enough legs to keep all threads busy, few enough to waste little on pruned ones. */
        val BATCH_SIZE = 2 * PARALLELISM
        /** Without any route after this long the search gives up (e.g. destination unreachable with the vehicle). */
        const val NO_ROUTE_TIMEOUT_MS = 60_000L
        /** Upper limit for proving the best route once one is known. */
        const val MAX_SEARCH_MS = 120_000L

        private val executor: ExecutorService by lazy {
            val n = AtomicInteger()
            Executors.newFixedThreadPool(PARALLELISM) { r ->
                Thread(r, "CrossBorderLeg-${n.incrementAndGet()}").apply { isDaemon = true }
            }
        }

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
