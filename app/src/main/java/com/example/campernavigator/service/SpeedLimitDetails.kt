package com.example.campernavigator.service

/** A path detail of GraphHopper: points [first] to [last] of the route (segments first until last) have [value]. */
data class DetailSpan<T>(val first: Int, val last: Int, val value: T)

/**
 * Joins the `max_speed` and `max_speed_estimated` path details into runs of equal limit and origin, so an
 * estimated 50 followed by a signposted 50 are two entries. Speeds outside (0, 200) km/h (unknown, or
 * "none" on motorways) produce no entry. [segmentCount] is the number of route segments (points - 1).
 */
fun mergeSpeedLimitDetails(
    segmentCount: Int,
    speeds: List<DetailSpan<Double?>>,
    estimated: List<DetailSpan<Boolean>>,
): List<SpeedLimitInfo> {
    if (segmentCount <= 0) return emptyList()
    val speed = IntArray(segmentCount) // 0: no limit known
    val isEstimated = BooleanArray(segmentCount)
    for (d in speeds) {
        val s = d.value?.takeIf { it > 0 && it < 200 }?.toInt() ?: 0
        for (i in d.first.coerceAtLeast(0) until minOf(d.last, segmentCount)) speed[i] = s
    }
    for (d in estimated) {
        for (i in d.first.coerceAtLeast(0) until minOf(d.last, segmentCount)) isEstimated[i] = d.value
    }
    val out = mutableListOf<SpeedLimitInfo>()
    var i = 0
    while (i < segmentCount) {
        var j = i + 1
        while (j < segmentCount && speed[j] == speed[i] && isEstimated[j] == isEstimated[i]) j++
        if (speed[i] > 0) out += SpeedLimitInfo(speed[i], i, j, isEstimated[i])
        i = j
    }
    return out
}
