package com.example.campernavigator.country

import org.json.JSONArray
import org.json.JSONObject

/**
 * config/borders.json of a country pack (written by the suite's BorderTool).
 *
 * Clusters group the graph nodes where roads of this country meet a neighbour (within ~500 m). Major clusters
 * (motorway/trunk/primary) have a [Cluster.transit] index into the transit matrix: routes through this country between
 * its major crossings, computed with the pack's base model, so they are lower bounds for every vehicle model.
 */
class BorderData(
    val country: String,
    val neighbours: List<String>,
    val clusters: List<Cluster>,
    /** All crossing nodes, for matching a cluster of the neighbour's pack to this one. */
    val crossings: List<Crossing>,
    /** transitWeight[i][j]: weight from major cluster i to j (matrix index = [Cluster.transit]); NaN = no route. */
    val transitWeight: Array<DoubleArray>,
    val transitTimeMs: Array<LongArray>,
    val transitDistanceM: Array<DoubleArray>,
) {
    class Cluster(
        val id: Int,
        val neighbour: String,
        val rank: Int,
        val roadClass: String,
        val node: Int,
        val nodeLat: Double,
        val nodeLon: Double,
        val transit: Int?,
    )

    class Crossing(val cluster: Int, val neighbour: String, val lat: Double, val lon: Double, val rank: Int, val node: Int)

    private val byKey: Map<Long, List<Crossing>> by lazy { crossings.groupBy { key(it.lat, it.lon) } }

    /** Crossing node of this pack at exactly this coordinate towards [neighbour], if any. */
    fun crossingAt(lat: Double, lon: Double, neighbour: String): Crossing? =
        byKey[key(lat, lon)]?.firstOrNull { it.neighbour == neighbour }

    companion object {
        /** OSM nodes have the same coordinate in both packs (1e-7 degrees); 1e-6 absorbs rounding of the JSON text. */
        fun key(lat: Double, lon: Double): Long =
            Math.round((lat + 90.0) * 1e6) * 1_000_000_000L + Math.round((lon + 180.0) * 1e6)

        fun parse(json: String): BorderData {
            val o = JSONObject(json)
            val clusters = o.getJSONArray("clusters").let { a ->
                (0 until a.length()).map { i ->
                    val c = a.getJSONObject(i)
                    Cluster(
                        id = c.getInt("id"),
                        neighbour = c.getString("neighbour"),
                        rank = c.optInt("rank", 5),
                        roadClass = c.optString("roadClass", ""),
                        node = c.getInt("node"),
                        nodeLat = c.getDouble("nodeLat"),
                        nodeLon = c.getDouble("nodeLon"),
                        transit = if (c.isNull("transit")) null else c.getInt("transit"),
                    )
                }
            }
            val crossings = o.optJSONArray("crossings")?.let { a ->
                (0 until a.length()).map { i ->
                    val c = a.getJSONObject(i)
                    Crossing(c.getInt("cluster"), c.getString("neighbour"), c.getDouble("lat"), c.getDouble("lon"),
                        c.optInt("rank", 5), c.getInt("node"))
                }
            } ?: emptyList()
            val t = o.optJSONObject("transit")
            val n = t?.optJSONArray("clusters")?.length() ?: 0
            return BorderData(
                country = o.getString("country"),
                neighbours = o.optJSONArray("neighbours")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                clusters = clusters,
                crossings = crossings,
                transitWeight = doubles(t?.optJSONArray("weight"), n),
                transitTimeMs = longs(t?.optJSONArray("timeMs"), n),
                transitDistanceM = doubles(t?.optJSONArray("distanceM"), n),
            )
        }

        private fun doubles(rows: JSONArray?, n: Int): Array<DoubleArray> = Array(n) { i ->
            val row = rows?.optJSONArray(i)
            DoubleArray(n) { j -> if (row == null || row.isNull(j)) Double.NaN else row.optDouble(j, Double.NaN) }
        }

        private fun longs(rows: JSONArray?, n: Int): Array<LongArray> = Array(n) { i ->
            val row = rows?.optJSONArray(i)
            LongArray(n) { j -> if (row == null || row.isNull(j)) 0L else row.optLong(j, 0L) }
        }
    }
}
