package com.example.campernavigator.service

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A property of a route shown in the choice of routes. */
data class RouteFeature(val kind: Kind, val text: String) {
    enum class Kind { TOLL, VIGNETTE, FERRY, UNPAVED, MOTORWAY, COUNTRIES }
}

/** One route in the choice before the start: the recommended one or an alternative, described against the others. */
data class RouteChoice(
    val route: Route,
    val recommended: Boolean,
    /** Road that sets the route apart from the others ("A 8"); null if none stands out. */
    val via: String?,
    /** Time and distance against the recommended route (0 for it). */
    val deltaTimeMs: Long,
    val deltaDistanceM: Double,
    val features: List<RouteFeature>,
) {
    /** "Empfohlen", else "Über A 8" (or "Alternative"). */
    val title: String get() = if (recommended) "Empfohlen" else via?.let { "Über $it" } ?: "Alternative"
    /** "über A 8" for the recommended route, else the difference: "+12 min · +8 km". */
    val subtitle: String get() = if (recommended) via?.let { "über $it" }.orEmpty()
        else "${RouteLabels.formatDeltaTime(deltaTimeMs)} · ${RouteLabels.formatDeltaKm(deltaDistanceM)}"
}

/** Labels for a route and its alternatives (BMW-style list: "Empfohlen", "Über B 15", +min, km, features). */
object RouteLabels {
    /** A road must set a route apart by at least this much ... */
    const val MIN_VIA_KM = 2.0
    /** ... and this share of the route's length. */
    const val MIN_VIA_SHARE = 0.03
    const val MIN_FEATURE_KM = 0.5

    /** [weightT]: the vehicle's weight without trailer, which decides what the toll roads cost ([TollSystems]). */
    fun describe(best: Route, alternatives: List<Route>, weightT: Double = TollSystems.HEAVY_T): List<RouteChoice> {
        val routes = listOf(best) + alternatives
        val used = HashSet<String>()
        return routes.mapIndexed { i, r ->
            // the recommended route by its main road, the alternatives by what sets them apart
            val others = if (i == 0) emptyList() else routes.filterIndexed { j, _ -> j != i }.map { it.attributes }
            val via = viaCandidates(r.attributes, others, r.distance / 1000).map(::display).firstOrNull { used.add(it) }
            RouteChoice(r, i == 0, via, r.time - best.time, r.distance - best.distance, features(r, weightT))
        }
    }

    /** A road number without the country key of [RouteAttributes.withCountry]. */
    private fun display(key: String) = if (key.length > 3 && key[2] == ':' && key[0].isUpperCase() && key[1].isUpperCase()) key.substring(3) else key

    /** Roads [a] drives clearly more of than any of [others], most first: road numbers, else street names. */
    fun viaCandidates(a: RouteAttributes, others: List<RouteAttributes>, totalKm: Double): List<String> {
        val minKm = maxOf(MIN_VIA_KM, MIN_VIA_SHARE * totalKm)
        for (sel in listOf(RouteAttributes::refKm, RouteAttributes::nameKm)) {
            val own = sel(a)
            val c = own.entries.map { e -> e.key to e.value - (others.maxOfOrNull { sel(it)[e.key] ?: 0.0 } ?: 0.0) }
                .filter { it.second >= minKm }.sortedByDescending { it.second }.map { it.first }
            if (c.isNotEmpty()) return c
        }
        return emptyList()
    }

