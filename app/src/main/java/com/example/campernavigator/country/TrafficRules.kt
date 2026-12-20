package com.example.campernavigator.country

import org.json.JSONObject

/**
 * Traffic rules of a country (rules/<CC>.json of the country pack, schemaVersion 1, written by the suite).
 * Vehicle classes: car = car/motorhome up to 3.5 t, heavy = motorhome over 3.5 t, trailer = with trailer.
 */
class TrafficRules(
    val country: String,
    val name: String,
    val dataAsOf: String,
    val reviewed: Boolean,
    val emergencyNumber: String,
    val sources: List<Source>,
    val speedLimits: List<SpeedRow>,
    val notices: List<Notice>,
) {
    class Source(val title: String, val url: String)

    class SpeedRow(
        val vehicle: String,
        val label: String,
        val urban: Int?,
        val rural: Int?,
        val expressway: Int?,
        val motorway: Int?,
        val note: String,
    ) {
        /** "Ort 50 · Land 100 · Schnellstraße 100 · Autobahn 130" */
        fun summary(): String = listOfNotNull(
            urban?.let { "Ort $it" }, rural?.let { "Land $it" },
            expressway?.let { "Schnellstraße $it" }, motorway?.let { "Autobahn $it" }
        ).joinToString(" · ")
    }

    class Notice(
        val id: String,
        val category: String,
        val vehicles: Set<String>,
        val priority: Int,
        val title: String,
        val text: String,
        val sources: List<Int>,
        val uncertain: String,
    )

    /** Notices for the vehicle, most important first. */
    fun noticesFor(vehicle: Set<String>): List<Notice> =
        notices.filter { n -> n.vehicles.isEmpty() || n.vehicles.any { it in vehicle } }.sortedBy { it.priority }

    /** The notices to show at the border (priority 1). */
    fun borderNotices(vehicle: Set<String>): List<Notice> = noticesFor(vehicle).filter { it.priority <= 1 }

    /** Speed limits for the vehicle: with several classes (heavy + trailer) the lower limit of each road type. */
    fun speedFor(vehicle: Set<String>): SpeedRow? {
        val rows = speedLimits.filter { it.vehicle in vehicle }.ifEmpty { return speedLimits.firstOrNull { it.vehicle == CAR } }
        if (rows.size == 1) return rows[0]
        fun low(f: (SpeedRow) -> Int?) = rows.mapNotNull(f).minOrNull()
        return SpeedRow(rows.joinToString("+") { it.vehicle }, rows.joinToString(" / ") { it.label },
            low { it.urban }, low { it.rural }, low { it.expressway }, low { it.motorway },
            rows.map { it.note }.filter { it.isNotBlank() }.joinToString(" "))
    }

    companion object {
        const val CAR = "car"
        const val HEAVY = "heavy"
        const val TRAILER = "trailer"

        /** Vehicle classes of the rules for a vehicle of [weightT] tonnes, with or without trailer. */
        fun vehicleClasses(weightT: Double, hasTrailer: Boolean): Set<String> =
            setOfNotNull(if (weightT > 3.5) HEAVY else CAR, if (hasTrailer) TRAILER else null)

        fun parse(json: String): TrafficRules {
            val o = JSONObject(json)
            fun ints(a: org.json.JSONArray?): List<Int> = a?.let { (0 until it.length()).map { i -> it.getInt(i) } } ?: emptyList()
            fun strings(a: org.json.JSONArray?): Set<String> = a?.let { (0 until it.length()).map { i -> it.getString(i) }.toSet() } ?: emptySet()
            fun speed(r: JSONObject, k: String): Int? = if (r.isNull(k)) null else r.optInt(k).takeIf { it > 0 }
            return TrafficRules(
                country = o.getString("country").uppercase(),
                name = o.optString("name", o.getString("country")),
                dataAsOf = o.optString("dataAsOf", ""),
                reviewed = o.optBoolean("reviewed", false),
                emergencyNumber = o.optString("emergencyNumber", "112"),
                sources = o.optJSONArray("sources")?.let { a ->
                    (0 until a.length()).map { val s = a.getJSONObject(it); Source(s.optString("title"), s.optString("url")) }
                } ?: emptyList(),
                speedLimits = o.optJSONArray("speedLimits")?.let { a ->
                    (0 until a.length()).map {
                        val r = a.getJSONObject(it)
                        SpeedRow(r.getString("vehicle"), r.optString("label"), speed(r, "urban"), speed(r, "rural"),
                            speed(r, "expressway"), speed(r, "motorway"), r.optString("note", ""))
                    }
                } ?: emptyList(),
                notices = o.optJSONArray("notices")?.let { a ->
                    (0 until a.length()).map {
                        val n = a.getJSONObject(it)
                        Notice(n.optString("id"), n.optString("category"), strings(n.optJSONArray("vehicles")),
                            n.optInt("priority", 2), n.optString("title"), n.optString("text"),
                            ints(n.optJSONArray("sources")), n.optString("uncertain", ""))
                    }
                } ?: emptyList(),
            )
        }
    }
}
