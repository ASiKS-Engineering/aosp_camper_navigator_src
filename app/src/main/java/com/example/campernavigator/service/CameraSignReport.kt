package com.example.campernavigator.service

import android.content.Intent
import java.util.Locale

/**
 * A speed limit sign place reported by HailoVision (`com.asiks.hailovision.action.SPEED_LIMIT`).
 *
 * HailoVision follows every sign through the picture and reports a place once its signs have left the picture:
 * [chosen] is the sign it took for the own lane (smallest lateral offset), [candidates] are all signs of the
 * place, nearest to the own lane first. Positions are rough estimates from the box size and the standard sign
 * diameter (see SpeedSignTracker in device/brcm/rpi5/hailo/vision).
 *
 * Older HailoVision versions and test broadcasts (`am broadcast ... --ei speed 50`) send only `speed`; then the
 * position is unknown ([CameraSign.mount] null, offsets NaN) and the place has just that one sign.
 */
data class CameraSignReport(val chosen: CameraSign, val candidates: List<CameraSign>) {

    data class CameraSign(
        /** km/h, 0 = end of the limit. */
        val speed: Int,
        val score: Float,
        val label: String?,
        /** "overhead", "left", "right" or null if unknown. */
        val mount: String?,
        /** Offset from the camera axis in m, positive = right; NaN if unknown. */
        val lateralM: Float,
        /** Height above the camera in m; NaN if unknown. */
        val heightM: Float,
        /** Distance at the nearest view in m (rough); NaN if unknown. */
        val distanceM: Float,
    ) {
        fun describe(): String {
            val value = if (speed == 0) "end" else speed.toString()
            val where = if (mount == null) "" else
                String.format(Locale.ROOT, " %s x %+.1f m h %+.1f m d %.0f m", mount, lateralM, heightM, distanceM)
            return String.format(Locale.ROOT, "%s (%s, %.2f)%s", value, label, score, where)
        }
    }

    fun describe(): String {
        val others = candidates.filter { it !== chosen }
        return chosen.describe() + if (others.isEmpty()) "" else ", also " + others.joinToString { it.describe() }
    }

    companion object {
        /**
         * Builds a report from the broadcast values; the candidate arrays are used only when they are all
         * present with the same length and their first entry is the chosen sign, else the place is [chosen] alone.
         */
        fun of(
            chosen: CameraSign,
            speeds: IntArray?,
            scores: FloatArray?,
            labels: Array<String?>?,
            mounts: Array<String?>?,
            lateral: FloatArray?,
            height: FloatArray?,
            distance: FloatArray?,
        ): CameraSignReport {
            val n = speeds?.size ?: 0
            val complete = n > 0 && scores?.size == n && labels?.size == n && mounts?.size == n &&
                lateral?.size == n && height?.size == n && distance?.size == n
            if (!complete || speeds!![0] != chosen.speed) return CameraSignReport(chosen, listOf(chosen))
            val list = (0 until n).map { i ->
                if (i == 0) chosen
                else CameraSign(speeds[i], scores!![i], labels!![i], mounts!![i], lateral!![i], height!![i], distance!![i])
            }
            return CameraSignReport(chosen, list)
        }

        /** The report of a SPEED_LIMIT broadcast, or null without a valid `speed`. */
        fun fromIntent(intent: Intent): CameraSignReport? {
            val speed = intent.getIntExtra("speed", -1)
            if (speed < 0) return null
            val chosen = CameraSign(
                speed = speed,
                score = intent.getFloatExtra("score", 0f),
                label = intent.getStringExtra("label"),
                mount = intent.getStringExtra("mount"),
                lateralM = intent.getFloatExtra("lateral_m", Float.NaN),
                heightM = intent.getFloatExtra("height_m", Float.NaN),
                distanceM = intent.getFloatExtra("distance_m", Float.NaN),
            )
            return of(
                chosen,
                intent.getIntArrayExtra("cand_speed"),
                intent.getFloatArrayExtra("cand_score"),
                intent.getStringArrayExtra("cand_label"),
                intent.getStringArrayExtra("cand_mount"),
                intent.getFloatArrayExtra("cand_lateral_m"),
                intent.getFloatArrayExtra("cand_height_m"),
                intent.getFloatArrayExtra("cand_distance_m"),
            )
        }
    }
}
