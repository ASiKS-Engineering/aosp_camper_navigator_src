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
}
