package com.example.campernavigator.service

import com.example.campernavigator.model.VehicleProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.maplibre.android.geometry.LatLng

data class RouteInstruction(
    val text: String,
    val streetName: String?,
    val distance: Double,
    val time: Long,
    val location: LatLng,
    val sign: Int = 0, // Entspricht Instruction.getSign() von GraphHopper
    val roundaboutExit: Int? = null
)

data class SpeedLimitInfo(
    val speed: Int,
    val startPointIndex: Int,
    val endPointIndex: Int,
    /** Legal default estimated by the map builder (no maxspeed tag in OSM), not a signposted limit. */
    val estimated: Boolean = false
)

/** Speed limit the map stores for a road; [estimated] as in [SpeedLimitInfo]. */
data class RoadSpeedLimit(
    val speed: Int,
    val estimated: Boolean = false
)

data class Route(
    val points: List<LatLng>,
    val distance: Double,
    val time: Long,
    val instructions: List<RouteInstruction> = emptyList(),
    val speedLimits: List<SpeedLimitInfo> = emptyList(),
    /** Modelled travel speed in km/h for each segment points[i] -> points[i + 1] (includes the vehicle's speed limit). */
    val segmentSpeedKmh: FloatArray? = null,
    /** Where the route enters another country (routing across country packs). */
    val borderCrossings: List<BorderCrossing> = emptyList(),
    /** What the route drives on (roads, toll, ferries, ...), for describing it among alternatives. */
    val attributes: RouteAttributes = RouteAttributes(),
)

/** The route enters country [to] at points[pointIndex]; [from] is the country before (null if unknown). */
data class BorderCrossing(val pointIndex: Int, val from: String?, val to: String)

/** A better route for the one returned earlier ([previous]), found by a search that went on in the background. */
class RouteUpdate(
    val previous: Route,
    val route: Route,
    val savedMs: Long,
    /** Border crossings of the new route, for the message. */
    val via: String
)

interface RoutingService {
    /** Better routes found after [calculateRoute] returned (routing across country packs). */
    val routeUpdates: Flow<RouteUpdate> get() = emptyFlow()

    suspend fun calculateRoute(
        start: LatLng,
        end: LatLng,
        profile: VehicleProfile,
        hasTrailer: Boolean = false,
        waypoints: List<LatLng> = emptyList()
    ): Route?

    /**
     * Up to two alternatives to [route], a route this service returned last (from [calculateRoute] or [routeUpdates]),
     * fastest first; empty if there are none or [route] is not the last one. [onFound] gets the list each time it
     * grows or changes while the search goes on.
     */
    suspend fun alternatives(route: Route, onFound: (List<Route>) -> Unit = {}): List<Route> = emptyList()

    suspend fun getStreetName(location: LatLng): String?

    suspend fun snapToRoad(location: LatLng): LatLng

    suspend fun getSpeedLimit(location: LatLng): RoadSpeedLimit?

    /** Road class and nearby motorway exits at [location], for choosing between camera signs; null if unknown. */
    suspend fun getRoadContext(location: LatLng): RoadContext? = null
}
