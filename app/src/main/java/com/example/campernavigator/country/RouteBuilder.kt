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
     * parts at a waypoint.
     */
    fun build(parts: List<List<PlanLeg>>, penalty: Penalty? = null): Built {
        val routes = ArrayList<Route>()
        val joins = ArrayList<RouteStitcher.Join>()
        val edges = HashMap<String, BitSet>()
        for (legs in parts) {
            legs.forEachIndexed { l, leg ->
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
                if (routes.isNotEmpty()) joins.add(if (l == 0) RouteStitcher.Join.VIA else RouteStitcher.Join.BORDER)
                val path = resp.best
                val set = edges.getOrPut(leg.country) { BitSet() }
                path.pathDetails["edge_id"]?.forEach { d -> (d.value as? Number)?.let { set.set(it.toInt()) } }
                val r = GraphHopperRoutingService.toRoute(g.hopper, path)
                routes.add(r.copy(attributes = r.attributes.withCountry(leg.country)))
            }
        }
        val route = RouteStitcher.concat(routes, joins)
        return Built(route.copy(borderCrossings = borderCrossings(route.points)), parts, edges, hasTrailer)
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
