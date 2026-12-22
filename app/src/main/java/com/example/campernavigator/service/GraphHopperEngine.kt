package com.example.campernavigator.service

import android.content.Context
import com.example.campernavigator.country.BorderOverlay
import com.example.campernavigator.country.CountryGraph
import com.example.campernavigator.country.CountryPack
import com.example.campernavigator.country.CountryPackStore
import com.example.campernavigator.country.CountryRoutingService
import com.example.campernavigator.country.CountrySnapshot
import com.example.campernavigator.country.CountryTiles
import com.example.campernavigator.country.TrafficRules
import com.example.campernavigator.model.RoutingMode
import com.example.campernavigator.util.FileLogger
import com.example.campernavigator.util.VehiclePackInfo
import com.graphhopper.util.CustomModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Routing over the installed country packs (files/countries/<CC>/): one GraphHopper graph per country.
 *
 * The routing model (pack model + vehicle + mode) is read per request, so changing vehicle, trailer or mode does not
 * reload any graph. Adding or removing a country rebuilds the border overlay; graphs of unchanged packs stay open.
 */
class GraphHopperEngine(val context: Context) {
    val store = CountryPackStore(context)
    private val graphs = ConcurrentHashMap<String, CountryGraph>()
    /** Effective model per country (pack model + vehicle + routing mode). */
    private val models = ConcurrentHashMap<String, CustomModel>()
    @Volatile private var snapshot: CountrySnapshot? = null
    private val service = CountryRoutingService { snapshot }
    private var currentConfig: EngineConfigKey? = null
    private val initMutex = Mutex()

    private data class EngineConfigKey(
        val routingMode: RoutingMode,
        val vehicleId: String?,
        val trailer: Boolean,
        val packs: List<String>,
    )

    /**
     * Loads all installed country packs (if not loaded) and applies the vehicle model. [regionId] is the map region
     * the caller shows ([CountryPackStore.REGION_ID]); routing always uses every installed country.
     */
    suspend fun init(
        regionId: String = CountryPackStore.REGION_ID,
        routingMode: RoutingMode = RoutingMode.FASTEST,
        vehicleId: String? = null,
        trailer: Boolean = false
    ): RoutingService = initMutex.withLock {
        withContext(Dispatchers.IO) {
            val packs = store.installed()
            if (packs.isEmpty()) throw Exception("Keine Länderkarten installiert. Bitte ein Länderpaket (CountryPack_…mpk) importieren.")
            val config = EngineConfigKey(routingMode, vehicleId?.takeIf { it.isNotBlank() }, trailer, packs.map { it.packageId })
            if (config == currentConfig && snapshot != null) return@withContext service
            FileLogger.log("GraphHopperEngine.init ($regionId): ${packs.joinToString { it.toString() }} mode=$routingMode vehicle=${config.vehicleId} trailer=$trailer")
            CountryTiles.setPacks(packs)

            val vehicle = loadVehicleModel(config.vehicleId, trailer)
            // vehicles with a speed limit: weighted A* (the pack landmarks are weak bounds for them)
            GraphHopperRoutingService.defaultEpsilon = GraphHopperRoutingService.epsilonFor(vehicle)
            FileLogger.log("GraphHopperEngine: speed limit ${PackRouting.speedLimit(vehicle)} km/h → A* epsilon ${GraphHopperRoutingService.defaultEpsilon}")
            val shortest = routingMode == RoutingMode.SHORTEST
            val loaded = HashMap<String, CountryGraph>()
            val failures = ArrayList<String>()
            for (pack in packs) {
                try {
                    val model = effectiveModel(pack, vehicle, shortest)
                    models[pack.code] = model
                    loaded[pack.code] = openGraph(pack, model)
                } catch (e: Exception) {
                    FileLogger.log("GraphHopperEngine: ${pack.code} not usable: ${e.message}", "ERROR")
                    failures.add("${pack.code}: ${e.message}")
                }
            }
            // packs that were removed or replaced
            graphs.keys.filter { it !in loaded }.forEach { code -> graphs.remove(code)?.let { closeGraph(it) } }
            if (loaded.isEmpty()) {
                snapshot = null
                currentConfig = null
                throw Exception("Keine Länderkarte nutzbar: ${failures.joinToString("; ")}")
            }
            val overlay = BorderOverlay(loaded.values.map { it.pack })
            snapshot = CountrySnapshot(loaded.toMap(), overlay)
            currentConfig = config
            FileLogger.log("GraphHopperEngine: ${loaded.keys.sorted()} ready, ${overlay.gates.size} shared border crossings" +
                if (failures.isEmpty()) "" else ", failed: $failures")
            service
        }
    }

    /** After an import or delete: re-read the installed packs on the next [init]. */
    fun packsChanged() {
        store.invalidate()
        currentConfig = null
    }

