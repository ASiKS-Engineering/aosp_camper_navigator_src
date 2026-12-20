package com.example.campernavigator.country

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Merges Mapbox Vector Tiles (uncompressed protobuf) of neighbouring country packs into one tile.
 *
 * Layer names must be unique in a tile (MapLibre keeps only the first layer of a name), so layers of the same name
 * are combined: keys and values are unioned and the feature tags remapped. Features that are byte-identical after
 * remapping (ocean and Natural Earth polygons, present in both packs) are kept once.
 */
object MvtMerge {

    private class Layer(val name: String) {
        var version = 2
        var extent = 4096
        val keys = mutableListOf<String>()
        val keyIndex = HashMap<String, Int>()
        val values = mutableListOf<ByteArray>()
        val valueIndex = HashMap<ByteBuffer, Int>()
        val features = mutableListOf<ByteArray>()
        val seen = HashSet<ByteBuffer>()

        fun key(k: String): Int = keyIndex.getOrPut(k) { keys.add(k); keys.size - 1 }
        fun value(v: ByteArray): Int {
            // ByteBuffer compares and hashes by content
            return valueIndex.getOrPut(ByteBuffer.wrap(v)) { values.add(v); values.size - 1 }
        }
        fun addFeature(f: ByteArray) { if (seen.add(ByteBuffer.wrap(f))) features.add(f) }
    }

    fun merge(tiles: List<ByteArray>): ByteArray {
        val nonEmpty = tiles.filter { it.isNotEmpty() }
        if (nonEmpty.size <= 1) return nonEmpty.firstOrNull() ?: ByteArray(0)
        val layers = LinkedHashMap<String, Layer>()
        for (tile in nonEmpty) {
            val r = Reader(tile)
            while (r.more()) {
                val (field, wire) = r.tag()
                if (field == 3 && wire == 2) mergeLayer(r.bytes(), layers) else r.skip(wire)
            }
        }
        val out = Writer()
        for (layer in layers.values) out.bytes(3, encodeLayer(layer))
        return out.toByteArray()
    }

    private fun mergeLayer(data: ByteArray, layers: MutableMap<String, Layer>) {
        // First pass: name, keys, values (features refer to them by index)
        var name: String? = null
        var version = 2
        var extent = 4096
        val keys = mutableListOf<String>()
        val values = mutableListOf<ByteArray>()
        val features = mutableListOf<ByteArray>()
        val r = Reader(data)
        while (r.more()) {
            val (field, wire) = r.tag()
            when {
                field == 1 && wire == 2 -> name = String(r.bytes(), Charsets.UTF_8)
                field == 2 && wire == 2 -> features.add(r.bytes())
                field == 3 && wire == 2 -> keys.add(String(r.bytes(), Charsets.UTF_8))
                field == 4 && wire == 2 -> values.add(r.bytes())
                field == 5 && wire == 0 -> extent = r.varint().toInt()
                field == 15 && wire == 0 -> version = r.varint().toInt()
                else -> r.skip(wire)
            }
        }
        val layerName = name ?: return
        val target = layers.getOrPut(layerName) { Layer(layerName).also { it.version = version; it.extent = extent } }
        if (target.extent != extent) return   // differently scaled geometry cannot be combined; keep the first pack's
        val keyMap = IntArray(keys.size) { target.key(keys[it]) }
        val valueMap = IntArray(values.size) { target.value(values[it]) }
        for (f in features) target.addFeature(remapFeature(f, keyMap, valueMap) ?: continue)
    }

    /** Feature with its tags (pairs of key and value index) rewritten; null if it references a missing index. */
    private fun remapFeature(data: ByteArray, keyMap: IntArray, valueMap: IntArray): ByteArray? {
        val out = Writer()
        val r = Reader(data)
        while (r.more()) {
            val (field, wire) = r.tag()
            if (field == 2) {
                val tags = if (wire == 2) Reader(r.bytes()).let { p -> buildList { while (p.more()) add(p.varint().toInt()) } }
                else listOf(r.varint().toInt())
                val mapped = IntArray(tags.size)
                for (i in tags.indices) {
                    val t = tags[i]
                    val map = if (i % 2 == 0) keyMap else valueMap
                    if (t < 0 || t >= map.size) return null
                    mapped[i] = map[t]
                }
                val packed = Writer()
                for (t in mapped) packed.rawVarint(t.toLong())
                out.bytes(2, packed.toByteArray())
            } else {
                out.copyField(field, wire, r)
            }
        }
        return out.toByteArray()
    }

    private fun encodeLayer(l: Layer): ByteArray {
        val w = Writer()
        w.varintField(15, l.version.toLong())
        w.bytes(1, l.name.toByteArray(Charsets.UTF_8))
        for (f in l.features) w.bytes(2, f)
        for (k in l.keys) w.bytes(3, k.toByteArray(Charsets.UTF_8))
        for (v in l.values) w.bytes(4, v)
        w.varintField(5, l.extent.toLong())
        return w.toByteArray()
    }

    internal class Reader(private val buf: ByteArray) {
        private var pos = 0
        fun more() = pos < buf.size
        fun tag(): Pair<Int, Int> { val t = varint(); return (t ushr 3).toInt() to (t and 7).toInt() }
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (pos >= buf.size) throw IllegalArgumentException("truncated varint")
                val b = buf[pos++].toInt()
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                if (shift > 63) throw IllegalArgumentException("varint too long")
            }
        }
        fun bytes(): ByteArray {
            val len = varint().toInt()
            if (len < 0 || pos + len > buf.size) throw IllegalArgumentException("truncated field")
            return buf.copyOfRange(pos, pos + len).also { pos += len }
        }
        fun fixed(n: Int): ByteArray {
            if (pos + n > buf.size) throw IllegalArgumentException("truncated fixed")
            return buf.copyOfRange(pos, pos + n).also { pos += n }
        }
        fun skip(wire: Int) {
            when (wire) {
                0 -> varint()
                1 -> fixed(8)
                2 -> bytes()
                5 -> fixed(4)
                else -> throw IllegalArgumentException("wire type $wire")
            }
        }
    }

    internal class Writer {
        private val out = ByteArrayOutputStream()
        fun rawVarint(v: Long) {
            var x = v
            while (true) {
                if (x and 0x7fL.inv() == 0L) { out.write(x.toInt()); return }
                out.write(((x and 0x7f) or 0x80).toInt())
                x = x ushr 7
            }
        }
        fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())
        fun varintField(field: Int, v: Long) { tag(field, 0); rawVarint(v) }
        fun bytes(field: Int, b: ByteArray) { tag(field, 2); rawVarint(b.size.toLong()); out.write(b) }
        fun copyField(field: Int, wire: Int, r: Reader) {
            when (wire) {
                0 -> varintField(field, r.varint())
                1 -> { tag(field, 1); out.write(r.fixed(8)) }
                2 -> bytes(field, r.bytes())
                5 -> { tag(field, 5); out.write(r.fixed(4)) }
                else -> throw IllegalArgumentException("wire type $wire")
            }
        }
        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
