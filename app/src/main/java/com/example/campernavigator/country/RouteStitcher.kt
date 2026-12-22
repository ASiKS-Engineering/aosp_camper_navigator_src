package com.example.campernavigator.country

import com.example.campernavigator.service.Route
import com.example.campernavigator.service.RouteInstruction

/** Joins routes computed in different graphs (or between waypoints) into one route. */
object RouteStitcher {
    enum class Join { BORDER, VIA }

    // GraphHopper Instruction signs
    const val SIGN_CONTINUE = 0
    const val SIGN_FINISH = 4
    const val SIGN_REACHED_VIA = 5

    /** Points closer than this are the same point (the gate node in both graphs). */
    private const val SAME_POINT_M = 2.0

    fun concat(routes: List<Route>, joins: List<Join>): Route {
        require(routes.isNotEmpty())
        require(joins.size == routes.size - 1) { "joins: ${joins.size} for ${routes.size} routes" }
        if (routes.size == 1) return routes[0]

        val points = routes[0].points.toMutableList()
        val instructions = routes[0].instructions.toMutableList()
        val speedLimits = routes[0].speedLimits.toMutableList()
        val speeds = ArrayList<Float>()
        var speedsKnown = routes.all { it.segmentSpeedKmh != null }
        routes[0].segmentSpeedKmh?.let { s -> s.forEach { speeds.add(it) } }
        var distance = routes[0].distance
        var time = routes[0].time
        var attributes = routes[0].attributes

        for (k in 1 until routes.size) {
            val r = routes[k]
            val join = joins[k - 1]
            // end of the previous part
            if (instructions.lastOrNull()?.sign == SIGN_FINISH) instructions.removeAt(instructions.size - 1)
            if (join == Join.VIA) {
                instructions.add(RouteInstruction("Zwischenziel erreicht", null, 0.0, 0L,
                    points.last(), SIGN_REACHED_VIA))
            }
            if (r.points.isEmpty()) continue
            val shared = points.isNotEmpty() &&
                CrossBorderRouter.distanceM(points.last(), r.points.first()) < SAME_POINT_M
            val offset = if (shared) points.size - 1 else points.size
            if (!shared && points.isNotEmpty() && speedsKnown) {
                // connecting segment between two points that are not the same: take the previous speed
                speeds.add(speeds.lastOrNull() ?: 0f)
            }
            points.addAll(if (shared) r.points.drop(1) else r.points)
            r.segmentSpeedKmh?.let { s -> if (speedsKnown) s.forEach { speeds.add(it) } }

            var next = r.instructions
            if (join == Join.BORDER && next.firstOrNull()?.sign == SIGN_CONTINUE && instructions.isNotEmpty()) {
                // "continue on ..." at the border is not a manoeuvre: the previous instruction just goes on
                val prev = instructions.removeAt(instructions.size - 1)
                val first = next.first()
                instructions.add(prev.copy(distance = prev.distance + first.distance, time = prev.time + first.time))
                next = next.drop(1)
            }
            instructions.addAll(next)
            r.speedLimits.forEach {
                speedLimits.add(it.copy(startPointIndex = it.startPointIndex + offset, endPointIndex = it.endPointIndex + offset))
            }
            distance += r.distance
            time += r.time
            attributes += r.attributes
        }
        if (speeds.size != points.size - 1) speedsKnown = false
        return Route(
            points = points,
            distance = distance,
            time = time,
            instructions = instructions,
            speedLimits = mergeAdjacent(speedLimits),
            segmentSpeedKmh = if (speedsKnown) speeds.toFloatArray() else null,
            attributes = attributes,
        )
    }

    /** Limits that continue across a join become one span. */
    private fun mergeAdjacent(list: List<com.example.campernavigator.service.SpeedLimitInfo>): List<com.example.campernavigator.service.SpeedLimitInfo> {
        val out = ArrayList<com.example.campernavigator.service.SpeedLimitInfo>()
        for (s in list) {
            val last = out.lastOrNull()
            if (last != null && last.speed == s.speed && last.estimated == s.estimated && last.endPointIndex == s.startPointIndex) {
                out[out.size - 1] = last.copy(endPointIndex = s.endPointIndex)
            } else out.add(s)
        }
        return out
    }
}
