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
    private val maxJumpM: Double = 500.0
) {
    data class Result(val limit: Int?, val source: SpeedLimitSource)

    private var lastPosition: LatLng? = null
    private var odometerM = 0.0

    private var cameraLimit: Int? = null
    private var cameraOdometerM = 0.0
    private var cameraStreet: String? = null
    private var cameraMapLimit: Int? = null

    private var street: String? = null
    private var mapLimit: Int? = null
    private var mapEstimated = false

    val cameraValue: Int? get() = cameraLimit

    /** Feeds the current position and what the map says about it ([mapEstimated]: the map limit is a legal default). */
    fun onPosition(position: LatLng, street: String?, mapLimit: Int?, mapEstimated: Boolean = false) {
        lastPosition?.let { last ->
            val d = distanceM(last, position)
            // A jump (demo drive ended, first fix after a tunnel) is no driven distance.
            if (d <= maxJumpM) odometerM += d
        }
        lastPosition = position
        this.street = street
        this.mapLimit = mapLimit
        this.mapEstimated = mapLimit != null && mapEstimated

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

    fun reset() {
        cameraLimit = null
        lastPosition = null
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
