package com.example.campernavigator

import android.content.Context
import com.example.campernavigator.data.AppDatabase
import com.example.campernavigator.model.RoutingMode
import com.example.campernavigator.country.CountryPackStore
import com.example.campernavigator.service.GraphHopperEngine
import com.example.campernavigator.service.MapDownloadManager
import com.example.campernavigator.service.Open511Service
import com.example.campernavigator.service.SearchService
import com.example.campernavigator.service.VehicleManager
import com.example.campernavigator.util.FileLogger
import com.example.campernavigator.util.TileInterceptor
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

object NavigatorRuntime {
    const val PREFS_NAME = "navigation_state"
    const val KEY_ACTIVE_REGION = "active_region_id"
    const val KEY_ACTIVE_VEHICLE = "active_vehicle_id"
    const val KEY_TRAILER = "trailer_enabled"
    private const val KEY_ROUTING_MODE = "routing_mode"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var mapRuntimeConfigured = false

    private val lock = Any()

    fun initialize(context: Context) {
        if (appContext != null) {
            return
        }

        synchronized(lock) {
            if (appContext == null) {
                appContext = context.applicationContext
            }
        }
    }

    fun configureMapRuntime(context: Context) {
        initialize(context)
        if (!mapRuntimeConfigured) {
            synchronized(lock) {
                if (!mapRuntimeConfigured) {
                    MapLibre.getInstance(requireContext())
                    // Kacheln kommen lokal ueber den TileInterceptor. Ohne dies stellt MapLibre bei fehlendem
                    // Netz (z.B. kurz nach dem Boot) keinerlei Anfragen und die Karte bleibt leer.
                    MapLibre.setConnected(true)
                    mapRuntimeConfigured = true
                }
            }
        }

        HttpRequestUtil.setOkHttpClient(mapTileClient(context))
    }

    fun appHttpClient(context: Context): OkHttpClient {
        initialize(context)
        return sharedAppHttpClient
    }

    fun mapTileClient(context: Context): OkHttpClient {
        initialize(context)
        return sharedMapTileClient
    }

    fun graphHopperEngine(context: Context): GraphHopperEngine {
        initialize(context)
        return sharedGraphHopperEngine
    }

    fun appDatabase(context: Context): AppDatabase {
        initialize(context)
        return sharedDatabase
    }

    fun mapDownloadManager(context: Context): MapDownloadManager {
        initialize(context)
        return sharedMapDownloadManager
    }

    fun vehicleManager(context: Context): VehicleManager {
        initialize(context)
        return sharedVehicleManager
    }

    fun searchService(context: Context): SearchService {
        initialize(context)
        return sharedSearchService
    }

    fun open511Service(context: Context): Open511Service {
        initialize(context)
        return sharedOpen511Service
    }

    suspend fun prewarm(context: Context, reason: String) {
        initialize(context)
        FileLogger.init(requireContext())
        configureMapRuntime(requireContext())

        val database = sharedDatabase
        database.destinationDao()
        database.trafficEventDao()
        database.cachedSearchDao()
        sharedMapDownloadManager
        sharedVehicleManager
        sharedSearchService
        sharedOpen511Service

        val regionId = findWarmRegionId(requireContext())
        if (regionId == null) {
            FileLogger.log("NavigatorRuntime: No region available for prewarm ($reason)")
            return
        }

        val routingMode = getSavedRoutingMode(requireContext())
        val activeVehicleId = getSavedActiveVehicleId(requireContext())
        try {
            val trailer = prefs(requireContext()).getBoolean(KEY_TRAILER, false)
            sharedGraphHopperEngine.init(regionId, routingMode, activeVehicleId, trailer)
            FileLogger.log(
                "NavigatorRuntime: Prewarm completed for region $regionId in mode $routingMode vehicle=$activeVehicleId ($reason)"
            )
        } catch (e: Exception) {
            FileLogger.log(
                "NavigatorRuntime: Prewarm failed for region $regionId: ${e.message}",
                "ERROR"
            )
        }
    }

    fun saveActiveRegion(context: Context, regionId: String) {
        initialize(context)
        prefs(requireContext()).edit().putString(KEY_ACTIVE_REGION, regionId).apply()
    }

    /** [CountryPackStore.REGION_ID] if at least one country pack is installed, else null. */
    fun findWarmRegionId(context: Context): String? {
        initialize(context)
        val countries = java.io.File(requireContext().filesDir, CountryPackStore.ROOT)
            .listFiles { f -> f.isDirectory && Regex("[A-Z]{2}").matches(f.name) && java.io.File(f, "manifest.json").isFile }
        return if (countries.isNullOrEmpty()) null else CountryPackStore.REGION_ID
    }

    private fun getSavedRoutingMode(context: Context): RoutingMode {
        initialize(context)
        val storedMode = prefs(requireContext()).getString(KEY_ROUTING_MODE, RoutingMode.FASTEST.name)
        return try {
            RoutingMode.valueOf(storedMode ?: RoutingMode.FASTEST.name)
        } catch (_: IllegalArgumentException) {
            RoutingMode.FASTEST
        }
    }

    private fun getSavedActiveVehicleId(context: Context): String? {
        initialize(context)
        return prefs(requireContext()).getString(KEY_ACTIVE_VEHICLE, null)
            ?.takeIf { it.isNotBlank() }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun requireContext(): Context = checkNotNull(appContext) {
        "NavigatorRuntime.initialize must be called before accessing shared state"
    }

    // Photon (komoot) answers the default "okhttp/x.y" User-Agent with 403 Forbidden,
    // so every online request of the app identifies itself.
    private val sharedAppHttpClient: OkHttpClient by lazy {
        val context = requireContext()
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
        val userAgent = "CamperNavigator/$version (Android ${android.os.Build.VERSION.RELEASE})"
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
            }
            .build()
    }

    private val sharedMapTileClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(TileInterceptor(requireContext()))
            .build()
    }

    private val sharedGraphHopperEngine: GraphHopperEngine by lazy {
        GraphHopperEngine(requireContext())
    }

    private val sharedDatabase: AppDatabase by lazy {
        AppDatabase.getDatabase(requireContext())
    }

    private val sharedMapDownloadManager: MapDownloadManager by lazy {
        MapDownloadManager(requireContext())
    }

    private val sharedVehicleManager: VehicleManager by lazy {
        VehicleManager(requireContext())
    }

    private val sharedSearchService: SearchService by lazy {
        SearchService(sharedAppHttpClient)
    }

    private val sharedOpen511Service: Open511Service by lazy {
        Open511Service(sharedAppHttpClient)
    }
}