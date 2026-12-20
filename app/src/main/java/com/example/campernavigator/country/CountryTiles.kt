package com.example.campernavigator.country

import com.example.campernavigator.util.MBTilesManager
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/**
 * Vector tiles of all installed country packs. Each pack only has tiles that touch its country; a tile on a border
 * exists in several packs and is merged ([MvtMerge]).
 */
object CountryTiles {
    @Volatile private var packs: List<CountryPack> = emptyList()

    fun setPacks(installed: List<CountryPack>) {
        packs = installed.filter { it.mbtiles.isFile }
    }

    fun hasTiles(): Boolean = packs.isNotEmpty()

    /** mbtiles file used for the zoom range of the style (all packs are built with the same range). */
    fun referencePath(): String? = packs.firstOrNull()?.mbtiles?.absolutePath

    /** Uncompressed tile, or null if no pack has data there. */
    fun getTile(z: Int, x: Int, y: Int): ByteArray? {
        val current = packs
        if (current.isEmpty()) return null
        val n = 1 shl z
        val west = x.toDouble() / n * 360.0 - 180.0
        val east = (x + 1).toDouble() / n * 360.0 - 180.0
        val north = tileLat(y, n)
        val south = tileLat(y + 1, n)
        val hits = current.filter { it.bounds.intersects(west, south, east, north) }
            .mapNotNull { p -> MBTilesManager.getTile(p.mbtiles.absolutePath, z, x, y)?.let { decompress(it) } }
        return when (hits.size) {
            0 -> null
            1 -> hits[0]
            else -> try { MvtMerge.merge(hits) } catch (e: Exception) {
                android.util.Log.w("CountryTiles", "merge $z/$x/$y failed: ${e.message}")
                hits[0]
            }
        }
    }

    private fun tileLat(y: Int, n: Int): Double {
        val r = Math.PI - 2.0 * Math.PI * y / n
        return Math.toDegrees(Math.atan(Math.sinh(r)))
    }

    fun decompress(data: ByteArray): ByteArray {
        if (data.size < 2) return data
        val b0 = data[0].toInt() and 0xff
        val b1 = data[1].toInt() and 0xff
        return try {
            when {
                b0 == 0x1F && b1 == 0x8B -> GZIPInputStream(data.inputStream()).use { it.readBytes() }
                b0 == 0x78 && (b1 == 0x9C || b1 == 0x01 || b1 == 0xDA || b1 == 0x5E) ->
                    InflaterInputStream(data.inputStream()).use { it.readBytes() }
                else -> data
            }
        } catch (e: Exception) {
            data
        }
    }
}
