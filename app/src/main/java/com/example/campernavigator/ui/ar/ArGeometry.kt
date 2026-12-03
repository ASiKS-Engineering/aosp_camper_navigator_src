package com.example.campernavigator.ui.ar

import org.maplibre.android.geometry.LatLng
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * Settings of the AR view: switch and camera calibration (mounting of the front camera that HailoVision uses).
 */
data class ArSettings(
    /** Show the AR view before maneuvers while navigating. */
    val enabled: Boolean = false,
    /** Test: show it during the whole navigation, also without a camera image. */
    val alwaysShow: Boolean = false,
    /** Height of the lens above the road in meters. */
    val cameraHeightM: Float = 1.8f,
    /** Downward tilt of the camera in degrees (negative: tilted up). */
    val pitchDeg: Float = 4f,
    /** Horizontal field of view of the displayed image in degrees. */
    val hfovDeg: Float = 62f,
    /** The camera looks this many degrees right of the driving direction (negative: left). */
    val yawDeg: Float = 0f,
    /** The view appears this many meters before a maneuver. */
    val showDistanceM: Int = 50,
)

/** A point on the road in the vehicle frame: [x] meters right, [z] meters ahead. */
data class GroundPoint(val x: Double, val z: Double)

/**
 * The route ahead of the vehicle as a polyline in a local metric plane (east/north in meters, origin at the
 * vehicle) with the cumulative distance of each vertex. Equirectangular: exact enough for a few hundred meters.
 */
class ArPath private constructor(
    private val east: DoubleArray,
    private val north: DoubleArray,
    private val cum: DoubleArray,
    /** Distance along the path to the maneuver point, or null if it is not on this part of the route. */
    val maneuverS: Double?,
) {
    val length: Double get() = cum.last()

    /** Position (east, north) at distance s along the path, clamped to the path. */
    fun at(s: Double): Pair<Double, Double> {
        if (s <= 0.0) return east[0] to north[0]
        if (s >= length) return east.last() to north.last()
        var i = 1
        while (i < cum.size - 1 && cum[i] < s) i++
        val seg = cum[i] - cum[i - 1]
        val f = if (seg > 0.0) (s - cum[i - 1]) / seg else 0.0
        return (east[i - 1] + (east[i] - east[i - 1]) * f) to (north[i - 1] + (north[i] - north[i - 1]) * f)
    }

    /** Unit direction (east, north) of the path around distance s (over +-[span] meters, smooths short kinks). */
    fun direction(s: Double, span: Double = 2.0): Pair<Double, Double> {
        val (e0, n0) = at((s - span).coerceAtLeast(0.0))
        val (e1, n1) = at((s + span).coerceAtMost(length))
        val d = hypot(e1 - e0, n1 - n0)
        return if (d < 1e-6) 0.0 to 1.0 else (e1 - e0) / d to (n1 - n0) / d
    }

    /** Driving direction at the vehicle (radians, clockwise from north), from the route geometry ahead. */
    fun headingRad(): Double {
        val (e, n) = direction(HEADING_LOOKAHEAD_M / 2, HEADING_LOOKAHEAD_M / 2)
        return atan2(e, n)
    }

    companion object {
        private const val METERS_PER_DEGREE = 111_320.0
        private const val HEADING_LOOKAHEAD_M = 8.0
        private const val MANEUVER_MATCH_M = 30.0

        /**
         * The route from the vehicle onwards. The vehicle is at [start] on segment [segment] (points[segment] ->
         * points[segment + 1]) and is moved [advance] meters further along the route (extrapolation between position
         * fixes). Returns null if the route has no point ahead.
         */
        fun build(
            points: List<LatLng>,
            segment: Int,
            start: LatLng,
            advance: Double,
            maneuver: LatLng?,
            maxAhead: Double = 300.0,
        ): ArPath? {
            if (points.size < 2) return null
            var seg = segment.coerceIn(0, points.size - 2)
            val lat0 = start.latitude
            val cosLat = cos(Math.toRadians(lat0))
            fun e(p: LatLng) = (p.longitude - start.longitude) * cosLat * METERS_PER_DEGREE
            fun n(p: LatLng) = (p.latitude - lat0) * METERS_PER_DEGREE

            // Move the start along the route.
            var se = 0.0
            var sn = 0.0
            var rest = advance.coerceAtLeast(0.0)
            while (rest > 0.0) {
                val te = e(points[seg + 1])
                val tn = n(points[seg + 1])
                val d = hypot(te - se, tn - sn)
                if (rest < d) {
                    se += (te - se) * rest / d
                    sn += (tn - sn) * rest / d
                    break
                }
                rest -= d
                se = te
                sn = tn
                if (seg + 1 >= points.size - 1) break
                seg++
            }

            val es = ArrayList<Double>()
            val ns = ArrayList<Double>()
            val cs = ArrayList<Double>()
            es += 0.0; ns += 0.0; cs += 0.0
            var i = seg + 1
            while (i < points.size && cs.last() < maxAhead) {
                val pe = e(points[i]) - se
                val pn = n(points[i]) - sn
                val d = hypot(pe - es.last(), pn - ns.last())
                if (d > 0.01) {
                    es += pe; ns += pn; cs += cs.last() + d
                }
                i++
            }
            if (es.size < 2) return null

            var maneuverS: Double? = null
            if (maneuver != null) {
                val me = e(maneuver) - se
                val mn = n(maneuver) - sn
                var best = Double.MAX_VALUE
                for (k in es.indices) {
                    val d = hypot(es[k] - me, ns[k] - mn)
                    if (d < best) {
                        best = d
                        maneuverS = cs[k]
                    }
                }
                if (best > MANEUVER_MATCH_M) maneuverS = null
            }
            return ArPath(es.toDoubleArray(), ns.toDoubleArray(), cs.toDoubleArray(), maneuverS)
        }
    }
}

