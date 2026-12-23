package com.example.campernavigator.service

/**
 * What the toll roads of a route cost a motorhome, by country and weight class. The graph only says who pays
 * (toll=ALL: everyone, toll=HGV: heavy goods vehicles; GraphHopper's country rules fill in motorways); how is
 * country law:
 * - Up to 3.5 t a vignette (a fixed fee for a period) covers the toll roads in [VIGNETTE_UP_TO_3_5_T]; elsewhere
 *   toll=ALL is paid by distance (toll booths in HR and IT).
 * - Over 3.5 t the vignette countries charge by distance as well (AT GO-Box, SI DarsGo), and toll=HGV roads are
 *   tolled too, except in [HGV_TOLL_EXEMPTS_MOTORHOMES]: the German Lkw-Maut (motorways and federal roads, from
 *   3.5 t) does not apply to vehicles registered as motorhomes.
 * The country rules in the packs (rules/<CC>.json) explain the systems at the border; this decides the labels.
 */
object TollSystems {
    val VIGNETTE_UP_TO_3_5_T = setOf("AT", "SI", "CH", "CZ", "SK", "HU", "RO", "BG")
    val HGV_TOLL_EXEMPTS_MOTORHOMES = setOf("DE")
    const val HEAVY_T = 3.5

    data class Summary(
        /** Kilometres paid by distance. */
        val distanceKm: Double,
        /** Countries whose toll roads on the route need a vignette, in the route's order if [order] gave one. */
        val vignettes: List<String>,
    )

    fun isHeavy(weightT: Double) = weightT > HEAVY_T

    /** The toll of attributes [a] for a vehicle of [weightT] tonnes; [order] sorts the vignette countries. */
    fun summarize(a: RouteAttributes, weightT: Double, order: List<String> = emptyList(), minKm: Double = 0.5): Summary {
        val heavy = isHeavy(weightT)
        var distance = 0.0
        val vignettes = ArrayList<String>()
        for ((cc, km) in a.tollKm) {
            if (!heavy && cc in VIGNETTE_UP_TO_3_5_T) { if (km >= minKm) vignettes.add(cc) } else distance += km
        }
        if (heavy) for ((cc, km) in a.hgvTollKm) if (cc !in HGV_TOLL_EXEMPTS_MOTORHOMES) distance += km
        vignettes.sortBy { cc -> order.indexOf(cc).let { if (it < 0) Int.MAX_VALUE else it } }
        return Summary(distance, vignettes)
    }
}
