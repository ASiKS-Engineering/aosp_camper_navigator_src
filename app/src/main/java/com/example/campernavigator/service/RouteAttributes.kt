package com.example.campernavigator.service

import org.maplibre.android.geometry.LatLng

/**
 * What a route drives on, in kilometres: per road number (ref, "A 9") and street name, on toll roads, ferries,
 * unpaved roads and motorways. Collected from the route's path details; describes the route in the choice of
 * alternatives ([RouteLabels]).
 */
data class RouteAttributes(
    val refKm: Map<String, Double> = emptyMap(),
    val nameKm: Map<String, Double> = emptyMap(),
    /** Kilometres with toll for all vehicles (toll=ALL) per country code ("" while the country is not known yet). */
    val tollKm: Map<String, Double> = emptyMap(),
    /** Kilometres with toll for heavy goods vehicles only (toll=HGV), per country like [tollKm]. */
    val hgvTollKm: Map<String, Double> = emptyMap(),
    val ferryKm: Double = 0.0,
    val unpavedKm: Double = 0.0,
    val motorwayKm: Double = 0.0,
) {
    /**
     * Road numbers keyed "CC:ref": the A1 in Austria is not the A1 in Croatia ([RouteLabels] shows the ref only).
     * The toll kilometres get the country too: what they cost depends on it ([TollSystems]).
     */
    fun withCountry(country: String) = copy(
        refKm = refKm.mapKeys { "$country:${it.key}" },
        tollKm = tollKm.mapKeys { if (it.key.isEmpty()) country else it.key },
        hgvTollKm = hgvTollKm.mapKeys { if (it.key.isEmpty()) country else it.key },
    )

    operator fun plus(o: RouteAttributes) = RouteAttributes(
        refKm = sum(refKm, o.refKm), nameKm = sum(nameKm, o.nameKm),
        tollKm = sum(tollKm, o.tollKm), hgvTollKm = sum(hgvTollKm, o.hgvTollKm),
        ferryKm = ferryKm + o.ferryKm, unpavedKm = unpavedKm + o.unpavedKm, motorwayKm = motorwayKm + o.motorwayKm,
    )

    companion object {
        /** Path details the attributes come from (requested if the graph has them). */
        val DETAILS = listOf("street_ref", "street_name", "toll", "road_environment", "surface", "road_class")

        private val UNPAVED = setOf("unpaved", "compacted", "fine_gravel", "gravel", "ground", "dirt", "grass", "sand")

        private fun perCountry(km: Double): Map<String, Double> = if (km > 0) mapOf("" to km) else emptyMap()

        private fun sum(a: Map<String, Double>, b: Map<String, Double>): Map<String, Double> =
            if (b.isEmpty()) a else if (a.isEmpty()) b else HashMap(a).also { m -> b.forEach { (k, v) -> m[k] = (m[k] ?: 0.0) + v } }

        /** A detail: value over the segments points[first] .. points[last]. */
        class Span(val first: Int, val last: Int, val value: Any?)

        /** Attributes from the detail spans per detail name over [points]. */
        fun from(points: List<LatLng>, details: Map<String, List<Span>>): RouteAttributes {
            // cumulative distance, so a span's length is a difference
            val at = DoubleArray(points.size)
            for (i in 1 until points.size) at[i] = at[i - 1] + com.example.campernavigator.country.CrossBorderRouter.distanceM(points[i - 1], points[i])
            fun km(s: Span) = if (s.first in points.indices && s.last in points.indices && s.last > s.first) (at[s.last] - at[s.first]) / 1000 else 0.0
            fun text(v: Any?) = (v as? String)?.trim()?.takeIf { it.isNotEmpty() }
            fun enum(v: Any?) = v?.toString()?.lowercase()
            fun perValue(name: String, split: Boolean): Map<String, Double> {
                val out = HashMap<String, Double>()
                for (s in details[name].orEmpty()) {
                    val v = text(s.value) ?: continue
                    val k = km(s)
                    // "A 8;E 52": each number drives the stretch
                    for (part in if (split) v.split(';').map { it.trim() }.filter { it.isNotEmpty() } else listOf(v)) out[part] = (out[part] ?: 0.0) + k
                }
                return out
            }
            fun kmWhere(name: String, test: (String) -> Boolean) =
                details[name].orEmpty().filter { s -> enum(s.value)?.let(test) == true }.sumOf { km(it) }
            return RouteAttributes(
                refKm = perValue("street_ref", split = true),
                nameKm = perValue("street_name", split = false),
                tollKm = perCountry(kmWhere("toll") { it == "all" }),
                hgvTollKm = perCountry(kmWhere("toll") { it == "hgv" }),
                ferryKm = kmWhere("road_environment") { it == "ferry" },
                unpavedKm = kmWhere("surface") { it in UNPAVED },
                motorwayKm = kmWhere("road_class") { it == "motorway" },
            )
        }
    }
}