/**
 * Pinhole projection of the camera image: camera [ArSettings.cameraHeightM] above the road, tilted down by
 * [ArSettings.pitchDeg], horizontal field of view [ArSettings.hfovDeg], image [width] x [height] pixels.
 * [headingRad] is the driving direction; the camera looks [ArSettings.yawDeg] to its right.
 */
class ArProjector(settings: ArSettings, private val width: Float, private val height: Float, headingRad: Double) {
    private val camHeight = settings.cameraHeightM.toDouble()
    private val pitch = Math.toRadians(settings.pitchDeg.toDouble())
    private val focal = (width / 2.0) / tan(Math.toRadians(settings.hfovDeg.toDouble()) / 2.0)
    private val yaw = headingRad + Math.toRadians(settings.yawDeg.toDouble())
    private val cosYaw = cos(yaw)
    private val sinYaw = sin(yaw)
    private val cosPitch = cos(pitch)
    private val sinPitch = sin(pitch)

    /** Local east/north (meters, origin at the vehicle) to the camera's ground frame (x right, z ahead). */
    fun toVehicle(east: Double, north: Double): GroundPoint =
        GroundPoint(east * cosYaw - north * sinYaw, east * sinYaw + north * cosYaw)

    /** Depth along the optical axis of a point [up] meters above the road; <= NEAR_M means not drawable. */
    fun depth(p: GroundPoint, up: Double = 0.0): Double = p.z * cosPitch - (up - camHeight) * sinPitch

    /** Image position (pixels) of a point [up] meters above the road, or null if it is behind the near plane. */
    fun project(p: GroundPoint, up: Double = 0.0): Pair<Float, Float>? {
        val y = up - camHeight
        val zc = p.z * cosPitch - y * sinPitch
        if (zc < NEAR_M) return null
        val yc = y * cosPitch + p.z * sinPitch
        return (width / 2.0 + focal * p.x / zc).toFloat() to (height / 2.0 - focal * yc / zc).toFloat()
    }

    /** Size in pixels of an object of [meters] at depth [depth]. */
    fun scale(meters: Double, depth: Double): Float = (focal * meters / depth).toFloat()

    companion object {
        const val NEAR_M = 1.0
    }
}
