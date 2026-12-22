package com.example.campernavigator.service

import com.example.campernavigator.model.VehicleProfile
import com.graphhopper.GHRequest
import com.graphhopper.GraphHopper
import com.graphhopper.util.RoundaboutInstruction
import com.graphhopper.routing.util.EdgeFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng

class GraphHopperRoutingService(
    private val hopper: GraphHopper,
) : RoutingService {

    private val translation = hopper.translationMap.getWithFallBack(java.util.Locale.GERMAN)

    override suspend fun calculateRoute(
        start: LatLng,
        end: LatLng,
        profile: VehicleProfile,
        hasTrailer: Boolean,
        waypoints: List<LatLng>
    ): Route? = withContext(Dispatchers.IO) {
        android.util.Log.d("RoutingService", "Berechne Camper-Route (GH 11.0): H=${profile.height}m, W=${profile.weight}t, Anhänger=$hasTrailer, Waypoints=${waypoints.size}")
        val request = newRequest(hopper, listOf(start) + waypoints + listOf(end), hasTrailer, full = true)

        val response = try {
            hopper.route(request)
        } catch (e: Exception) {
            android.util.Log.e("RoutingService", "Fehler bei GH 11.0 Routenberechnung", e)
            throw Exception(e.message ?: "Interner Routing-Fehler")
        }

        if (response.hasErrors()) {
            val allErrors = response.errors.joinToString(", ") { it.message ?: "Unknown" }
            android.util.Log.e("RoutingService", "Routenfehler: $allErrors")
            throw Exception(allErrors)
        }
        toRoute(hopper, response.best, translation)
    }

    override suspend fun getStreetName(location: LatLng): String? = withContext(Dispatchers.IO) {
        try {
            val snap = hopper.locationIndex.findClosest(location.latitude, location.longitude, EdgeFilter.ALL_EDGES)
            if (snap.isValid) {
                val edge = snap.closestEdge
                val name = edge.name
                // GraphHopper 11 keeps the road number as key value "street_ref" (motorways mostly have no name)
                var ref: String? = try {
                    (edge.getValue("street_ref") as? String)?.takeIf { it.isNotBlank() }
                } catch (e: Exception) { null }

                val em = hopper.encodingManager
                if (ref == null) try {
                    if (em.hasEncodedValue("road_ref")) {
                        ref = edge.get(em.getEncodedValue("road_ref", com.graphhopper.routing.ev.StringEncodedValue::class.java))
                    } else if (em.hasEncodedValue("ref")) {
                        ref = edge.get(em.getEncodedValue("ref", com.graphhopper.routing.ev.StringEncodedValue::class.java))
                    }
                } catch (e: Exception) { }
                
                if (ref.isNullOrBlank()) {
                    ref = try {
                        val method = edge.javaClass.getMethod("getValue", String::class.java)
                        method.invoke(edge, "ref") as? String
                    } catch (e: Exception) { null }
                }
                
                when {
                    !name.isNullOrBlank() && !ref.isNullOrBlank() -> if (name == ref) name else "$ref ($name)"
                    !name.isNullOrBlank() -> name
                    !ref.isNullOrBlank() -> ref
                    else -> null
                }
            } else null
        } catch (e: Exception) { null }
    }

    override suspend fun snapToRoad(location: LatLng): LatLng = withContext(Dispatchers.IO) {
        try {
            val snap = hopper.locationIndex.findClosest(location.latitude, location.longitude, EdgeFilter.ALL_EDGES)
            if (snap.isValid) LatLng(snap.snappedPoint.lat, snap.snappedPoint.lon) else location
        } catch (e: Exception) { location }
    }

    override suspend fun getSpeedLimit(location: LatLng): RoadSpeedLimit? = withContext(Dispatchers.IO) {
        try {
            val snap = hopper.locationIndex.findClosest(location.latitude, location.longitude, EdgeFilter.ALL_EDGES)
            if (snap.isValid) {
                val edge = snap.closestEdge
                val em = hopper.encodingManager
                val estimated = em.hasEncodedValue(MAX_SPEED_ESTIMATED) &&
                    edge.get(em.getBooleanEncodedValue(MAX_SPEED_ESTIMATED))
                val keys = listOf("max_speed", "max_speed_forward", "max_speed_backward")
                for (key in keys) {
                    if (em.hasEncodedValue(key)) {
                        val speed = edge.get(em.getDecimalEncodedValue(key))
                        if (speed > 0 && speed < 200) return@withContext RoadSpeedLimit(speed.toInt(), estimated)
                    }
                }
                null
            } else null
        } catch (e: Exception) { null }
    }

    override suspend fun getRoadContext(location: LatLng): RoadContext? = withContext(Dispatchers.IO) {
        try {
            ExitFinder.roadContext(hopper, location.latitude, location.longitude)
        } catch (e: Exception) {
            android.util.Log.w("RoutingService", "road context failed", e)
            null
        }
    }

    companion object {
        /** Set by the map builder's speed limit estimation (GraphHopper max_speed_calculator). */
        const val MAX_SPEED_ESTIMATED = "max_speed_estimated"

        /**
         * A* epsilon (weighted A*) for vehicles with a speed limit. The packs' landmarks are computed for the pack
         * model (up to 130 km/h); with a vehicle limited to e.g. 80 km/h they are weak bounds and the exact search
         * explores huge areas: Hamburg → München with trailer took 16.8 s on the Pi, 0.48 s with 1.3, the route
         * about as fast. On 150 random routes per vehicle (EpsilonRealDataTest) routes got 0.0–0.14 % worse on
         * average (max 1.9 %) and 1.2–2.4× faster with an 80 km/h limit; without a limit 1.3 gains nothing.
         * 1.6 is pathologically slow in GraphHopper 11 (69 s), so do not raise it.
         */
        const val ROUTING_EPSILON = 1.3
        /** Vehicles limited to at most this speed (km/h) route with [ROUTING_EPSILON]. */
        const val EPSILON_MAX_SPEED_KMH = 100.0

        /** Epsilon of requests that do not name one; set from the vehicle model by GraphHopperEngine ([epsilonFor]). */
        @Volatile var defaultEpsilon = 1.0

        /** [ROUTING_EPSILON] if [model] limits the speed to at most [EPSILON_MAX_SPEED_KMH], else 1 (exact). */
        fun epsilonFor(model: com.graphhopper.util.CustomModel): Double =
            if ((PackRouting.speedLimit(model) ?: Double.MAX_VALUE) <= EPSILON_MAX_SPEED_KMH) ROUTING_EPSILON else 1.0

        /** "camper_trailer" if the graph has it and a trailer is attached, else "camper" (or the graph's first profile). */
        fun profileName(hopper: GraphHopper, hasTrailer: Boolean): String {
            val loadedProfiles = hopper.profiles.map { it.name }
            val requestedProfile = if (hasTrailer) "camper_trailer" else "camper"
            return when {
                loadedProfiles.contains(requestedProfile) -> requestedProfile
                loadedProfiles.contains("camper") -> "camper"
                loadedProfiles.isNotEmpty() -> loadedProfiles.first()
                else -> requestedProfile
            }
        }

        /**
         * Request as the app routes. [full] = false: only weight, time and distance (no geometry, instructions or details),
         * for evaluating candidates when routes are stitched across country packs. [edgeIds]: path detail "edge_id"
         * (with [full]). [penaltyId]: penalised edges registered in [AltPenalties], weighted with [penaltyFactor].
         */
        fun newRequest(hopper: GraphHopper, points: List<LatLng>, hasTrailer: Boolean, full: Boolean,
                       epsilon: Double = defaultEpsilon, edgeIds: Boolean = false,
                       penaltyId: Int = -1, penaltyFactor: Double = 1.2): GHRequest =
            GHRequest().apply {
                points.forEach { addPoint(com.graphhopper.util.shapes.GHPoint(it.latitude, it.longitude)) }
                setProfile(profileName(hopper, hasTrailer))
                if (full) {
                    // max_speed_estimated only exists in map packs built with speed limit estimation.
                    setPathDetails(listOf("max_speed", "average_speed") +
                        (if (hopper.encodingManager.hasEncodedValue(MAX_SPEED_ESTIMATED)) listOf(MAX_SPEED_ESTIMATED) else emptyList()) +
                        (if (edgeIds) listOf("edge_id") else emptyList()) +
                        RouteAttributes.DETAILS.filter { hasDetail(hopper, it) })
                } else {
                    putHint("instructions", false)
                    putHint("calc_points", false)
                }
                putHint("index.max_region_search", 1000)
                putHint("index.high_resolution", true)
                putHint("curbside", "any")
                putHint("ch.disable", true)
                putHint("astarbi.epsilon", epsilon)
                if (penaltyId >= 0) {
                    putHint(AltPenalties.HINT, penaltyId)
                    putHint(AltPenalties.FACTOR_HINT, penaltyFactor)
                }
                algorithm = "astarbi"
            }

        /** street_ref/street_name come from the edges' key values, the others from encoded values. */
        private fun hasDetail(hopper: GraphHopper, name: String) =
            name == "street_ref" || name == "street_name" || hopper.encodingManager.hasEncodedValue(name)

        fun toRoute(hopper: GraphHopper, bestPath: com.graphhopper.ResponsePath, translation: com.graphhopper.util.Translation =
            hopper.translationMap.getWithFallBack(java.util.Locale.GERMAN)): Route {
            val points = mutableListOf<LatLng>()
            val pointList = bestPath.points
            for (i in 0 until pointList.size()) {
                points.add(LatLng(pointList.getLat(i), pointList.getLon(i)))
            }

            val instructions = bestPath.instructions.map {
                val roundaboutExit = if (it is RoundaboutInstruction) {
                    it.exitNumber
                } else null

                RouteInstruction(
                    text = it.getTurnDescription(translation),
                    streetName = it.name,
                    distance = it.distance,
                    time = it.time,
                    location = LatLng(it.points.getLat(0), it.points.getLon(0)),
                    sign = it.sign,
                    roundaboutExit = roundaboutExit
                )
            }

            val speedLimits = mergeSpeedLimitDetails(
                segmentCount = points.size - 1,
                speeds = bestPath.pathDetails["max_speed"].orEmpty()
                    .map { DetailSpan(it.first, it.last, (it.value as? Number)?.toDouble()) },
                estimated = bestPath.pathDetails[MAX_SPEED_ESTIMATED].orEmpty()
                    .map { DetailSpan(it.first, it.last, it.value == true) },
            )

            // Speed the routing model assumes per edge (road speed capped by the vehicle model); drives the demo mode.
            val segmentSpeedKmh = bestPath.pathDetails["average_speed"]?.let { details ->
                FloatArray((points.size - 1).coerceAtLeast(0)).also { out ->
                    for (detail in details) {
                        val speed = (detail.value as? Number)?.toFloat() ?: continue
                        for (i in detail.first until minOf(detail.last, out.size)) out[i] = speed
                    }
                }
            }

            return Route(
                points = points,
                distance = bestPath.distance,
                time = bestPath.time,
                instructions = instructions,
                speedLimits = speedLimits,
                segmentSpeedKmh = segmentSpeedKmh,
                attributes = RouteAttributes.from(points, RouteAttributes.DETAILS.associateWith { name ->
                    bestPath.pathDetails[name].orEmpty().map { RouteAttributes.Companion.Span(it.first, it.last, it.value) }
                }),
            )
        }
    }
}
