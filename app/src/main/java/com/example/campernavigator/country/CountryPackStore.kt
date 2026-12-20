package com.example.campernavigator.country

import android.content.Context
import com.example.campernavigator.util.FileLogger
import org.json.JSONObject
import java.io.File

/** Map bounds in degrees. */
data class GeoBounds(val minLon: Double, val minLat: Double, val maxLon: Double, val maxLat: Double) {
    fun intersects(minLon: Double, minLat: Double, maxLon: Double, maxLat: Double): Boolean =
        this.minLon <= maxLon && this.maxLon >= minLon && this.minLat <= maxLat && this.maxLat >= minLat

    companion object {
        fun of(o: JSONObject?): GeoBounds? = o?.let {
            GeoBounds(it.getDouble("minLon"), it.getDouble("minLat"), it.getDouble("maxLon"), it.getDouble("maxLat"))
        }
    }
}

/**
 * An installed country pack (formatVersion 3, type "country"), laid out as in the .mpk:
 * manifest.json, graph/, maps/map.mbtiles, config/{custom_model,core,buffer,borders}.json, rules/<CC>.json.
 */
class CountryPack(val dir: File, manifest: JSONObject) {
    val code: String
    val name: String
    val version: String
    val packageId: String
    /** The country itself (map content, which pack is responsible for a point). */
    val bounds: GeoBounds
    /** Country + buffer = extent of the routing graph. */
    val graphBounds: GeoBounds
    val neighbours: List<String>
    val rulesDataAsOf: String?
    val rulesReviewed: Boolean

    init {
        val pkg = manifest.getJSONObject("package")
        val cov = manifest.getJSONObject("coverage")
        code = pkg.getString("country").uppercase()
        name = pkg.optString("name", code)
        version = pkg.optString("version", "")
        packageId = pkg.optString("id", code)
        bounds = GeoBounds.of(cov.optJSONObject("bounds")) ?: error("Manifest ohne coverage.bounds")
        graphBounds = GeoBounds.of(cov.optJSONObject("graphBounds")) ?: bounds
        neighbours = cov.optJSONArray("neighbours")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val rules = manifest.optJSONObject("rules")
        rulesDataAsOf = rules?.optString("dataAsOf")?.takeIf { it.isNotBlank() }
        rulesReviewed = rules?.optBoolean("reviewed", false) ?: false
    }

    val graphDir: File get() = File(dir, "graph")
    val mbtiles: File get() = File(dir, "maps/map.mbtiles")
    val modelFile: File get() = File(dir, "config/custom_model.json")
    val rulesFile: File get() = File(dir, "rules/$code.json")

    /** Country area; loaded on first use. */
    val core: GeoArea by lazy { area("config/core.geojson") }
    /** Country + buffer = where the graph has roads. */
    val buffer: GeoArea by lazy { area("config/buffer.geojson") }
    /** Traffic rules of the country (rules/<CC>.json), null if the pack has none. */
    val rules: TrafficRules? by lazy {
        val f = rulesFile
        if (!f.isFile) null else try { TrafficRules.parse(f.readText()) } catch (e: Exception) {
            FileLogger.log("CountryPack $code: rules unreadable: ${e.message}", "ERROR")
            null
        }
    }

    val borders: BorderData? by lazy {
        val f = File(dir, "config/borders.json")
        if (!f.isFile) null else try { BorderData.parse(f.readText()) } catch (e: Exception) {
            FileLogger.log("CountryPack $code: borders.json unreadable: ${e.message}", "ERROR")
            null
        }
    }

    private fun area(path: String): GeoArea {
        val f = File(dir, path)
        if (!f.isFile) return GeoArea.EMPTY
        return try { GeoArea.parse(f.readText()) } catch (e: Exception) {
            FileLogger.log("CountryPack $code: $path unreadable: ${e.message}", "ERROR")
            GeoArea.EMPTY
        }
    }

    fun inCore(lat: Double, lon: Double): Boolean = core.contains(lat, lon)

    /** Inside the graph's area. Packs without buffer polygon fall back to the graph bounds. */
    fun inGraph(lat: Double, lon: Double): Boolean =
        if (buffer.isEmpty) lat in graphBounds.minLat..graphBounds.maxLat && lon in graphBounds.minLon..graphBounds.maxLon
        else buffer.contains(lat, lon)

    fun sizeBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    override fun toString(): String = "$code ($packageId)"

    companion object {
        const val FORMAT_VERSION = 3

        /** null if [manifest] is not a country pack this app can use; the reason goes to [why]. */
        fun check(manifest: JSONObject): String? {
            val format = manifest.optInt("formatVersion", 0)
            if (format != FORMAT_VERSION || manifest.optString("type") != "country") {
                return "Kein Länderpaket (formatVersion $format). Diese App-Version nutzt nur Länderpakete " +
                    "(CountryPack_<Land>…mpk) aus der aktuellen CamperNavigator Suite."
            }
            val country = manifest.optJSONObject("package")?.optString("country").orEmpty()
            if (!Regex("[A-Za-z]{2}").matches(country)) return "Länderpaket ohne gültigen Ländercode."
            if (manifest.optJSONObject("coverage")?.optJSONObject("bounds") == null) return "Länderpaket ohne Kartenausdehnung."
            return null
        }
    }
}

/**
 * Installed country packs under files/countries/<CC>/. The list is cached; [invalidate] after an import or delete.
 */
class CountryPackStore(private val context: Context) {
    val root: File get() = File(context.filesDir, ROOT)

    @Volatile private var cached: List<CountryPack>? = null

    fun installed(): List<CountryPack> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val packs = root.listFiles { f -> f.isDirectory && Regex("[A-Z]{2}").matches(f.name) }
                ?.sortedBy { it.name }
                ?.mapNotNull { load(it) }
                ?: emptyList()
            cached = packs
            return packs
        }
    }

    fun get(code: String): CountryPack? = installed().firstOrNull { it.code == code.uppercase() }

    fun invalidate() { cached = null }

    /** Directory names in files/routing from app versions before country packs (formatVersion 2 and older). */
    fun legacyRegions(): List<File> = listOfNotNull(File(context.filesDir, "routing"), context.getExternalFilesDir(null)?.let { File(it, "routing") })
        .flatMap { r -> r.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.toList() ?: emptyList() }

    fun delete(code: String): Boolean {
        val dir = File(root, code.uppercase())
        val ok = !dir.exists() || dir.deleteRecursively()
        invalidate()
        return ok
    }

    private fun load(dir: File): CountryPack? {
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.isFile) return null
        return try {
            val manifest = JSONObject(manifestFile.readText())
            CountryPack.check(manifest)?.let { why ->
                FileLogger.log("CountryPackStore: ${dir.name} skipped: $why", "WARN")
                return null
            }
            CountryPack(dir, manifest).takeIf { File(it.graphDir, "nodes").isFile }
                ?: run { FileLogger.log("CountryPackStore: ${dir.name} has no graph", "WARN"); null }
        } catch (e: Exception) {
            FileLogger.log("CountryPackStore: ${dir.name} unreadable: ${e.message}", "ERROR")
            null
        }
    }

    companion object {
        const val ROOT = "countries"
        /** Region id the map and the engine use for "all installed countries". */
        const val REGION_ID = "countries"
    }
}
