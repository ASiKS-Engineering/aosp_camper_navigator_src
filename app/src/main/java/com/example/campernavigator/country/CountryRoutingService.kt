package com.example.campernavigator.country

import com.example.campernavigator.model.VehicleProfile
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
    /** The last route returned (or published as an update), for [alternatives]. */
    @Volatile private var lastBuilt: RouteBuilder.Built? = null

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
        val builder = RouteBuilder(snap, hasTrailer)
        val built = withContext(Dispatchers.IO) { builder.build(shown.map { it.legs }) }
        val route = built.route
        lastBuilt = built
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
                val betterBuilt = builder.build(final.map { it.legs })
                val better = betterBuilt.route
                remember(parts, final)
                if (lastBuilt === built) lastBuilt = betterBuilt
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

    override suspend fun alternatives(route: Route, onFound: (List<Route>) -> Unit): List<Route> {
        val built = lastBuilt?.takeIf { it.route === route } ?: return emptyList()
        val snap = requireSnapshot()
        return withContext(Dispatchers.Default) {
            val job = coroutineContext[Job]
            AlternativeRoutes(snap, log = { FileLogger.log(it) })
                .find(built, isActive = { job?.isActive != false }) { options -> onFound(options.map { it.route }) }
                .map { it.route }
        }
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
    }
}
