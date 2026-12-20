package com.example.campernavigator.country

import com.example.campernavigator.service.Route
import com.example.campernavigator.service.RouteInstruction
import com.example.campernavigator.service.SpeedLimitInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.android.geometry.LatLng
import java.io.File
import java.nio.file.Files

class CountryPacksTest {

    // ---- GeoArea ---------------------------------------------------------------------------------

    @Test
    fun areaWithHole() {
        val area = GeoArea.parse("""{"type":"Feature","geometry":{"type":"MultiPolygon","coordinates":[
            [[[0,0],[10,0],[10,10],[0,10],[0,0]],[[4,4],[6,4],[6,6],[4,6],[4,4]]],
            [[[20,20],[21,20],[21,21],[20,20]]]]}}""")
        assertTrue(area.contains(1.0, 1.0))
        assertFalse("hole", area.contains(5.0, 5.0))
        assertFalse("outside", area.contains(15.0, 15.0))
        assertTrue("second polygon", area.contains(20.2, 20.8))
        assertEquals(0.0, area.minLat, 0.0)
        assertEquals(21.0, area.maxLon, 0.0)
    }

    // ---- borders.json + overlay ------------------------------------------------------------------

    /**
     * DE —(g1 47.6,13.0)— AT —(g2 46.6,13.6)— IT, and a second DE/AT crossing g3 (47.5,10.5).
     * Transit through AT: g1→g2 = 1000, g3→g2 = 3000, g1→g3 = 500.
     */
    private fun packs(): List<CountryPack> {
        val root = Files.createTempDirectory("countries").toFile()
        fun cluster(id: Int, nb: String, lat: Double, lon: Double, node: Int, transit: Int?) =
            """{"id": $id, "neighbour": "$nb", "lat": $lat, "lon": $lon, "rank": 0, "roadClass": "motorway", "node": $node,
               "nodeLat": $lat, "nodeLon": $lon, "size": 1, "transit": ${transit ?: "null"}}"""
        fun crossing(c: Int, nb: String, lat: Double, lon: Double, node: Int) =
            """{"cluster": $c, "neighbour": "$nb", "lat": $lat, "lon": $lon, "rank": 0, "node": $node}"""
        fun pack(cc: String, clusters: List<String>, crossings: List<String>, transit: String) {
            val d = File(root, cc)
            File(d, "config").mkdirs()
            File(d, "manifest.json").writeText(JSONObject(mapOf(
                "formatVersion" to 3, "type" to "country",
                "package" to mapOf("country" to cc, "name" to cc, "version" to "2026.12", "id" to "$cc-1"),
                "coverage" to mapOf("bounds" to mapOf("minLon" to 0, "minLat" to 0, "maxLon" to 1, "maxLat" to 1)),
            )).toString())
            File(d, "config/borders.json").writeText("""{"schemaVersion": 1, "country": "$cc", "neighbours": [],
                "clusters": [${clusters.joinToString(",")}], "crossings": [${crossings.joinToString(",")}], "transit": $transit}""")
        }
        pack("DE",
            listOf(cluster(0, "AT", 47.6, 13.0, 100, 0), cluster(1, "AT", 47.5, 10.5, 101, 1)),
            listOf(crossing(0, "AT", 47.6, 13.0, 100), crossing(1, "AT", 47.5, 10.5, 101)),
            """{"clusters": [0, 1], "weight": [[0, 700], [710, 0]], "timeMs": [[0, 1], [1, 0]], "distanceM": [[0, 1], [1, 0]]}""")
        pack("AT",
            listOf(cluster(0, "DE", 47.6, 13.0, 200, 0), cluster(1, "IT", 46.6, 13.6, 201, 1), cluster(2, "DE", 47.5, 10.5, 202, 2)),
            listOf(crossing(0, "DE", 47.6, 13.0, 200), crossing(1, "IT", 46.6, 13.6, 201), crossing(2, "DE", 47.5, 10.5, 202)),
            """{"clusters": [0, 1, 2], "weight": [[0, 1000, 500], [1000, 0, 3000], [500, 3000, 0]],
                "timeMs": [[0,1,1],[1,0,1],[1,1,0]], "distanceM": [[0,1,1],[1,0,1],[1,1,0]]}""")
        pack("IT",
            listOf(cluster(0, "AT", 46.6, 13.6, 300, 0)),
            listOf(crossing(0, "AT", 46.6, 13.6, 300)),
            """{"clusters": [0], "weight": [[0]], "timeMs": [[0]], "distanceM": [[0]]}""")
        return listOf("AT", "DE", "IT").map { cc -> CountryPack(File(root, cc), JSONObject(File(root, "$cc/manifest.json").readText())) }
    }

