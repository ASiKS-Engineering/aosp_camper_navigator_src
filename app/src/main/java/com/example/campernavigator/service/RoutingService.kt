package com.example.campernavigator.service

import com.example.campernavigator.model.VehicleProfile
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
    val segmentSpeedKmh: FloatArray? = null
)

interface RoutingService {
    suspend fun calculateRoute(
        start: LatLng,
        end: LatLng,
        profile: VehicleProfile,
        hasTrailer: Boolean = false,
        waypoints: List<LatLng> = emptyList()
    ): Route?

    suspend fun getStreetName(location: LatLng): String?

    suspend fun snapToRoad(location: LatLng): LatLng

    suspend fun getSpeedLimit(location: LatLng): RoadSpeedLimit?

    /** Road class and nearby motorway exits at [location], for choosing between camera signs; null if unknown. */
    suspend fun getRoadContext(location: LatLng): RoadContext? = null
}
