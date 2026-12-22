package com.example.campernavigator.service

import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.EdgeIteratorState
import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * [base] with the weight of the edges in [edges] multiplied by [factor] (> 1): routing again with the edges of the
 * best route penalised yields an alternative that differs where a detour costs little. Penalising only raises
 * weights, so landmark bounds of [base] stay valid.
 */
class PenaltyWeighting(private val base: Weighting, private val edges: BitSet, private val factor: Double) : Weighting by base {
    override fun calcEdgeWeight(edgeState: EdgeIteratorState, reverse: Boolean): Double {
        val w = base.calcEdgeWeight(edgeState, reverse)
        return if (edges.get(edgeState.edge)) w * factor else w
    }
}

/** Penalised edge sets for requests: the request names its set with the hint [HINT] (see [PackRouting.createHopper]). */
object AltPenalties {
    const val HINT = "alt_penalty_id"
    const val FACTOR_HINT = "alt_penalty_factor"
    private val sets = ConcurrentHashMap<Int, BitSet>()
    private val ids = AtomicInteger()

    fun register(edges: BitSet): Int = ids.incrementAndGet().also { sets[it] = edges }
    fun get(id: Int): BitSet? = sets[id]
    fun release(id: Int) { sets.remove(id) }
}