    @Test
    fun bordersParse() {
        val at = packs().first { it.code == "AT" }.borders!!
        assertEquals(3, at.clusters.size)
        assertEquals(1000.0, at.transitWeight[0][1], 0.0)
        assertNotNull(at.crossingAt(46.6, 13.6, "IT"))
        assertNull(at.crossingAt(46.6, 13.6, "DE"))
    }

    @Test
    fun overlayMatchesGatesOfBothPacks() {
        val overlay = BorderOverlay(packs())
        assertEquals("DE/AT twice, AT/IT once", 3, overlay.gates.size)
        val g1 = overlay.gates.first { it.lat == 47.6 }
        assertEquals(100, g1.node["DE"])
        assertEquals(200, g1.node["AT"])
        assertEquals(0, g1.transit["DE"])
        assertEquals(0, g1.transit["AT"])
        assertEquals(2, overlay.gatesOf("DE").size)
        assertEquals(1, overlay.gatesOf("IT").size)
    }

    @Test
    fun chainsThroughTransitCountry() {
        val overlay = BorderOverlay(packs())
        val g1 = overlay.gates.first { it.lat == 47.6 }
        val g3 = overlay.gates.first { it.lat == 47.5 }
        val g2 = overlay.gates.first { it.lat == 46.6 }
        // DE → IT: through AT
        val c1 = overlay.chainsFrom(g1, "DE", "IT")
        assertEquals(1000.0, c1.getValue(g2.id).weight, 0.0)
        assertEquals(listOf(g1, g2), c1.getValue(g2.id).gates)
        assertEquals(listOf("AT"), c1.getValue(g2.id).countries)
        assertEquals(3000.0, overlay.chainsFrom(g3, "DE", "IT").getValue(g2.id).weight, 0.0)
        // DE → AT: direct, no transit
        val direct = overlay.chainsFrom(g1, "DE", "AT")
        assertEquals(setOf(g1.id), direct.keys)
        assertEquals(0.0, direct.getValue(g1.id).weight, 0.0)
        // DE → DE through AT (detour): g1 → g3
        val detour = overlay.chainsFrom(g1, "DE", "DE")
        assertEquals(500.0, detour.getValue(g3.id).weight, 0.0)
        assertFalse(detour.containsKey(g1.id))
    }

    @Test
    fun manifestCheck() {
        assertNotNull(CountryPack.check(JSONObject("""{"formatVersion": 2, "type": "map"}""")))
        assertNull(CountryPack.check(JSONObject("""{"formatVersion": 3, "type": "country", "package": {"country": "SI"},
            "coverage": {"bounds": {"minLon": 13, "minLat": 45, "maxLon": 16, "maxLat": 47}}}""")))
    }

    // ---- MVT merge -------------------------------------------------------------------------------

    private fun feature(id: Long, tags: IntArray, geometry: IntArray): ByteArray {
        val w = MvtMerge.Writer()
        w.varintField(1, id)
        val t = MvtMerge.Writer(); tags.forEach { t.rawVarint(it.toLong()) }
        w.bytes(2, t.toByteArray())
        w.varintField(3, 3)
        val g = MvtMerge.Writer(); geometry.forEach { g.rawVarint(it.toLong()) }
        w.bytes(4, g.toByteArray())
        return w.toByteArray()
    }

    private fun stringValue(s: String): ByteArray = MvtMerge.Writer().apply { bytes(1, s.toByteArray()) }.toByteArray()

    private fun layer(name: String, keys: List<String>, values: List<String>, features: List<ByteArray>): ByteArray {
        val w = MvtMerge.Writer()
        w.varintField(15, 2)
        w.bytes(1, name.toByteArray())
        features.forEach { w.bytes(2, it) }
        keys.forEach { w.bytes(3, it.toByteArray()) }
        values.forEach { w.bytes(4, stringValue(it)) }
        w.varintField(5, 4096)
        return w.toByteArray()
    }

    private fun tile(vararg layers: ByteArray): ByteArray = MvtMerge.Writer().apply { layers.forEach { bytes(3, it) } }.toByteArray()