    /**
     * "Maut 120 km" (paid by distance), "Vignette AT, SI" (up to 3.5 t), ferry, unpaved, motorway share, countries.
     * [weightT] as in [describe].
     */
    fun features(r: Route, weightT: Double = TollSystems.HEAVY_T): List<RouteFeature> {
        val a = r.attributes
        val out = ArrayList<RouteFeature>()
        val countries = countries(r)
        val toll = TollSystems.summarize(a, weightT, countries, MIN_FEATURE_KM)
        if (toll.distanceKm >= MIN_FEATURE_KM) out.add(RouteFeature(RouteFeature.Kind.TOLL, "Maut ${km(toll.distanceKm)}"))
        if (toll.vignettes.isNotEmpty()) out.add(RouteFeature(RouteFeature.Kind.VIGNETTE, "Vignette ${toll.vignettes.joinToString(", ")}"))
        if (a.ferryKm > 0) out.add(RouteFeature(RouteFeature.Kind.FERRY, "Fähre"))
        if (a.unpavedKm >= MIN_FEATURE_KM) out.add(RouteFeature(RouteFeature.Kind.UNPAVED, "Unbefestigt ${km(a.unpavedKm)}"))
        if (r.distance > 0 && a.motorwayKm >= MIN_FEATURE_KM) {
            out.add(RouteFeature(RouteFeature.Kind.MOTORWAY, "Autobahn ${(100 * a.motorwayKm * 1000 / r.distance).roundToInt().coerceIn(1, 100)} %"))
        }
        countries.takeIf { it.size > 1 }?.let { out.add(RouteFeature(RouteFeature.Kind.COUNTRIES, it.joinToString(" → "))) }
        return out
    }

    /** Countries in the order the route first enters them (a road along the border may cross it back and forth). */
    fun countries(r: Route): List<String> {
        val out = LinkedHashSet<String>()
        r.borderCrossings.firstOrNull()?.from?.let { out.add(it) }
        for (c in r.borderCrossings) out.add(c.to)
        return out.toList()
    }

    private fun km(v: Double) = if (v < 10) String.format(Locale.GERMANY, "%.1f km", v) else "${v.roundToInt()} km"

    /** "4 h 05 min", "35 min". */
    fun formatDuration(ms: Long): String {
        val min = (ms / 60_000.0).roundToLong()
        return if (min >= 60) String.format(Locale.ROOT, "%d h %02d min", min / 60, min % 60) else "$min min"
    }

    /** "+12 min", "−3 min", "gleich schnell", "+1 h 05 min". */
    fun formatDeltaTime(ms: Long): String {
        val min = (ms / 60_000.0).roundToLong()
        if (min == 0L) return "gleich schnell"
        return (if (min > 0) "+" else "−") + formatDuration(abs(min) * 60_000)
    }

    /** "+8 km", "−3 km", "±0 km". */
    fun formatDeltaKm(m: Double): String {
        val km = (m / 1000).roundToInt()
        return when { km > 0 -> "+$km km"; km < 0 -> "−${-km} km"; else -> "±0 km" }
    }
}

/** The choice of routes before the start as the screen keeps it: the routes and the selected one. */
data class RouteChoiceState(val choices: List<RouteChoice>, val selected: Int) {
    val selectedRoute: Route? get() = choices.getOrNull(selected)?.route

    /**
     * The choice with the alternatives found so far for [best]; the selected route stays selected if it is still
     * among them, else the recommended one is. Null if this choice is not the one for [best] (a newer route replaced it).
     */
    fun withAlternatives(best: Route, alternatives: List<Route>, weightT: Double = TollSystems.HEAVY_T): RouteChoiceState? {
        if (choices.firstOrNull()?.route !== best) return null
        val next = RouteLabels.describe(best, alternatives, weightT)
        val index = next.indexOfFirst { it.route === selectedRoute }.coerceAtLeast(0)
        return RouteChoiceState(next, index)
    }

    /** Route [index] selected; null if there is no such route or it is selected already. */
    fun select(index: Int): RouteChoiceState? =
        if (index !in choices.indices || index == selected) null else copy(selected = index)

    companion object {
        /** A new route alone (alternatives still to come). */
        fun of(best: Route, weightT: Double = TollSystems.HEAVY_T) = RouteChoiceState(RouteLabels.describe(best, emptyList(), weightT), 0)
    }
}
