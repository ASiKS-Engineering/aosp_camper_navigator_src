package com.example.campernavigator.country

import com.example.campernavigator.model.VehicleProfile
import com.example.campernavigator.service.BorderCrossing
import com.example.campernavigator.service.GraphHopperRoutingService
import com.example.campernavigator.service.RoadContext
import com.example.campernavigator.service.RoadSpeedLimit
import com.example.campernavigator.service.Route
import com.example.campernavigator.service.RouteUpdate
import com.example.campernavigator.service.RoutingService
import com.example.campernavigator.util.FileLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.geometry.LatLng
import java.util.concurrent.atomic.AtomicReferenceArray

/** The loaded country graphs and their border overlay; replaced as a whole when packs are added or removed. */
class CountrySnapshot(val graphs: Map<String, CountryGraph>, val overlay: BorderOverlay) {
    /** Graph of the country the point lies in, else one whose buffer contains it. */
    fun graphAt(lat: Double, lon: Double): CountryGraph? =
        graphs.values.firstOrNull { it.pack.inCore(lat, lon) } ?: graphs.values.firstOrNull { it.pack.inGraph(lat, lon) }
}

/**
 * Routing over all installed country packs.
 *
 * A route is shown once every part has a result and either the search is complete or [SHOW_AFTER_MS] have passed
 * (on the Pi the first route comes within ~2 s, proving the best one can take up to ~16 s). The search goes on in the
 * background; a clearly better route is published through [routeUpdates].
 */
class CountryRoutingService(private val snapshot: () -> CountrySnapshot?) : RoutingService {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var searchJob: Job? = null
    private val updates = MutableSharedFlow<RouteUpdate>(extraBufferCapacity = 1)
    override val routeUpdates: Flow<RouteUpdate> get() = updates.asSharedFlow()

    /** Gates of the last plan per destination of a part, so a reroute towards it keeps its crossing. */
    @Volatile private var lastGates: List<Pair<LatLng, List<Gate>>> = emptyList()

    private fun requireSnapshot(): CountrySnapshot =
        snapshot()?.takeIf { it.graphs.isNotEmpty() } ?: throw Exception("Keine Länderkarten geladen.")