    /** layer name -> list of (feature id, tags as key=value) */
    private fun decode(tile: ByteArray): Map<String, List<Pair<Long, List<String>>>> {
        val out = LinkedHashMap<String, List<Pair<Long, List<String>>>>()
        val r = MvtMerge.Reader(tile)
        while (r.more()) {
            val (f, wire) = r.tag()
            if (f != 3) { r.skip(wire); continue }
            val lr = MvtMerge.Reader(r.bytes())
            var name = ""
            val keys = ArrayList<String>(); val values = ArrayList<String>(); val feats = ArrayList<ByteArray>()
            while (lr.more()) {
                val (lf, lw) = lr.tag()
                when (lf) {
                    1 -> name = String(lr.bytes())
                    2 -> feats.add(lr.bytes())
                    3 -> keys.add(String(lr.bytes()))
                    4 -> values.add(MvtMerge.Reader(lr.bytes()).let { v ->
                        val (_, vw) = v.tag()
                        when (vw) {
                            2 -> String(v.bytes())
                            0 -> v.varint().toString()
                            1 -> v.fixed(8).contentToString()
                            5 -> v.fixed(4).contentToString()
                            else -> "?"
                        }
                    })
                    else -> lr.skip(lw)
                }
            }
            assertFalse("layer $name twice", out.containsKey(name))
            out[name] = feats.map { fb ->
                val fr = MvtMerge.Reader(fb)
                var id = 0L; val tags = ArrayList<String>()
                while (fr.more()) {
                    val (ff, fw) = fr.tag()
                    when (ff) {
                        1 -> id = fr.varint()
                        2 -> { val p = MvtMerge.Reader(fr.bytes()); while (p.more()) { val k = p.varint().toInt(); tags.add(keys[k] + "=" + values[p.varint().toInt()]) } }
                        else -> fr.skip(fw)
                    }
                }
                id to tags
            }
        }
        return out
    }

    @Test
    fun mergeCombinesLayersAndRemapsTags() {
        val ocean = intArrayOf(9, 0, 0, 26, 100, 0, 0, 100, 99, 0, 15)
        val de = tile(
            layer("water", listOf("class"), listOf("ocean"), listOf(feature(1, intArrayOf(0, 0), ocean))),
            layer("place", listOf("name", "class"), listOf("München", "city"), listOf(feature(2, intArrayOf(0, 0, 1, 1), intArrayOf(9, 10, 10))))
        )
        val at = tile(
            layer("water", listOf("class"), listOf("ocean"), listOf(feature(1, intArrayOf(0, 0), ocean))),
            layer("place", listOf("class", "name"), listOf("town", "Kufstein"), listOf(feature(3, intArrayOf(1, 1, 0, 0), intArrayOf(9, 20, 20)))),
            layer("transportation", listOf("class"), listOf("motorway"), listOf(feature(4, intArrayOf(0, 0), intArrayOf(9, 1, 1))))
        )
        val merged = decode(MvtMerge.merge(listOf(de, at)))
        assertEquals(listOf("water", "place", "transportation"), merged.keys.toList())
        assertEquals("identical ocean polygon kept once", 1, merged.getValue("water").size)
        val places = merged.getValue("place").toMap()
        assertEquals(listOf("name=München", "class=city"), places[2L])
        assertEquals(listOf("name=Kufstein", "class=town"), places[3L])
        assertEquals(listOf("class=motorway"), merged.getValue("transportation").single().second)
    }

    /** Real border tiles of two packs (CAMPER_TEST_TILES: <name>_<z>_DE.pbf / _AT.pbf, as stored in the mbtiles). */
    @Test
    fun mergeRealBorderTiles() {
        val dir = System.getenv("CAMPER_TEST_TILES")?.takeIf { it.isNotBlank() }
        org.junit.Assume.assumeTrue(dir != null)
        val de = File(dir!!).listFiles { f -> f.name.endsWith("_DE.pbf") }!!.sortedBy { it.name }
        for (f in de) {
            val g = File(f.path.replace("_DE.pbf", "_AT.pbf"))
            if (!g.isFile) continue
            val a = CountryTiles.decompress(f.readBytes())
            val b = CountryTiles.decompress(g.readBytes())
            val t0 = System.nanoTime()
            val merged = MvtMerge.merge(listOf(a, b))
            val ms = (System.nanoTime() - t0) / 1e6
            val da = decode(a); val db = decode(b); val dm = decode(merged)
            for (layer in (da.keys + db.keys)) {
                val n = dm[layer]?.size ?: 0
                val na = da[layer]?.size ?: 0
                val nb = db[layer]?.size ?: 0
                assertTrue("${f.name} $layer: $n of $na+$nb", n >= maxOf(na, nb) && n <= na + nb)
            }
            println(String.format(java.util.Locale.ROOT, "%s: %d+%d -> %d bytes, %.1f ms, layers %s", f.name.removeSuffix("_DE.pbf"),
                a.size, b.size, merged.size, ms,
                dm.entries.joinToString { (k, v) -> "$k=${da[k]?.size ?: 0}+${db[k]?.size ?: 0}->${v.size}" }))
        }
    }

