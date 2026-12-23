package com.example.campernavigator.country

import org.maplibre.android.geometry.LatLng

/** How much two routes share, from their geometry (segments between the same points, in either direction). */
object RouteOverlap {
    /** Length per segment of a route, and the total. */
    class Segments(val lengthM: Map<Long, Double>, val totalM: Double)

    private fun key(p: LatLng): Long = Math.round(p.latitude * 1e5) * 1_000_000_000L + Math.round(p.longitude * 1e5)
    private fun segmentKey(a: LatLng, b: LatLng): Long {
        val ka = key(a)
        val kb = key(b)
        return if (ka < kb) ka * 31 + kb else kb * 31 + ka
    }

    fun segments(points: List<LatLng>): Segments {
        val out = HashMap<Long, Double>()
        var total = 0.0
        for (i in 1 until points.size) {
            val d = CrossBorderRouter.distanceM(points[i - 1], points[i])
            if (d <= 0.0) continue
            out[segmentKey(points[i - 1], points[i])] = d
            total += d
        }
        return Segments(out, total)
    }

    /** Share of [a]'s length on segments [b] also uses (0..1). */
    fun share(a: Segments, b: Segments): Double {
        if (a.totalM <= 0.0) return 1.0
        var common = 0.0
        for ((k, d) in a.lengthM) if (k in b.lengthM) common += d
        return common / a.totalM
    }

    /** Length of the segments a route drives more than once (a spur out and back). */
    fun repeatedM(points: List<LatLng>): Double {
        val seen = HashSet<Long>()
        var repeated = 0.0
        for (i in 1 until points.size) {
            val d = CrossBorderRouter.distanceM(points[i - 1], points[i])
            if (d > 0.0 && !seen.add(segmentKey(points[i - 1], points[i]))) repeated += d
        }
        return repeated
    }

    /**
     * Where [next] leaves [prev] when it starts by driving back along [prev]'s end (a spur out to the join and
     * back): the point the two have in common farthest along [next], and its index in [prev] and in [next].
     * Gaps up to [maxGapM] (the two graphs' geometry may differ by a vertex) do not end the common stretch. Null if
     * the stretch driven twice is shorter than [minM].
     */
    fun spur(prev: List<LatLng>, next: List<LatLng>, minM: Double = 30.0, maxGapM: Double = 300.0): Triple<LatLng, Int, Int>? {
        if (prev.size < 2 || next.size < 2) return null
        // prev's end, back to a few kilometres before the join
        val tail = HashMap<Long, Int>()
        var back = 0.0
        var i = prev.size - 1
        while (i >= 0 && back <= MAX_SPUR_SEARCH_M) {
            tail.putIfAbsent(key(prev[i]), i)
            if (i > 0) back += CrossBorderRouter.distanceM(prev[i - 1], prev[i])
            i--
        }
        var bestJ = -1
        var gap = 0.0
        var along = 0.0
        var alongAtBest = 0.0
        for (j in 1 until next.size) {
            val d = CrossBorderRouter.distanceM(next[j - 1], next[j])
            along += d
            if (key(next[j]) in tail) { bestJ = j; gap = 0.0; alongAtBest = along } else {
                gap += d
                if (gap > maxGapM) break
            }
        }
        if (bestJ < 1 || alongAtBest < minM) return null
        val pi = tail.getValue(key(next[bestJ]))
        if (pi <= 0 || bestJ >= next.size - 1) return null   // the whole leg would go: leave it
        return Triple(next[bestJ], pi, bestJ)
    }

    /** How far back from a join [spur] looks for the common stretch. */
    private const val MAX_SPUR_SEARCH_M = 20_000.0
}
