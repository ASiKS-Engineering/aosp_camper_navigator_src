package com.example.campernavigator.country

import org.json.JSONArray
import org.json.JSONObject

/**
 * Area of a country pack (config/core.geojson or config/buffer.geojson): a MultiPolygon with holes.
 * Point tests are even-odd per polygon (outer ring minus its holes) after a bounding box check.
 */
class GeoArea private constructor(private val polygons: List<Polygon>) {

    /** One ring as flat arrays, closed or not (the test does not need the closing point). */
    private class Ring(val lon: DoubleArray, val lat: DoubleArray) {
        fun contains(qLat: Double, qLon: Double): Boolean {
            var inside = false
            var j = lon.size - 1
            for (i in lon.indices) {
                if ((lat[i] > qLat) != (lat[j] > qLat) &&
                    qLon < (lon[j] - lon[i]) * (qLat - lat[i]) / (lat[j] - lat[i]) + lon[i]
                ) inside = !inside
                j = i
            }
            return inside
        }
    }

    private class Polygon(val outer: Ring, val holes: List<Ring>) {
        val minLat = outer.lat.min()
        val maxLat = outer.lat.max()
        val minLon = outer.lon.min()
        val maxLon = outer.lon.max()

        fun contains(lat: Double, lon: Double): Boolean {
            if (lat < minLat || lat > maxLat || lon < minLon || lon > maxLon) return false
            if (!outer.contains(lat, lon)) return false
            return holes.none { it.contains(lat, lon) }
        }
    }

    val minLat: Double = polygons.minOfOrNull { it.minLat } ?: 0.0
    val maxLat: Double = polygons.maxOfOrNull { it.maxLat } ?: 0.0
    val minLon: Double = polygons.minOfOrNull { it.minLon } ?: 0.0
    val maxLon: Double = polygons.maxOfOrNull { it.maxLon } ?: 0.0
    val isEmpty: Boolean get() = polygons.isEmpty()

    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < minLat || lat > maxLat || lon < minLon || lon > maxLon) return false
        return polygons.any { it.contains(lat, lon) }
    }

    companion object {
        val EMPTY = GeoArea(emptyList())

        /** Feature, FeatureCollection, MultiPolygon or Polygon. */
        fun parse(json: String): GeoArea {
            val polygons = mutableListOf<Polygon>()
            collect(JSONObject(json), polygons)
            return GeoArea(polygons)
        }

        private fun collect(obj: JSONObject, out: MutableList<Polygon>) {
            when (obj.optString("type")) {
                "FeatureCollection" -> obj.optJSONArray("features")?.let { fs ->
                    for (i in 0 until fs.length()) collect(fs.getJSONObject(i), out)
                }
                "Feature" -> obj.optJSONObject("geometry")?.let { collect(it, out) }
                "MultiPolygon" -> obj.getJSONArray("coordinates").let { ps ->
                    for (i in 0 until ps.length()) polygon(ps.getJSONArray(i))?.let(out::add)
                }
                "Polygon" -> polygon(obj.getJSONArray("coordinates"))?.let(out::add)
            }
        }

        private fun polygon(rings: JSONArray): Polygon? {
            if (rings.length() == 0) return null
            val parsed = (0 until rings.length()).mapNotNull { ring(rings.getJSONArray(it)) }
            if (parsed.isEmpty()) return null
            return Polygon(parsed.first(), parsed.drop(1))
        }

        private fun ring(points: JSONArray): Ring? {
            if (points.length() < 3) return null
            val lon = DoubleArray(points.length())
            val lat = DoubleArray(points.length())
            for (i in 0 until points.length()) {
                val p = points.getJSONArray(i)
                lon[i] = p.getDouble(0)
                lat[i] = p.getDouble(1)
            }
            return Ring(lon, lat)
        }
    }
}
