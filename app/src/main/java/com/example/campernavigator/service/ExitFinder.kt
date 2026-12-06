package com.example.campernavigator.service

import com.graphhopper.GraphHopper
import com.graphhopper.routing.ev.BooleanEncodedValue
import com.graphhopper.routing.ev.EnumEncodedValue
import com.graphhopper.routing.ev.RoadClass
import com.graphhopper.routing.util.EdgeFilter
import com.graphhopper.util.DistanceCalcEarth
import com.graphhopper.util.EdgeIteratorState

/** What the map says about the road at the current position, for choosing between camera signs. */
data class RoadContext(
    /** GraphHopper road class ("MOTORWAY", "TRUNK", ...), null if the map pack has none. */
    val roadClass: String?,
    /** Road number of the carriageway (e.g. "A 8"), null if unknown. */
    val ref: String?,
    /** A slip road leaves the carriageway within [ExitFinder.AHEAD_M] ahead or [ExitFinder.BEHIND_M] behind. */
    val exitNearby: Boolean,
) {
    val isMotorway: Boolean get() = roadClass == "MOTORWAY" || roadClass == "TRUNK"
}

/**
 * Looks for motorway exits near a position in the GraphHopper graph.
 *
 * From the edge at the position the carriageway is followed in the driving direction (motorway carriageways are
 * one-way) up to [AHEAD_M] and against it up to [BEHIND_M]. An exit is an edge that leaves the carriageway at
 * one of its nodes and is a slip road: with `road_class_link` in the map pack that flag, otherwise a
 * motorway/trunk class edge whose road number differs from the carriageway's (slip roads mostly have none).
 * Signs are reported after the vehicle passed them, so the exit may already lie a bit behind.
 */
object ExitFinder {
    const val AHEAD_M = 600.0
    const val BEHIND_M = 200.0
    private const val MAX_STEPS = 200

    fun roadContext(hopper: GraphHopper, lat: Double, lon: Double): RoadContext? {
        val snap = hopper.locationIndex.findClosest(lat, lon, EdgeFilter.ALL_EDGES)
        if (!snap.isValid) return null
        val em = hopper.encodingManager
        val classEnc: EnumEncodedValue<RoadClass>? =
            if (em.hasEncodedValue(RoadClass.KEY)) em.getEnumEncodedValue(RoadClass.KEY, RoadClass::class.java) else null
        val linkEnc: BooleanEncodedValue? =
            if (em.hasEncodedValue(ROAD_CLASS_LINK)) em.getBooleanEncodedValue(ROAD_CLASS_LINK) else null
        val accessEnc: BooleanEncodedValue? =
            if (em.hasEncodedValue(CAR_ACCESS)) em.getBooleanEncodedValue(CAR_ACCESS) else null
        val edge = snap.closestEdge
        val roadClass = classEnc?.let { edge.get(it) }
        val ref = refOf(edge)
        val context = RoadContext(roadClass?.name, ref, exitNearby = false)
        if (!context.isMotorway || classEnc == null || accessEnc == null) return context
        if (linkEnc != null && edge.get(linkEnc)) return context // on the slip road itself

        val explorer = hopper.baseGraph.createEdgeExplorer()
        fun isMotorway(e: EdgeIteratorState) = e.get(classEnc).let { it == RoadClass.MOTORWAY || it == RoadClass.TRUNK }
        fun isSlipRoad(e: EdgeIteratorState): Boolean =
            if (linkEnc != null) e.get(linkEnc) else isMotorway(e) && refOf(e) != ref
        fun sameCarriageway(e: EdgeIteratorState): Boolean =
            isMotorway(e) && (linkEnc == null || !e.get(linkEnc)) && refOf(e) == ref

        val nodes = hopper.baseGraph.nodeAccess
        val here = snap.snappedPoint

        /**
         * Follows the carriageway from [start] (forward: along the access direction, else against it). Motorway
         * edges often run for kilometres between junctions, so the way from the position to [start] counts too
         * (straight line, good enough at this scale).
         */
        fun walk(start: Int, firstEdge: Int, forward: Boolean, limitM: Double): Boolean {
            var node = start
            var cameFrom = firstEdge
            var driven = DistanceCalcEarth.DIST_EARTH.calcDist(here.lat, here.lon, nodes.getLat(start), nodes.getLon(start))
            if (driven > limitM) return false
            repeat(MAX_STEPS) {
                var next: EdgeIteratorState? = null
                val it = explorer.setBaseNode(node)
                while (it.next()) {
                    if (it.edge == cameFrom) continue
                    // leaving the node in the driving direction (forward) or arriving at it (backward walk)
                    val out = it.get(accessEnc)
                    val into = it.getReverse(accessEnc)
                    if (out && isSlipRoad(it) && !sameCarriageway(it)) return true
                    if (next == null && sameCarriageway(it) && (if (forward) out else into)) next = it.detach(false)
                }
                val n = next ?: return false
                driven += n.distance
                if (driven > limitM) return false
                cameFrom = n.edge
                node = n.adjNode
            }
            return false
        }

        val fwd = edge.get(accessEnc)
        val bwd = edge.getReverse(accessEnc)
        // driving base -> adj if only the forward direction is open; on two-way roads look both ways
        val found = when {
            fwd && !bwd -> walk(edge.adjNode, edge.edge, true, AHEAD_M) || walk(edge.baseNode, edge.edge, false, BEHIND_M)
            bwd && !fwd -> walk(edge.baseNode, edge.edge, true, AHEAD_M) || walk(edge.adjNode, edge.edge, false, BEHIND_M)
            else -> walk(edge.adjNode, edge.edge, true, AHEAD_M) || walk(edge.baseNode, edge.edge, true, AHEAD_M)
        }
        return context.copy(exitNearby = found)
    }

    private fun refOf(e: EdgeIteratorState): String? =
        (e.getValue(STREET_REF) as? String)?.takeIf { it.isNotBlank() }

    private const val ROAD_CLASS_LINK = "road_class_link"
    private const val CAR_ACCESS = "car_access"
    private const val STREET_REF = "street_ref"
}