    // ---- traffic rules ------------------------------------------------------------------------------

    @Test
    fun rulesForVehicle() {
        val rules = TrafficRules.parse("""{"schemaVersion": 1, "country": "AT", "name": "Österreich", "dataAsOf": "2026-12",
            "reviewed": false, "emergencyNumber": "112", "sources": [{"title": "x", "url": "https://x"}],
            "speedLimits": [
              {"vehicle": "car", "label": "bis 3,5 t", "urban": 50, "rural": 100, "expressway": 100, "motorway": 130, "note": ""},
              {"vehicle": "heavy", "label": "über 3,5 t", "urban": 50, "rural": 70, "expressway": 80, "motorway": 80, "note": ""},
              {"vehicle": "trailer", "label": "Gespann", "urban": 50, "rural": 80, "expressway": 100, "motorway": 100, "note": "n"}],
            "notices": [
              {"id": "v", "category": "toll", "vehicles": ["car", "trailer"], "priority": 1, "title": "Vignette", "text": "t", "sources": [0], "uncertain": ""},
              {"id": "g", "category": "toll", "vehicles": ["heavy"], "priority": 1, "title": "GO-Box", "text": "t", "sources": [0], "uncertain": ""},
              {"id": "w", "category": "winter", "vehicles": ["car", "heavy", "trailer"], "priority": 2, "title": "Winter", "text": "t", "sources": [], "uncertain": ""}]}""")
        val car = TrafficRules.vehicleClasses(3.5, false)
        assertEquals(setOf("car"), car)
        assertEquals(listOf("Vignette"), rules.borderNotices(car).map { it.title })
        assertEquals(listOf("Vignette", "Winter"), rules.noticesFor(car).map { it.title })
        assertEquals("Ort 50 · Land 100 · Schnellstraße 100 · Autobahn 130", rules.speedFor(car)!!.summary())
        val heavyTrailer = TrafficRules.vehicleClasses(4.2, true)
        assertEquals(listOf("Vignette", "GO-Box"), rules.borderNotices(heavyTrailer).map { it.title })
        val speed = rules.speedFor(heavyTrailer)!!
        assertEquals("lowest of both rows", listOf(50, 70, 80, 80), listOf(speed.urban, speed.rural, speed.expressway, speed.motorway))
    }

    // ---- stitching ---------------------------------------------------------------------------------

    private fun instr(text: String, sign: Int, dist: Double, at: LatLng) = RouteInstruction(text, null, dist, (dist * 10).toLong(), at, sign)

    @Test
    fun stitchAtBorderAndVia() {
        val a = LatLng(47.0, 11.0); val x = LatLng(47.1, 11.0); val b = LatLng(47.2, 11.0); val c = LatLng(47.3, 11.0)
        val r1 = Route(listOf(a, LatLng(47.05, 11.0), x), 1000.0, 100, listOf(instr("los", 0, 1000.0, a), instr("Ziel", 4, 0.0, x)),
            listOf(SpeedLimitInfo(100, 0, 2)), floatArrayOf(90f, 100f))
        val r2 = Route(listOf(x, b), 500.0, 50, listOf(instr("weiter", 0, 500.0, x), instr("Ziel", 4, 0.0, b)),
            listOf(SpeedLimitInfo(100, 0, 1)), floatArrayOf(100f))
        val r3 = Route(listOf(b, c), 300.0, 30, listOf(instr("los", 0, 300.0, b), instr("Ziel", 4, 0.0, c)),
            listOf(SpeedLimitInfo(50, 0, 1, estimated = true)), floatArrayOf(50f))
        val r = RouteStitcher.concat(listOf(r1, r2, r3), listOf(RouteStitcher.Join.BORDER, RouteStitcher.Join.VIA))
        assertEquals(listOf(a, LatLng(47.05, 11.0), x, b, c), r.points)
        assertEquals(1800.0, r.distance, 0.0)
        assertEquals(180L, r.time)
        assertEquals(listOf(0, 5, 0, 4), r.instructions.map { it.sign })
        assertEquals("border continue merged into the previous instruction", 1500.0, r.instructions[0].distance, 0.0)
        assertEquals(listOf(SpeedLimitInfo(100, 0, 3), SpeedLimitInfo(50, 3, 4, estimated = true)), r.speedLimits)
        assertEquals(listOf(90f, 100f, 100f, 50f), r.segmentSpeedKmh!!.toList())
    }
}
