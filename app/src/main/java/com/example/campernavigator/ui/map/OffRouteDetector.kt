package com.example.campernavigator.ui.map

/**
 * Decides when the vehicle has left the route: the position (snapped to a road) lies more than [thresholdM] beside
 * the route for [updates] position updates in a row. After a reroute the next one waits [cooldownMs], so a new route
 * that is still being joined does not trigger another one at once. A vehicle that has not moved [minMoveM] since the
 * start or the last reroute is never rerouted: a start beside the road (car park, pedestrian zone) keeps its route
 * instead of getting the same one again every few seconds.
 */
class OffRouteDetector(
    private val thresholdM: Double = OFF_ROUTE_M,
    private val updates: Int = OFF_ROUTE_UPDATES,
    private val cooldownMs: Long = REROUTE_COOLDOWN_MS,
    private val minMoveM: Double = MIN_MOVE_M,
) {
    private var count = 0
    private var lastRerouteMs = Long.MIN_VALUE / 2

    /**
     * One position [distanceM] beside the route at [nowMs], [movedM] away from where the guidance started or the last
     * reroute was made; true if a reroute is due now (it counts as started).
     */
    fun update(distanceM: Double, movedM: Double, nowMs: Long): Boolean {
        if (distanceM <= thresholdM) {
            count = 0
            return false
        }
        count++
        if (count < updates || nowMs - lastRerouteMs < cooldownMs || movedM < minMoveM) return false
        count = 0
        lastRerouteMs = nowMs
        return true
    }

    /** New guidance: nothing counted, no cooldown. */
    fun reset() {
        count = 0
        lastRerouteMs = Long.MIN_VALUE / 2
    }

    companion object {
        /** The snapped position is on the route's road within a few metres; a parallel road is further away. */
        const val OFF_ROUTE_M = 40.0
        const val OFF_ROUTE_UPDATES = 3
        const val REROUTE_COOLDOWN_MS = 10_000L
        const val MIN_MOVE_M = 50.0
    }
}
