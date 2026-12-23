package com.example.campernavigator.country

import com.example.campernavigator.service.AltPenalties
import com.example.campernavigator.service.BorderCrossing
import com.example.campernavigator.service.GraphHopperRoutingService
import com.example.campernavigator.service.Route
import org.maplibre.android.geometry.LatLng
import java.util.BitSet

/** Full routes (geometry, instructions, details) for planned legs, joined across countries and waypoints. */
class RouteBuilder(private val snap: CountrySnapshot, val hasTrailer: Boolean) {

    /** A built route, its legs per part (waypoints split parts) and the graph edges it uses per country. */
    class Built(val route: Route, val parts: List<List<PlanLeg>>, val edges: Map<String, BitSet>, val hasTrailer: Boolean)

    /** Extra cost: each of a country's layers that contains an edge multiplies the edge's weight by [factor]. */
    class Penalty(val layers: Map<String, List<BitSet>>, val factor: Double)

    /**
     * Routes every leg in its country's graph and joins them: legs of one part at a border (or a split point),
     * parts at a waypoint. Where a leg starts by driving back along the previous one (its best way from the gate
     * runs through the buffer of its graph, back into the country it came from), the border between the two legs
     * moves to where they part and both are routed again: no stretch to the gate and back.
     */
    fun build(parts: List<List<PlanLeg>>, penalty: Penalty? = null): Built {
        val routes = ArrayList<Route>()
        val joins = ArrayList<RouteStitcher.Join>()
        val edges = HashMap<String, BitSet>()
        val builtParts = ArrayList<List<PlanLeg>>()
        for (part in parts) {
            val legs = part.toMutableList()
            val legRoutes = legs.map { route(it, penalty) }.toMutableList()
            for (l in 1 until legs.size) {
                val (prevRoute, _) = legRoutes[l - 1]
                val (nextRoute, _) = legRoutes[l]
                val spur = RouteOverlap.spur(prevRoute.points, nextRoute.points) ?: continue
                val at = spur.first
                val prev = legs[l - 1].copy(to = at)
                val next = legs[l].copy(from = at)
                val reroutedPrev = runCatching { route(prev, penalty) }.getOrNull() ?: continue
                val reroutedNext = runCatching { route(next, penalty) }.getOrNull() ?: continue
                legs[l - 1] = prev; legs[l] = next
                legRoutes[l - 1] = reroutedPrev; legRoutes[l] = reroutedNext
            }
            legRoutes.forEachIndexed { l, (r, ids) ->
                if (routes.isNotEmpty()) joins.add(if (l == 0) RouteStitcher.Join.VIA else RouteStitcher.Join.BORDER)
                val set = edges.getOrPut(legs[l].country) { BitSet() }
                ids.forEach { set.set(it) }
                routes.add(r)
            }
            builtParts.add(legs)
        }
        val route = RouteStitcher.concat(routes, joins)
        return Built(route.copy(borderCrossings = borderCrossings(route.points)), builtParts, edges, hasTrailer)
    }

    /** One leg in its country's graph: the route (attributes keyed by the country) and the edge ids it uses. */
    private fun route(leg: PlanLeg, penalty: Penalty?): Pair<Route, List<Int>> {
        val g = snap.graphs[leg.country] ?: throw Exception("Land ${leg.country} nicht geladen.")
        val layers = penalty?.layers?.get(leg.country)
        val id = if (layers.isNullOrEmpty()) -1 else AltPenalties.register(layers)
        val resp = try {
            g.hopper.route(GraphHopperRoutingService.newRequest(g.hopper, listOf(leg.from, leg.to), hasTrailer,
                full = true, edgeIds = true, penaltyId = id, penaltyFactor = penalty?.factor ?: 1.0))
        } finally {
            if (id >= 0) AltPenalties.release(id)
        }
        if (resp.hasErrors()) throw Exception(resp.errors.joinToString(", ") { it.message ?: "Routing-Fehler" })
        val path = resp.best
        val ids = path.pathDetails["edge_id"].orEmpty().mapNotNull { (it.value as? Number)?.toInt() }
        val r = GraphHopperRoutingService.toRoute(g.hopper, path)
        return r.copy(attributes = r.attributes.withCountry(leg.country)) to ids
    }

    /** Country changes along the route (country areas, checked about every [CROSSING_STEP_M]). */
    private fun borderCrossings(points: List<LatLng>): List<BorderCrossing> {
        val packs = snap.graphs.values.map { it.pack }
        fun countryOf(p: LatLng): String? = packs.firstOrNull { it.inCore(p.latitude, p.longitude) }?.code
        val out = ArrayList<BorderCrossing>()
        var current: String? = points.firstOrNull()?.let { countryOf(it) }
        var lastChecked = 0
        var sinceCheck = 0.0
        for (i in 1 until points.size) {
            sinceCheck += CrossBorderRouter.distanceM(points[i - 1], points[i])
            if (sinceCheck < CROSSING_STEP_M && i != points.size - 1) continue
            sinceCheck = 0.0
            val c = countryOf(points[i])
            if (c != null && c != current) {
                // the exact point: first point after the last check that lies in the new country
                val at = (lastChecked + 1..i).firstOrNull { countryOf(points[it]) == c } ?: i
                out.add(BorderCrossing(at, current, c))
                current = c
            }
            lastChecked = i
        }
        return out
    }

    companion object {
        private const val CROSSING_STEP_M = 150.0
    }
}