    private fun openGraph(pack: CountryPack, model: CustomModel): CountryGraph {
        graphs[pack.code]?.let { g ->
            if (g.pack.packageId == pack.packageId && g.pack.dir == pack.dir) {
                validate(g, model)
                return g
            }
            graphs.remove(pack.code)
            closeGraph(g)
        }
        val t0 = System.currentTimeMillis()
        File(pack.graphDir, "gh.lock").delete()
        val code = pack.code
        val hopper = PackRouting.load(pack.graphDir, { models[code] ?: model }, useLandmarks = true) { FileLogger.log("GraphHopperEngine $code: $it") }
        val g = CountryGraph(pack, hopper)
        try {
            validate(g, model)
        } catch (e: Exception) {
            closeGraph(g)
            throw e
        }
        graphs[code] = g
        FileLogger.log("GraphHopperEngine: $code loaded in ${System.currentTimeMillis() - t0} ms, " +
            "landmarks=${PackRouting.hasLandmarks(pack.graphDir)}, profiles=${hopper.profiles.map { it.name }}")
        return g
    }

    // Fail early (and readably) if the pack's model uses something this app cannot evaluate.
    private fun validate(g: CountryGraph, model: CustomModel) {
        try {
            PackCustomWeighting(g.hopper.encodingManager, model)
        } catch (e: Exception) {
            throw Exception("Routing-Modell des Länderpakets ${g.code} nicht nutzbar: ${e.message}")
        }
    }

    private fun closeGraph(g: CountryGraph) {
        try { g.hopper.close() } catch (_: Exception) {}
    }

    // Pack model (as used for the landmarks) + vehicle restrictions + routing mode.
    private fun effectiveModel(pack: CountryPack, vehicle: CustomModel, shortest: Boolean): CustomModel {
        val baseFile = pack.modelFile.takeIf { it.isFile }
            ?: throw Exception("Das Länderpaket enthält kein Routing-Modell (config/${PackRouting.MODEL_FILE}).")
        val base = try { PackRouting.loadModel(baseFile) } catch (e: Exception) {
            throw Exception("Routing-Modell des Länderpakets ist ungültig: ${e.message}")
        }
        return PackRouting.effectiveModel(base, vehicle, shortest) { FileLogger.log("GraphHopperEngine ${pack.code}: $it", "WARN") }
    }

    private fun loadVehicleModel(vehicleId: String?, trailer: Boolean): CustomModel {
        val vehicleDir = vehicleId?.let { File(context.getExternalFilesDir(null), "vehicles/$it") }
        val info = vehicleDir?.let { VehiclePackInfo.read(it) }
        val modelFile = vehicleDir?.let { File(it, "models/custom_model.json") }
        val model = modelFile?.takeIf { it.isFile }?.let {
            try {
                PackRouting.loadModel(it)
            } catch (e: Exception) {
                FileLogger.log("GraphHopperEngine: vehicle model $it invalid (${e.message}); falling back to vehicle dimensions", "WARN")
                null
            }
        } ?: if (info != null) {
            // Vehicle pack without model: restrict by its dimensions only.
            PackRouting.dimensionModel(info.height, info.width, info.length, info.weight)
        } else {
            // No vehicle at all (or unreadable): conservative camper defaults.
            PackRouting.dimensionModel(3.2, 2.3, 6.0, 3.5)
        }
        if (!trailer) return model
        // "Mit Anhänger": the vehicle model describes the vehicle alone; add the combination's length and weight.
        val t = info ?: VehiclePackInfo(null, 3.2, 2.3, 6.0, 3.5, true,
            VehiclePackInfo.DEFAULT_TRAILER_LENGTH, VehiclePackInfo.DEFAULT_TRAILER_WEIGHT)
        FileLogger.log("GraphHopperEngine: trailer on, combination ${t.length + t.trailerLength} m / ${t.weight + t.trailerWeight} t")
        return PackRouting.withTrailer(model, t.height, t.width, t.length + t.trailerLength, t.weight + t.trailerWeight)
    }

    /** Closes all graphs (before deleting a pack: its files are memory-mapped). */
    suspend fun close() = initMutex.withLock {
        withContext(Dispatchers.IO) {
            service.close()
            snapshot = null
            currentConfig = null
            graphs.values.forEach { closeGraph(it) }
            graphs.clear()
        }
    }

    fun getSupportedEncodedValues(): List<String> = try {
        graphs.values.firstOrNull()?.hopper?.encodingManager?.encodedValues?.map { it.name } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    fun getRoutingService(): RoutingService? = if (snapshot != null) service else null

    /** Traffic rules of an installed country, null if it has none. */
    fun rulesFor(code: String): TrafficRules? = store.get(code)?.rules

    /** Name of an installed country, else the code. */
    fun countryName(code: String): String = store.get(code)?.let { it.rules?.name ?: it.name } ?: code

    /** Country code at a position (country area of an installed pack). */
    fun countryAt(location: org.maplibre.android.geometry.LatLng): String? = service.countryAt(location)

    /** Union of the installed countries' map bounds. */
    fun getActiveRegionBounds(): org.maplibre.android.geometry.LatLngBounds? {
        val packs = snapshot?.graphs?.values?.map { it.pack } ?: return null
        if (packs.isEmpty()) return null
        return org.maplibre.android.geometry.LatLngBounds.Builder()
            .include(org.maplibre.android.geometry.LatLng(packs.minOf { it.bounds.minLat }, packs.minOf { it.bounds.minLon }))
            .include(org.maplibre.android.geometry.LatLng(packs.maxOf { it.bounds.maxLat }, packs.maxOf { it.bounds.maxLon }))
            .build()
    }
}
