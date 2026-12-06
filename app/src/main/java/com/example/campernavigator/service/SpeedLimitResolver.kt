package com.example.campernavigator.service

import org.maplibre.android.geometry.LatLng
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** MAP: signposted limit from the map; ESTIMATED: legal default the map builder filled in for an untagged road. */
enum class SpeedLimitSource { NONE, MAP, ESTIMATED, CAMERA }

/**
 * Combines the two speed limit sources:
 *  - path 1: the limit stored in the map database (GraphHopper `max_speed`); with an estimated map pack it
 *    may be a legal default instead of a signposted value (`max_speed_estimated`)
 *  - path 2: a speed limit sign recognised by the camera (Hailo-8, broadcast by HailoVision)
 *
 * A recognised sign always wins over the map. It stays valid until
 *  - an end-of-limit sign is recognised ([onCameraSign] with 0) or another limit sign replaces it,
 *  - the street changes (turning onto another road),
 *  - the map limit changes (a new road section begins),
 *  - or [maxDistanceM] were driven without the sign being confirmed again.
 *
 * Street and map limit changes within [graceDistanceM] after the sign are ignored, because the map
 * section boundary rarely lies exactly at the sign; the reference values follow the map until then.
 */
class SpeedLimitResolver(
    private val maxDistanceM: Double = 2000.0,
    private val graceDistanceM: Double = 150.0,
    private val maxJumpM: Double = 500.0,
    /** A pending exit sign is dropped if the carriageway was not left within this distance. */
    private val exitMaxDistanceM: Double = 1000.0,
    /**
     * The carriageway counts as left after this distance on another street: right after the split the slip road
     * runs close beside the carriageway, so a position may snap to it while still on the motorway.
     */
    private val exitConfirmM: Double = 150.0,
) {
    data class Result(val limit: Int?, val source: SpeedLimitSource)

    /** State carried over a restart of the app or the system ([snapshot] / [restore]). */
    data class Snapshot(
        val position: LatLng,
        val cameraLimit: Int?,
        /** Distance driven since the camera sign. */
        val cameraDrivenM: Double,
        val cameraStreet: String?,
        val cameraMapLimit: Int?,
        val street: String?,
        val mapLimit: Int?,
        val mapEstimated: Boolean,
    )

    private var lastPosition: LatLng? = null
    // Set by restore(): the first position after it must be near the saved one, else the vehicle was moved.
    private var awaitingFirstPosition = false
    private var odometerM = 0.0

    private var cameraLimit: Int? = null
    private var cameraOdometerM = 0.0
    private var cameraStreet: String? = null
    private var cameraMapLimit: Int? = null

    private var street: String? = null
    private var mapLimit: Int? = null
    private var mapEstimated = false

    // Exit sign waiting for the vehicle to leave the carriageway (see onPendingExitSign).
    private var pendingExit: Int? = null
    private var pendingOdometerM = 0.0
    private var pendingStreet: String? = null
    private var offCarriagewaySinceM: Double? = null

    val cameraValue: Int? get() = cameraLimit
    val pendingExitValue: Int? get() = pendingExit

    /** Feeds the current position and what the map says about it ([mapEstimated]: the map limit is a legal default). */
    fun onPosition(position: LatLng, street: String?, mapLimit: Int?, mapEstimated: Boolean = false) {
        lastPosition?.let { last ->
            val d = distanceM(last, position)
            // A jump (demo drive ended, first fix after a tunnel) is no driven distance.
            if (d <= maxJumpM) odometerM += d
            else if (awaitingFirstPosition) clear("moved ${d.toInt()} m while switched off")
        }
        awaitingFirstPosition = false
        lastPosition = position
        this.street = street
        this.mapLimit = mapLimit
        this.mapEstimated = mapLimit != null && mapEstimated

        checkPendingExit()

        if (cameraLimit == null) return
        val driven = odometerM - cameraOdometerM
        if (driven <= graceDistanceM) {
            if (street != null) cameraStreet = street
            if (mapLimit != null) cameraMapLimit = mapLimit
            return
        }
        when {
            driven > maxDistanceM -> clear("distance ${driven.toInt()} m")
            street != null && cameraStreet != null && street != cameraStreet -> clear("street $cameraStreet -> $street")
            mapLimit != null && cameraMapLimit != null && mapLimit != cameraMapLimit -> clear("map $cameraMapLimit -> $mapLimit")
        }
    }

    /** A sign from the camera: km/h, or 0 for a sign that lifts the limit. */
    fun onCameraSign(speed: Int) {
        if (speed <= 0) {
            clear("end sign")
            return
        }
        cameraLimit = speed
        cameraOdometerM = odometerM
        cameraStreet = street
        cameraMapLimit = mapLimit
    }

    /**
     * A sign that belongs to a motorway exit ([SignPlaceSelector]): it applies only once the vehicle has left the
     * carriageway, i.e. has driven [exitConfirmM] on a street other than the one the sign was seen on; then it
     * becomes the camera value for the slip road. Dropped after [exitMaxDistanceM] on the carriageway, or if the
     * street is unknown. A later exit sign replaces it.
     */
    fun onPendingExitSign(speed: Int) {
        pendingExit = speed
        pendingOdometerM = odometerM
        pendingStreet = street
        offCarriagewaySinceM = null
        if (street == null) dropPending("street unknown")
    }

    private fun checkPendingExit() {
        val speed = pendingExit ?: return
        if (street != pendingStreet) {
            val since = offCarriagewaySinceM ?: odometerM.also { offCarriagewaySinceM = it }
            if (odometerM - since >= exitConfirmM) {
                pendingExit = null
                event = "exit sign ${SignPlaceSelector.value(speed)} applies: $pendingStreet -> $street"
                if (speed <= 0) {
                    clear("end sign at the exit")
                } else {
                    cameraLimit = speed
                    cameraOdometerM = odometerM
                    cameraStreet = street
                    cameraMapLimit = mapLimit
                }
                return
            }
        } else {
            offCarriagewaySinceM = null
        }
        val driven = odometerM - pendingOdometerM
        if (driven > exitMaxDistanceM) dropPending("still on $pendingStreet after ${driven.toInt()} m")
    }

    private fun dropPending(reason: String) {
        pendingExit?.let { event = "exit sign ${SignPlaceSelector.value(it)} dropped ($reason)" }
        pendingExit = null
    }

    private var event: String? = null

    /** What happened to a pending exit sign since the last call (for the log), or null. */
    fun takeEvent(): String? = event.also { event = null }

    fun reset() {
        cameraLimit = null
        lastPosition = null
        pendingExit = null
    }

    /**
     * The current state for saving. Before the first position (no GPS fix yet) [fallbackPosition] is
     * used, e.g. the last saved one; without both there is nothing to save.
     */
    fun snapshot(fallbackPosition: LatLng? = null): Snapshot? {
        val position = lastPosition ?: fallbackPosition ?: return null
        return Snapshot(
            position = position,
            cameraLimit = cameraLimit,
            cameraDrivenM = if (cameraLimit != null) odometerM - cameraOdometerM else 0.0,
            cameraStreet = cameraStreet,
            cameraMapLimit = cameraMapLimit,
            street = street,
            mapLimit = mapLimit,
            mapEstimated = mapEstimated,
        )
    }

    /**
     * Continues from a saved state: the limit is shown again right away, and the usual rules (street, map
     * limit, distance) keep applying. If the first position afterwards is more than [maxJumpM] away from
     * the saved one, the vehicle was moved meanwhile and the camera value is dropped.
     */
    fun restore(s: Snapshot) {
        lastPosition = s.position
        odometerM = 0.0
        cameraLimit = s.cameraLimit?.takeIf { it > 0 }
        cameraOdometerM = -s.cameraDrivenM
        cameraStreet = s.cameraStreet
        cameraMapLimit = s.cameraMapLimit
        street = s.street
        mapLimit = s.mapLimit
        mapEstimated = s.mapLimit != null && s.mapEstimated
        awaitingFirstPosition = true
    }

    fun resolve(): Result = when {
        cameraLimit != null -> Result(cameraLimit, SpeedLimitSource.CAMERA)
        mapLimit != null -> Result(mapLimit, if (mapEstimated) SpeedLimitSource.ESTIMATED else SpeedLimitSource.MAP)
        else -> Result(null, SpeedLimitSource.NONE)
    }

    private var clearReason: String? = null

    /** Why the camera value was dropped since the last call (for the log), or null. */
    fun takeClearReason(): String? = clearReason.also { clearReason = null }

    private fun clear(reason: String) {
        if (cameraLimit != null) clearReason = reason
        cameraLimit = null
    }

    companion object {
        fun distanceM(a: LatLng, b: LatLng): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLon = Math.toRadians(b.longitude - a.longitude)
            val h = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * asin(sqrt(h))
        }
    }
}
