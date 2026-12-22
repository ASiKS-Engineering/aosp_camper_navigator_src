package com.example.campernavigator.service

import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.EdgeIteratorState
import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * [base] with penalised edges: each of the [layers] that contains an edge multiplies its weight by [factor] (> 1).
 * Routing again with the edges of the best route penalised yields an alternative that differs where a detour costs
 * little; a second layer (the first alternative) pushes the next one away from both. Penalising only raises weights,
 * so landmark bounds of [base] stay valid. Travel times stay those of [base].
 */
class PenaltyWeighting(private val base: Weighting, private val layers: List<BitSet>, private val factor: Double) : Weighting by base {
    override fun calcEdgeWeight(edgeState: EdgeIteratorState, reverse: Boolean): Double {
        var w = base.calcEdgeWeight(edgeState, reverse)
        val e = edgeState.edge
        for (layer in layers) if (layer.get(e)) w *= factor
        return w
    }
}

/** Penalised edge sets for requests: the request names its set with the hint [HINT] (see [PackRouting.createHopper]). */
object AltPenalties {
    const val HINT = "alt_penalty_id"
    const val FACTOR_HINT = "alt_penalty_factor"
    private val sets = ConcurrentHashMap<Int, List<BitSet>>()
    private val ids = AtomicInteger()

    fun register(layers: List<BitSet>): Int = ids.incrementAndGet().also { sets[it] = layers }
    fun get(id: Int): List<BitSet>? = sets[id]
    fun release(id: Int) { sets.remove(id) }
}