    override suspend fun calculateRoute(
        start: LatLng,
        end: LatLng,
        profile: VehicleProfile,
        hasTrailer: Boolean,
        waypoints: List<LatLng>
    ): Route? {
        val snap = requireSnapshot()
        searchJob?.cancel()
        val points = listOf(start) + waypoints + listOf(end)
        val parts = points.zipWithNext()
        val router = CrossBorderRouter(snap.graphs, snap.overlay) { FileLogger.log(it) }
        val best = AtomicReferenceArray<Plan?>(parts.size)
        val firstPlan = parts.map { CompletableDeferred<Unit>() }
        val errors = arrayOfNulls<Exception>(parts.size)
        val seeds = parts.map { (_, to) -> lastGates.firstOrNull { CrossBorderRouter.distanceM(it.first, to) < SEED_MATCH_M }?.second }
        val t0 = System.currentTimeMillis()

        val job = scope.launch {
            parts.mapIndexed { i, (from, to) ->
                async {
                    try {
                        router.solve(from, to, hasTrailer, seeds[i], isActive = { isActive }) { plan ->
                            best.set(i, plan)
                            firstPlan[i].complete(Unit)
                        }
                    } catch (e: Exception) {
                        errors[i] = e
                    } finally {
                        firstPlan[i].complete(Unit)
                    }
                }
            }.awaitAll()
        }
        searchJob = job

        try {
            // every part has a route (or failed) ...
            firstPlan.forEach { it.await() }
            // ... then the rest of the time budget for better ones
            val left = SHOW_AFTER_MS - (System.currentTimeMillis() - t0)
            if (left > 0) withTimeoutOrNull(left) { job.join() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            job.cancel()
            throw e
        }

        val shown = (0 until parts.size).map { i ->
            best.get(i) ?: throw (errors[i] ?: Exception(
                "Keine Route gefunden (${describe(parts[i].first)} → ${describe(parts[i].second)})."))
        }
        val route = withContext(Dispatchers.IO) { build(snap, shown, hasTrailer) }
        val searchMs = System.currentTimeMillis() - t0
        FileLogger.log("CountryRouting: shown after $searchMs ms: ${shown.joinToString(" | ") { it.description }} " +
            "(${route.time / 60000} min, ${(route.distance / 1000).toInt()} km), search ${if (job.isCompleted) "complete" else "continues"}")
        remember(parts, shown)

        if (!job.isCompleted) scope.launch {
            job.join()
            if (job.isCancelled) return@launch
            val final = (0 until parts.size).map { best.get(it) ?: return@launch }
            val savedWeight = shown.sumOf { it.cost.weight } - final.sumOf { it.cost.weight }
            val savedMs = shown.sumOf { it.cost.timeMs } - final.sumOf { it.cost.timeMs }
            FileLogger.log("CountryRouting: search complete after ${System.currentTimeMillis() - t0} ms: " +
                "${final.joinToString(" | ") { it.description }}, saves ${savedMs / 1000} s")
            if (savedWeight <= 0 || savedMs < MIN_UPDATE_SAVING_MS) return@launch
            try {
                val better = build(snap, final, hasTrailer)
                remember(parts, final)
                updates.tryEmit(RouteUpdate(previous = route, route = better, savedMs = savedMs,
                    via = final.flatMap { it.gates }.joinToString(", ") { describeGate(it) }))
            } catch (e: Exception) {
                FileLogger.log("CountryRouting: improved route not buildable: ${e.message}", "WARN")
            }
        }
        return route
    }

    private fun remember(parts: List<Pair<LatLng, LatLng>>, plans: List<Plan>) {
        lastGates = parts.indices.map { parts[it].second to plans[it].gates }
    }

    /** Full routes (geometry, instructions, details) for the legs of the plans, joined. */
    private fun build(snap: CountrySnapshot, plans: List<Plan>, hasTrailer: Boolean): Route {
        val routes = ArrayList<Route>()
        val joins = ArrayList<RouteStitcher.Join>()
        plans.forEachIndexed { p, plan ->
            plan.legs.forEachIndexed { l, leg ->
                val g = snap.graphs[leg.country] ?: throw Exception("Land ${leg.country} nicht geladen.")
                val resp = g.hopper.route(GraphHopperRoutingService.newRequest(g.hopper, listOf(leg.from, leg.to), hasTrailer, full = true))
                if (resp.hasErrors()) throw Exception(resp.errors.joinToString(", ") { it.message ?: "Routing-Fehler" })
                if (routes.isNotEmpty()) joins.add(if (l == 0) RouteStitcher.Join.VIA else RouteStitcher.Join.BORDER)
                routes.add(GraphHopperRoutingService.toRoute(g.hopper, resp.best))
            }
            if (p == plans.size - 1 && joins.size != routes.size - 1) error("join count")
        }
        val route = RouteStitcher.concat(routes, joins)
        return route.copy(borderCrossings = borderCrossings(snap, route.points))
    }

    /** Country changes along the route (country areas, checked about every [CROSSING_STEP_M]). */
    private fun borderCrossings(snap: CountrySnapshot, points: List<LatLng>): List<BorderCrossing> {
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

    private fun describe(p: LatLng) = "%.4f, %.4f".format(java.util.Locale.ROOT, p.latitude, p.longitude)
    private fun describeGate(g: Gate) = "${g.a}–${g.b} (${g.roadClass})"

    private fun at(location: LatLng): GraphHopperRoutingService? =
        snapshot()?.graphAt(location.latitude, location.longitude)?.service

    override suspend fun getStreetName(location: LatLng): String? = at(location)?.getStreetName(location)
    override suspend fun snapToRoad(location: LatLng): LatLng = at(location)?.snapToRoad(location) ?: location
    override suspend fun getSpeedLimit(location: LatLng): RoadSpeedLimit? = at(location)?.getSpeedLimit(location)
    override suspend fun getRoadContext(location: LatLng): RoadContext? = at(location)?.getRoadContext(location)

    /** Country code at a position (country area), for border notices. */
    fun countryAt(location: LatLng): String? =
        snapshot()?.graphs?.values?.firstOrNull { it.pack.inCore(location.latitude, location.longitude) }?.code

    fun close() { searchJob?.cancel() }

    companion object {
        const val SHOW_AFTER_MS = 2500L
        /** A better route found later must save at least this much time to replace the shown one. */
        const val MIN_UPDATE_SAVING_MS = 60_000L
        private const val SEED_MATCH_M = 100.0
        private const val CROSSING_STEP_M = 150.0
    }
}
