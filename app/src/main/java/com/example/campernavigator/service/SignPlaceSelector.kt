package com.example.campernavigator.service

/**
 * Chooses with map knowledge which sign of a camera sign place applies.
 *
 * HailoVision already picks the sign nearest to the own lane. Near a motorway exit that is not enough: the exit
 * sign stands on the right beyond the exit lane, and if no main road sign was seen at the same place it is the
 * only one. So on a motorway or trunk road with an exit nearby ([RoadContext.exitNearby]) the rightmost sign on
 * the right is taken for an exit sign if
 *  - another sign of the place with a different value stands at least [LANE_M] further left, or
 *  - it is the only sign of the place and stands at least [EXIT_MIN_LATERAL_M] right of the camera axis
 *    (from a left lane a main road sign on the right may stand that far as well, but then it is mostly
 *    repeated on the left; a lone far right sign that was a main road sign is lost, see the resolver).
 * An exit sign is not applied right away but kept as [Choice.pendingExit]; it only counts once the vehicle has
 * really left the carriageway (see [SpeedLimitResolver.onPendingExitSign]). The main road takes the sign nearest
 * to the own lane among the others.
 */
object SignPlaceSelector {
    /** About one lane: an exit sign stands at least this much further right than a main road sign. */
    const val LANE_M = 3.0f
    /**
     * A lone sign this far right is beyond the exit lane: right lane centre to the right edge of a motorway is
     * ~5-7 m, to a sign beyond an exit lane 9 m or more.
     */
    const val EXIT_MIN_LATERAL_M = 8.5f

    data class Choice(
        /** km/h to apply now (0 = end of limit), or null. */
        val apply: Int?,
        /** km/h of an exit sign to apply once the carriageway is left, or null. */
        val pendingExit: Int?,
        val reason: String,
    )

    fun choose(report: CameraSignReport, road: RoadContext?): Choice {
        val chosen = report.chosen
        if (road == null || !road.isMotorway || !road.exitNearby) return Choice(chosen.speed, null, "own lane")
        val known = report.candidates.filter { !it.lateralM.isNaN() }
        val rightmost = known.filter { it.mount == "right" }.maxByOrNull { it.lateralM }
            ?: return Choice(chosen.speed, null, "own lane, no sign on the right")
        val others = known.filter { it !== rightmost }
        val besideOther = others.any { it.speed != rightmost.speed && it.lateralM <= rightmost.lateralM - LANE_M }
        // A copy of the same value on the left or overhead means a main road sign (exit signs are not repeated).
        val alone = others.isEmpty() && rightmost.lateralM >= EXIT_MIN_LATERAL_M
        if (!besideOther && !alone) return Choice(chosen.speed, null, "own lane, no exit sign")
        val main = others.filter { it.speed != rightmost.speed }.minByOrNull { Math.abs(it.lateralM) }
        return Choice(main?.speed, rightmost.speed,
            if (main != null) "exit sign right of the main road sign" else "lone sign beyond the exit lane")
    }

    /** For the log: the value of a sign, "end" for 0. */
    fun value(speed: Int?): String = when (speed) {
        null -> "-"
        0 -> "end"
        else -> speed.toString()
    }
}
