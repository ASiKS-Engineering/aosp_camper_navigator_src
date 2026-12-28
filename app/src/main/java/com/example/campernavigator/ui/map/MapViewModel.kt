package com.example.campernavigator.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.hardware.camera2.CameraManager
import com.example.campernavigator.ui.ar.ArSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.campernavigator.NavigatorRuntime
import com.example.campernavigator.model.VehicleProfile
import com.example.campernavigator.model.VehicleType
import com.example.campernavigator.model.RoutingMode
import java.io.File
import com.example.campernavigator.service.CameraSignReport
import com.example.campernavigator.service.DownloadState
import com.example.campernavigator.service.MapDownloadManager
import com.example.campernavigator.service.RoadContext
import com.example.campernavigator.service.RoadSpeedLimit
import com.example.campernavigator.service.SignPlaceSelector
import com.example.campernavigator.service.Route
import com.example.campernavigator.service.RouteChoice
import com.example.campernavigator.service.RouteChoiceState
import com.example.campernavigator.service.RoutingService
import com.example.campernavigator.service.SpeedLimitInfo
import com.example.campernavigator.service.SearchResult
import com.example.campernavigator.service.SearchService
import com.example.campernavigator.service.SpeedLimitResolver
import com.example.campernavigator.service.SpeedLimitSource
import com.example.campernavigator.service.TrafficEvent
import com.example.campernavigator.worker.MapImportWorker
import com.example.campernavigator.worker.VehicleImportWorker
import com.example.campernavigator.data.DestinationEntity
import com.example.campernavigator.data.DestinationDao
import com.example.campernavigator.data.SearchRepository
import com.example.campernavigator.data.TrafficRepository
import com.example.campernavigator.service.DemoSpeedProfile
import com.example.campernavigator.service.GraphHopperEngine
import com.example.campernavigator.service.LocationProvider
import com.example.campernavigator.util.ConnectionStatus
import com.example.campernavigator.util.ConnectivityObserver
import com.example.campernavigator.util.VehiclePackInfo
import com.example.campernavigator.util.FileLogger
import com.example.campernavigator.service.VehicleManager
import com.example.campernavigator.service.VoiceService
import com.example.campernavigator.util.GeoUtil
import com.example.campernavigator.util.LastPositionStore
import com.example.campernavigator.util.SpeedLimitStore
import com.example.campernavigator.util.LocalTileRegistry
import com.example.campernavigator.country.CountryPackStore
import com.example.campernavigator.country.CountryTiles
import com.example.campernavigator.country.TrafficRules
import com.example.campernavigator.util.MBTilesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds

enum class NavigationUiMode {
    HOME,
    FULLSCREEN
}

/** Rules card at a border: before the crossing on the route, or when the position changes country. */
data class BorderNotice(
    val country: String,
    val countryName: String,
    /** "Grenze nach Österreich in 2,4 km" or "Willkommen in Österreich" */
    val headline: String,
    /** Vehicle classes the limits apply to, e.g. "Pkw / Wohnmobil bis 3,5 t / Gespann" */
    val speedLabel: String?,
    /** Legal limits in km/h (null: none or unknown) */
    val speedUrban: Int?,
    val speedRural: Int?,
    val speedExpressway: Int?,
    val speedMotorway: Int?,
    val speedNote: String?,
    /** The most important notices for the vehicle */
    val notices: List<BorderNoticeLine>,
    /** null without traffic rules in the country pack */
    val emergencyNumber: String?,
    /** "Stand 2026-12 · ungeprüft" or "Keine Verkehrsregeln im Länderpaket." */
    val footer: String,
)

/** One notice of a [BorderNotice]; [category] picks the symbol (toll, winter, alcohol, …). */
data class BorderNoticeLine(val category: String, val title: String, val text: String)

/** An installed country pack as the map management shows it. */
data class CountryInfo(
    val code: String,
    val name: String,
    val version: String,
    val sizeBytes: Long,
    val rulesDataAsOf: String?,
    val loaded: Boolean,
)

data class MapUiState(
    val currentRoute: Route? = null,
    /** Choice before the start: the recommended route and its alternatives; empty while navigating or without a route. */
    val routeChoices: List<RouteChoice> = emptyList(),
    /** Index of [currentRoute] in [routeChoices]. */
    val selectedRouteIndex: Int = 0,
    /** Alternatives to the recommended route are still being searched. */
    val isSearchingAlternatives: Boolean = false,
    val selectedVehicle: VehicleProfile = VehicleProfile("Standard Camper", VehicleType.CAMPER, 3.2, 2.3, 6.0, 3.5,
        VehiclePackInfo.DEFAULT_TRAILER_LENGTH, VehiclePackInfo.DEFAULT_TRAILER_WEIGHT),
    val isLoading: Boolean = false,
    val loadingMessage: String? = null,
    val downloadState: DownloadState = DownloadState.Idle,
    val installedRegionIds: Set<String> = emptySet(),
    /** Installed country packs, for the map management. */
    val installedCountries: List<CountryInfo> = emptyList(),
    /** Bytes of map data from app versions before country packs (files/routing), 0 if none. */
    val legacyMapBytes: Long = 0L,
    /** Short notice over the map (e.g. a better route was found), cleared after a few seconds. */
    val routeNotice: String? = null,
    /** Traffic rules card at a border crossing. */
    val borderNotice: BorderNotice? = null,
    /** All rules of a country, shown on request ("Alle Regeln"). */
    val rulesDetail: TrafficRules? = null,
    val searchResults: List<SearchResult> = emptyList(),
    val startPoint: LatLng? = null,
    val destinationPoint: LatLng? = null,
    val waypoints: List<LatLng> = emptyList(),
    val activeRegionId: String? = null,
    val isNavigating: Boolean = false,
    val isGuidanceActive: Boolean = false,
    val isNorthUp: Boolean = false,
    val showErrorDialog: String? = null,
    val currentAltitude: Double? = null,
    val currentStreetName: String? = null,
    val currentInstruction: String? = null,
    val currentInstructionSign: Int? = null,
    val snappedLocation: LatLng? = null,
    val rawLocation: LatLng? = null,
    val currentBearing: Float = 0f,
    val currentSpeed: Float = 0f,
    val currentSpeedLimit: Int? = null,
    /** Where [currentSpeedLimit] comes from: map database or a sign recognised by the camera (wins). */
    val speedLimitSource: SpeedLimitSource = SpeedLimitSource.NONE,
    val isAdvisorySpeed: Boolean = false,
    val suggestedZoom: Double? = null,
    val remainingDistance: Double? = null,
    val remainingTime: Long? = null,
    val distanceToNextInstruction: Double? = null,
    val nextSpeedLimit: Int? = null,
    /** [nextSpeedLimit] is a legal default estimated by the map builder, not a signposted limit. */
    val isNextSpeedLimitEstimated: Boolean = false,
    val distanceToNextSpeedLimit: Double? = null,
    val favorites: List<SearchResult> = emptyList(),
    val recentDestinations: List<SearchResult> = emptyList(),
    val supportedEncodedValues: List<String> = emptyList(),
    val showPois: Boolean = true,
    val showBuildings: Boolean = true,
    val isAutoZoomEnabled: Boolean = true,
    val hasTrailer: Boolean = false,
    val isMphEnabled: Boolean = false,
    val mapMode: MapMode = MapMode.AUTO,
    val isNightMode: Boolean = false,
    val homeAddress: SearchResult? = null,
    val activeVehicleId: String? = null,
    val availableCameras: List<String> = emptyList(),
    val selectedCameraId: String? = null,
    val campingResults: List<SearchResult> = emptyList(),
    val isCampingSearchLoading: Boolean = false,
    val pendingCampingSite: SearchResult? = null,
    val trafficEvents: List<TrafficEvent> = emptyList(),
    val isLocationDetermined: Boolean = false,
    val isMapReady: Boolean = false,
    val isInitialZoomPerformed: Boolean = false,
    val forceExitSplash: Boolean = false,
    val isOffline: Boolean = false,
    val onlineMapUnavailable: Boolean = false,
    val onlineTilesReady: Boolean = false,
    val isValidatingFile: Boolean = false,
    val fileValidationError: String? = null,
    val lastRoutePointIndex: Int = 0,
    val isDemoMode: Boolean = false,
    val suggestedTilt: Double? = null,
    val isMinorRecalculation: Boolean = false,
    val routeProjection: LatLng? = null,
    val isSnappedToRoute: Boolean = false,
    val satelliteCount: Int? = null,
    val showResumeNavigationDialog: Boolean = false,
    val savedNavigationDestination: SearchResult? = null,
    val savedWaypoints: List<LatLng> = emptyList(),
    val hasLocalTiles: Boolean = false,
    val localMBTilesPath: String? = null,
    val tilesRegionId: String? = null,
    val isTransitioningFromDemo: Boolean = false,
    val currentManeuverStreet: String? = null,
    /** Location of the next maneuver (currentInstruction). */
    val currentManeuverLocation: LatLng? = null,
    val currentRoundaboutExit: Int? = null,
    val upcomingInstructionSign: Int? = null,
    val upcomingManeuverStreet: String? = null,
    val upcomingInstruction: String? = null,
    val upcomingRoundaboutExit: Int? = null,
    val isPowerSaveModeEnabled: Boolean = false,
    val routingMode: RoutingMode = RoutingMode.FASTEST,
    val installedVehicleIds: Set<String> = emptySet(),
    val vehicleImportState: DownloadState = DownloadState.Idle,
	val navigationUiMode: NavigationUiMode = NavigationUiMode.HOME,
    val isCameraTracking: Boolean = true,
    val demoSpeedFactor: Int = 1,
    val arSettings: ArSettings = ArSettings()
)

enum class MapMode { DAY, NIGHT, AUTO }

private const val DEMO_TICK_MS = 250L
private const val DEMO_MAX_TURN_DEG_PER_S = 120f
private const val ROUTE_SEARCH_WINDOW = 200

/** Sent by HailoVision (device/brcm/rpi5/hailo/vision) for a confirmed speed limit sign; "speed" 0 = end of limit. */
private const val ACTION_CAMERA_SPEED_LIMIT = "com.asiks.hailovision.action.SPEED_LIMIT"
/** Only HailoVision holds it, so no other app can fake a sign. */
private const val PERMISSION_CAMERA_SPEED_LIMIT = "com.asiks.hailovision.permission.SEND_SPEED_LIMIT"
private const val ROAD_INFO_INTERVAL_MS = 1000L
private const val NEXT_SPEED_LIMIT_LOOKAHEAD_M = 2000.0
/** Distance before a border on the route at which its rules are shown and spoken. */
private const val BORDER_ANNOUNCE_M = 3000.0
private const val BORDER_CHECK_INTERVAL_MS = 3000L
/** After an announcement on the route, entering that country only changes the headline. */
private const val BORDER_ANNOUNCED_VALID_MS = 30 * 60_000L
private const val BORDER_NOTICE_VISIBLE_MS = 60_000L
private const val BORDER_NOTICES_SHOWN = 3

data class SnapResult(val position: LatLng, val bearing: Float, val isSnapped: Boolean)

class MapViewModel(
    private var routingService: RoutingService,
    private val mapDownloadManager: MapDownloadManager,
    private val graphHopperEngine: GraphHopperEngine,
    private val searchRepository: SearchRepository,
    private val voiceService: VoiceService? = null,
    private val destinationDao: DestinationDao? = null,
    private val trafficRepository: TrafficRepository? = null,
    private val connectivityObserver: ConnectivityObserver? = null,
    private val vehicleManager: VehicleManager,
    private val locationProvider: LocationProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(MapUiState())
    val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

    private var lastSpokenInstructionIndex = -1
    private var wasCurrentInstructionSpoken = false
    private var searchJob: Job? = null
    private var campingSearchJob: Job? = null
    private val MAX_ALLOWED_ZOOM = 19.0
    private var isInitializingGraphHopper = false

    private var lastRoutePointIndex = 0
    private var lastGpsUpdateMillis = 0L
    private var simulationJob: Job? = null
    
    private val PREFS_NAME = NavigatorRuntime.PREFS_NAME
    private val KEY_NORTH_UP = "is_north_up"
    private val KEY_POWER_SAVE = "power_save"
    private val KEY_AUTO_ZOOM = "auto_zoom"
    private val KEY_POIS = "show_pois"
    private val KEY_BUILDINGS = "show_buildings"
    private val KEY_MPH = "is_mph"
    private val KEY_MAP_MODE = "map_mode"
    private val KEY_ROUTING_MODE = "routing_mode"
    private val KEY_DEMO_SPEED_FACTOR = "demo_speed_factor"
    private val KEY_AR_ENABLED = "ar_enabled"
    private val KEY_AR_ALWAYS = "ar_always_show"
    private val KEY_AR_HEIGHT = "ar_camera_height_m"
    private val KEY_AR_PITCH = "ar_pitch_deg"
    private val KEY_AR_HFOV = "ar_hfov_deg"
    private val KEY_AR_YAW = "ar_yaw_deg"
    private val KEY_ACTIVE_VEHICLE = NavigatorRuntime.KEY_ACTIVE_VEHICLE
    private val KEY_TRAILER = NavigatorRuntime.KEY_TRAILER
    private val KEY_ACTIVE_REGION = NavigatorRuntime.KEY_ACTIVE_REGION

    private var isLocationTrackingActive = false

    private var lastRealFix: LatLng? = null
    private var lastPositionSaveMillis = 0L
    private val positionSaveIntervalMs = 60_000L

    private val shutdownReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lastRealFix?.let { LastPositionStore.save(graphHopperEngine.context, it, sync = true) }
            saveSpeedLimitState(sync = true)
        }
    }

    /** Saves the speed limit state next to the last position; a demo drive is not saved, like its positions. */
    private fun saveSpeedLimitState(sync: Boolean) {
        if (_uiState.value.isDemoMode) return
        val ctx = graphHopperEngine.context
        speedLimitResolver.snapshot(fallbackPosition = lastRealFix ?: LastPositionStore.load(ctx))
            ?.let { SpeedLimitStore.save(ctx, it, sync) }
    }

    // Speed limit: path 1 = map database, path 2 = camera (Hailo-8). Only touched on the main thread.
    private val speedLimitResolver = SpeedLimitResolver()
    // Street and map limit at the current position, refreshed on a worker thread at most every second.
    @Volatile private var roadStreet: String? = null
    @Volatile private var roadMapLimit: RoadSpeedLimit? = null
    @Volatile private var roadContext: RoadContext? = null
    @Volatile private var roadInfoMillis = 0L

    private val cameraSpeedLimitReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val report = CameraSignReport.fromIntent(intent) ?: return
            val road = roadContext
            val choice = SignPlaceSelector.choose(report, road)
            FileLogger.log("SpeedLimit: camera sign ${report.describe()} -> " +
                "${SignPlaceSelector.value(choice.apply)}, exit ${SignPlaceSelector.value(choice.pendingExit)} " +
                "(${choice.reason}; road ${road?.roadClass} ${road?.ref}, exit nearby ${road?.exitNearby})")
            choice.apply?.let { speedLimitResolver.onCameraSign(it) }
            choice.pendingExit?.let { speedLimitResolver.onPendingExitSign(it) }
            speedLimitResolver.takeEvent()?.let { FileLogger.log("SpeedLimit: $it") }
            _uiState.update { publishSpeedLimit(it) }
        }
    }

    /** Street and map limit at [position]; suspends on the routing index, so call it off the main thread. */
    private suspend fun refreshRoadInfo(position: LatLng) {
        val now = System.currentTimeMillis()
        if (now - roadInfoMillis < ROAD_INFO_INTERVAL_MS) return
        roadInfoMillis = now
        if (_uiState.value.activeRegionId == null) {
            roadStreet = null
            roadMapLimit = null
            roadContext = null
            return
        }
        roadStreet = routingService.getStreetName(position)
        roadMapLimit = routingService.getSpeedLimit(position)
        roadContext = routingService.getRoadContext(position)
    }

    /** Feeds the position into the speed limit logic. [routeLimit] is the limit of the route segment, if navigating. */
    private fun applySpeedLimit(state: MapUiState, position: LatLng, routeLimit: SpeedLimitInfo?): MapUiState {
        val road = roadMapLimit
        val limit = routeLimit?.speed ?: road?.speed
        val estimated = if (routeLimit != null) routeLimit.estimated else road?.estimated == true
        speedLimitResolver.onPosition(position, roadStreet, limit, estimated)
        speedLimitResolver.takeClearReason()?.let { FileLogger.log("SpeedLimit: camera value dropped ($it)") }
        speedLimitResolver.takeEvent()?.let { FileLogger.log("SpeedLimit: $it") }
        return publishSpeedLimit(state)
    }

    private fun publishSpeedLimit(state: MapUiState): MapUiState {
        val r = speedLimitResolver.resolve()
        if (state.currentSpeedLimit == r.limit && state.speedLimitSource == r.source) return state
        return state.copy(currentSpeedLimit = r.limit, speedLimitSource = r.source, isAdvisorySpeed = false)
    }

    private fun checkInitialNetworkStatus(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val activeNetwork = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            false
        }
    }

    private fun setupFallbackAssets() {
        try {
            val context = graphHopperEngine.context
            val fallbackFile = File(context.filesDir, "fallback_marienplatz.mbtiles")
            // Nach einem App-Update neu extrahieren, damit eine aktualisierte gebuendelte Karte wirksam wird
            val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            if (!fallbackFile.exists() || fallbackFile.lastModified() < installedAt) {
                val assetList = context.assets.list("") ?: emptyArray()
                val mbtilesAsset = assetList.find { it.endsWith(".mbtiles", ignoreCase = true) }
                if (mbtilesAsset != null) {
                    val tmpFile = File(context.filesDir, "fallback_marienplatz.mbtiles.tmp")
                    context.assets.open(mbtilesAsset).use { input ->
                        tmpFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (!tmpFile.renameTo(fallbackFile)) {
                        tmpFile.delete()
                        throw java.io.IOException("Could not replace $fallbackFile")
                    }
                    FileLogger.log("MapViewModel: Extracted bundled fallback MBTiles $mbtilesAsset")
                }
            }
            if (fallbackFile.exists()) {
                LocalTileRegistry.register("fallback", fallbackFile.absolutePath)
                LocalTileRegistry.register("marienplatz", fallbackFile.absolutePath)
            }
        } catch (e: Exception) {
            FileLogger.log("MapViewModel: Fallback asset check: ${e.message}")
        }
    }

    // Keine lokalen Kartendaten und online nichts abrufbar (kein Netz oder Kartenserver nicht erreichbar)
    private val forceFallbackMarienplatz: Boolean
        get() {
            val hasLocalData = NavigatorRuntime.findWarmRegionId(graphHopperEngine.context) != null
            val state = _uiState.value
            return !hasLocalData && (state.isOffline || state.onlineMapUnavailable) && lastRealFix == null
        }

    /** Marienplatz wenn keine Kartendaten verfuegbar sind, sonst zuletzt gespeicherte Position (bis zum ersten Fix). */
    private fun applyStartPosition() {
        if (lastRealFix != null) return
        val position = if (forceFallbackMarienplatz) {
            LastPositionStore.DEFAULT
        } else {
            LastPositionStore.load(graphHopperEngine.context)
        }
        _uiState.update {
            if (it.rawLocation == position && it.snappedLocation == position) it
            else it.copy(rawLocation = position, snappedLocation = position)
        }
    }

    fun setOnlineMapUnavailable(unavailable: Boolean) {
        if (_uiState.value.onlineMapUnavailable == unavailable) return
        FileLogger.log("MapViewModel: onlineMapUnavailable=$unavailable")
        _uiState.update { it.copy(onlineMapUnavailable = unavailable) }
        applyStartPosition()
    }

    init {
        // 1. Initial network status check before initial Compose frame renders
        val initialOffline = !checkInitialNetworkStatus(graphHopperEngine.context)
        _uiState.update { it.copy(isOffline = initialOffline) }

        setupFallbackAssets()

        // 2. Scan all available data
        refreshInstalledRegions()
        vehicleManager.cleanUpOrphanedFolders()
        refreshInstalledVehicles()
        refreshAvailableCameras()

        // 3. Load settings (including active vehicle)
        loadSettings()

        // 4. Start from last saved position (or default) until the first real fix arrives
        // Wenn keine Kartendaten lokal vorhanden sind und online keine Daten abgerufen werden können (offline),
        // wird immer Marienplatz angezeigt, unabhängig von realer oder zuletzt gespeicherter GPS-Position.
        val hasLocalData = NavigatorRuntime.findWarmRegionId(graphHopperEngine.context) != null
        val startPosition = if (forceFallbackMarienplatz) {
            LastPositionStore.DEFAULT.also {
                FileLogger.log("MapViewModel: No local map data and offline -> forcing start position to Marienplatz")
            }
        } else {
            LastPositionStore.load(graphHopperEngine.context)
        }

        FileLogger.log("MapViewModel: Start position $startPosition (Offline=$initialOffline, HasLocalData=$hasLocalData)")
        _uiState.update { it.copy(
            rawLocation = startPosition,
            snappedLocation = startPosition,
            isLocationDetermined = true
        ) }

        // 4b. Last speed limit (camera sign / map), shown again until the position says otherwise
        if (!forceFallbackMarienplatz) {
            SpeedLimitStore.load(graphHopperEngine.context)?.let { saved ->
                speedLimitResolver.restore(saved)
                _uiState.update { publishSpeedLimit(it) }
                FileLogger.log("SpeedLimit: restored ${speedLimitResolver.resolve()} " +
                    "(camera ${saved.cameraLimit}, ${saved.cameraDrivenM.toInt()} m after the sign)")
            }
        }
        graphHopperEngine.context.applicationContext.registerReceiver(
            shutdownReceiver,
            IntentFilter(Intent.ACTION_SHUTDOWN),
            Context.RECEIVER_NOT_EXPORTED
        )
        graphHopperEngine.context.applicationContext.registerReceiver(
            cameraSpeedLimitReceiver,
            IntentFilter(ACTION_CAMERA_SPEED_LIMIT),
            PERMISSION_CAMERA_SPEED_LIMIT,
            null,
            Context.RECEIVER_EXPORTED
        )

        startLocationTracking()

        // AUTO-LOAD MAP: If a finished map "MapPack_..." exists, load it immediately
        viewModelScope.launch {
            delay(1000)
            val regionToLoad = NavigatorRuntime.findWarmRegionId(graphHopperEngine.context)
            if (regionToLoad != null && uiState.value.activeRegionId == null) {
                FileLogger.log("MapViewModel: Auto-loading discovered map: $regionToLoad")
                loadRegion(regionToLoad)
            }
        }

        viewModelScope.launch {
            connectivityObserver?.observe()?.collect { status ->
                val offline = status != ConnectionStatus.Available
                _uiState.update {
                    if (it.isOffline == offline) it else it.copy(isOffline = offline, onlineMapUnavailable = false)
                }
                applyStartPosition()
            }
        }

        // Lokal starten; sobald Karte fertig und Netz da ist, einmalig auf "online nachladen" schalten.
        viewModelScope.launch {
            while (!(_uiState.value.isMapReady && !_uiState.value.isOffline)) delay(500)
            delay(1500)
            if (_uiState.value.isOffline) {
                // Netz war nur kurz da: erneut warten.
                while (!(_uiState.value.isMapReady && !_uiState.value.isOffline)) delay(500)
            }
            FileLogger.log("MapViewModel: Network available -> loading online tiles on top of local map")
            _uiState.update { it.copy(onlineTilesReady = true) }
        }

        // --- Import observer (cleanup) ---
        viewModelScope.launch {
            val wm = WorkManager.getInstance(graphHopperEngine.context)
            wm.getWorkInfosByTagFlow("map_import").collect { workInfos ->
                // We take ONLY the ONE WorkInfo that is currently active or finished last
                val activeWork = workInfos.find { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                    ?: workInfos.maxByOrNull { it.id.toString() } ?: return@collect
                
                when (activeWork.state) {
                    WorkInfo.State.RUNNING -> {
                        val progress = activeWork.progress.getInt(MapImportWorker.KEY_PROGRESS, 0)
                        _uiState.update { it.copy(downloadState = DownloadState.Processing(progress)) }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        if (_uiState.value.downloadState !is DownloadState.Completed) {
                            val id = activeWork.outputData.getString(MapImportWorker.KEY_DISCOVERED_ID)
                            // Only load if ID is present (ghost workers return no ID)
                            if (id != null && !id.startsWith("tmp_") && !id.contains("stream_")) {
                                FileLogger.log("MapViewModel: Import Success for $id")
                                _uiState.update { it.copy(downloadState = DownloadState.Completed) }
                                launch { delay(3000); _uiState.update { it.copy(downloadState = DownloadState.Idle) } }
                                countriesChanged()
                            } else {
                                FileLogger.log("MapViewModel: Ignored ghost worker success signal.")
                            }
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val error = activeWork.outputData.getString(MapImportWorker.KEY_ERROR_MESSAGE)
                        _uiState.update { it.copy(downloadState = DownloadState.Error(error ?: "Fehler")) }
                    }
                    WorkInfo.State.CANCELLED -> {
                        FileLogger.log("MapViewModel: Import was CANCELLED by user.")
                        // We leave the "cancelled" status for a short moment
                        _uiState.update { it.copy(downloadState = DownloadState.Cancelling) }
                        launch {
                            delay(3000)
                            _uiState.update { it.copy(downloadState = DownloadState.Idle) }
                        }
                    }
                    else -> {
                        // For all other states (e.g. BLOCKED) go to Idle
                        if (activeWork.state.isFinished && activeWork.state != WorkInfo.State.SUCCEEDED && activeWork.state != WorkInfo.State.FAILED) {
                            _uiState.update { it.copy(downloadState = DownloadState.Idle) }
                        }
                    }
                }
            }
        }

        // --- Vehicle Import observer ---
        viewModelScope.launch {
            val wm = WorkManager.getInstance(graphHopperEngine.context)
            wm.getWorkInfosByTagFlow("vehicle_import").collect { workInfos ->
                val activeWork = workInfos.find { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                    ?: workInfos.maxByOrNull { it.id.toString() } ?: return@collect
                
                when (activeWork.state) {
                    WorkInfo.State.RUNNING -> {
                        val progress = activeWork.progress.getInt(VehicleImportWorker.KEY_PROGRESS, 0)
                        _uiState.update { it.copy(vehicleImportState = DownloadState.Processing(progress)) }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        if (_uiState.value.vehicleImportState !is DownloadState.Completed) {
                            val id = activeWork.outputData.getString(VehicleImportWorker.KEY_DISCOVERED_ID)
                            if (id != null && !id.startsWith("tmp_")) {
                                FileLogger.log("MapViewModel: Vehicle Import Success for $id")
                                _uiState.update { it.copy(vehicleImportState = DownloadState.Completed) }
                                refreshInstalledVehicles()
                                launch { delay(3000); _uiState.update { it.copy(vehicleImportState = DownloadState.Idle) } }
                                loadVehicle(id, adoptTrailer = true)
                            }
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val error = activeWork.outputData.getString(VehicleImportWorker.KEY_ERROR_MESSAGE)
                        _uiState.update { it.copy(vehicleImportState = DownloadState.Error(error ?: "Fehler")) }
                    }
                    WorkInfo.State.CANCELLED -> {
                        FileLogger.log("MapViewModel: Vehicle Import was CANCELLED by user.")
                        _uiState.update { it.copy(vehicleImportState = DownloadState.Cancelling) }
                        launch {
                            delay(3000)
                            _uiState.update { it.copy(vehicleImportState = DownloadState.Idle) }
                        }
                    }
                    else -> {
                        if (activeWork.state.isFinished && activeWork.state != WorkInfo.State.SUCCEEDED && activeWork.state != WorkInfo.State.FAILED) {
                            _uiState.update { it.copy(vehicleImportState = DownloadState.Idle) }
                        }
                    }
                }
            }
        }

        // SPLASH SCREEN TIMEOUT: Fallback, falls GPS oder Map-Ready hängen
        viewModelScope.launch {
            // Wenn offline, brechen wir den Splash-Screen viel früher ab
            var elapsed = 0L
            val maxWait = 10000L
            while (elapsed < maxWait && !(_uiState.value.isLocationDetermined && _uiState.value.isMapReady) && !_uiState.value.forceExitSplash) {
                val step = 500L
                delay(step)
                elapsed += step
                if (_uiState.value.isOffline && elapsed >= 2500L) break
            }
            
            if (!_uiState.value.isLocationDetermined || !_uiState.value.isMapReady) {
                FileLogger.log("MapViewModel: Splash timeout reached (Offline=${_uiState.value.isOffline}). Forcing exit.")
                _uiState.update { it.copy(
                    isLocationDetermined = true, 
                    isInitialZoomPerformed = true, 
                    forceExitSplash = true,
                    isMapReady = true // Sicherstellen, dass die UI reagiert
                ) }
            }
        }
    }

    private fun DestinationEntity.toSearchResult() = SearchResult(name, description, LatLng(latitude, longitude))

    private fun loadSettings() {
        val prefs = graphHopperEngine.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeVehicleId = prefs.getString(KEY_ACTIVE_VEHICLE, null)
        
        _uiState.update { it.copy(
            isNorthUp = prefs.getBoolean(KEY_NORTH_UP, false),
            hasTrailer = prefs.getBoolean(KEY_TRAILER, false),
            isPowerSaveModeEnabled = prefs.getBoolean(KEY_POWER_SAVE, false),
            isAutoZoomEnabled = prefs.getBoolean(KEY_AUTO_ZOOM, true),
            showPois = prefs.getBoolean(KEY_POIS, true),
            showBuildings = prefs.getBoolean(KEY_BUILDINGS, true),
            isMphEnabled = prefs.getBoolean(KEY_MPH, false),
            mapMode = MapMode.valueOf(prefs.getString(KEY_MAP_MODE, MapMode.AUTO.name) ?: MapMode.AUTO.name),
            routingMode = RoutingMode.valueOf(prefs.getString(KEY_ROUTING_MODE, RoutingMode.FASTEST.name) ?: RoutingMode.FASTEST.name),
            demoSpeedFactor = prefs.getInt(KEY_DEMO_SPEED_FACTOR, 1),
            arSettings = ArSettings().let { d -> d.copy(
                enabled = prefs.getBoolean(KEY_AR_ENABLED, d.enabled),
                alwaysShow = prefs.getBoolean(KEY_AR_ALWAYS, d.alwaysShow),
                cameraHeightM = prefs.getFloat(KEY_AR_HEIGHT, d.cameraHeightM),
                pitchDeg = prefs.getFloat(KEY_AR_PITCH, d.pitchDeg),
                hfovDeg = prefs.getFloat(KEY_AR_HFOV, d.hfovDeg),
                yawDeg = prefs.getFloat(KEY_AR_YAW, d.yawDeg)
            ) }
        ) }

        if (activeVehicleId != null) {
            loadVehicle(activeVehicleId)
        }
    }

    private fun saveSetting(key: String, value: Any) {
        val prefs = graphHopperEngine.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            when (value) {
                is Boolean -> putBoolean(key, value)
                is String -> putString(key, value)
                is Int -> putInt(key, value)
                is Float -> putFloat(key, value)
            }
            apply()
        }
    }

    fun startLocationTracking() {
        if (isLocationTrackingActive) return
        try {
            locationProvider.startLocationUpdates { location -> 
                updateUserLocation(location) 
                // Satellitenzahl aus dem Provider synchronisieren
                _uiState.update { it.copy(satelliteCount = locationProvider.getSatelliteCount()) }
            }
            isLocationTrackingActive = true
        } catch (e: Exception) {
            FileLogger.log("MapViewModel: Error starting location updates: ${e.message}", "ERROR")
        }
    }

    fun updateUserLocation(location: Location) {
        if (simulationJob?.isActive == true) {
            // The demo drive replaces the real position while it runs.
            return
        }
        if (forceFallbackMarienplatz) {
            // Ignoriere echte GPS-Updates, wenn keine lokalen Kartendaten vorhanden und offline,
            // damit die Karte fest auf Marienplatz fixiert bleibt und Kacheln dort geladen werden.
            return
        }
        val isFirstFix = lastRealFix == null
        if (isFirstFix) {
            FileLogger.log("MapViewModel: FIRST FIX from ${location.provider}")
            _uiState.update { it.copy(isLocationDetermined = true) }
        }
        lastGpsUpdateMillis = System.currentTimeMillis()
        
        // CRASH-FIX: Normalize bearing value for Pi 5 HAL (must be [0, 360))
        val safeBearing = GeoUtil.normalizeBearing(location.bearing)

        val rawLatLng = LatLng(location.latitude, location.longitude)
        lastRealFix = rawLatLng
        // Backup for power loss without an ACTION_SHUTDOWN broadcast (save immediately on first fix or every 10s)
        if (isFirstFix || lastGpsUpdateMillis - lastPositionSaveMillis > 10_000L) {
            lastPositionSaveMillis = lastGpsUpdateMillis
            LastPositionStore.save(graphHopperEngine.context, rawLatLng, sync = true)
            saveSpeedLimitState(sync = true)
        }
        
        viewModelScope.launch(Dispatchers.Default) {
            val isActive = _uiState.value.activeRegionId != null && !_uiState.value.isLoading
            val snapResult = if (isActive) {
                SnapResult(routingService.snapToRoad(rawLatLng), safeBearing, false)
            } else SnapResult(rawLatLng, safeBearing, false)
            refreshRoadInfo(snapResult.position)

            withContext(Dispatchers.Main) {
                // ALTITUDE FILTER: We ignore jumps to exactly 0.0m (often sign of lost 3D fix)
                val newAlt = if (location.altitude != 0.0) {
                    Math.round(location.altitude / 10.0) * 10.0
                } else {
                    _uiState.value.currentAltitude // Keep last known altitude
                }

                _uiState.update { it.copy(
                    snappedLocation = snapResult.position,
                    rawLocation = rawLatLng,
                    currentBearing = snapResult.bearing,
                    currentSpeed = location.speed,
                    currentAltitude = newAlt
                ) }
                if (_uiState.value.isNavigating) {
                    updateRouteProgress(snapResult.position)
                    checkNavigationInstructions(snapResult.position)
                } else {
                    _uiState.update { applySpeedLimit(it, snapResult.position, null) }
                }
                checkBorder(snapResult.position)
            }
        }
    }

    private fun checkNavigationInstructions(location: LatLng) {
        val route = _uiState.value.currentRoute ?: return
        val instructions = route.instructions
        if (instructions.isEmpty()) return
        val nextIndex = lastSpokenInstructionIndex + 1
        if (nextIndex >= instructions.size) return
        val nextManeuver = instructions[nextIndex]
        val dist = calculateDistance(location, nextManeuver.location)
        if (dist < 70.0 && !wasCurrentInstructionSpoken) {
            voiceService?.speak(nextManeuver.text)
            wasCurrentInstructionSpoken = true
        }
        if (dist < 20.0) {
            lastSpokenInstructionIndex = nextIndex
            wasCurrentInstructionSpoken = false
        }
    }

    fun updateNightMode(isNight: Boolean) { if (_uiState.value.isNightMode != isNight) _uiState.update { it.copy(isNightMode = isNight) } }
    fun onNavigationCameraReady() { if (!_uiState.value.isNavigating || _uiState.value.isGuidanceActive) return; _uiState.update { it.copy(isGuidanceActive = true) } }
    fun toggleMapOrientation() { val newValue = !_uiState.value.isNorthUp; _uiState.update { it.copy(isNorthUp = newValue) }; saveSetting(KEY_NORTH_UP, newValue) }
    
    private var routeJob: Job? = null

    fun calculateRoute(start: LatLng, end: LatLng, waypoints: List<LatLng> = emptyList()) {
        // The latest request wins: a superseded calculation must not overwrite the newer route.
        routeJob?.cancel()
        cancelAlternatives()
        routeJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = "Berechne Route...") }
            try {
                val route = routingService.calculateRoute(start, end, _uiState.value.selectedVehicle, _uiState.value.hasTrailer, waypoints)
                _uiState.update { it.copy(currentRoute = route, isLoading = false, destinationPoint = end, waypoints = waypoints) }
                // alternatives only for the choice before the start (with waypoints too: they keep them)
                if (route != null && !_uiState.value.isNavigating) searchAlternatives(route)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, showErrorDialog = e.message) }
            }
        }
    }

    private var alternativesJob: Job? = null

    /** Shows [best] as the recommended route and adds alternatives as the search finds them. */
    private fun searchAlternatives(best: Route) {
        alternativesJob?.cancel()
        val initial = RouteChoiceState.of(best, _uiState.value.selectedVehicle.weight)
        _uiState.update { it.copy(routeChoices = initial.choices, selectedRouteIndex = initial.selected, isSearchingAlternatives = true) }
        val service = routingService
        alternativesJob = viewModelScope.launch {
            try {
                val found = service.alternatives(best) { alternatives -> publishChoices(best, alternatives) }
                publishChoices(best, found)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLogger.log("MapViewModel: alternatives failed: ${e.message}", "WARN")
            } finally {
                _uiState.update { if (it.routeChoices.firstOrNull()?.route === best) it.copy(isSearchingAlternatives = false) else it }
            }
        }
    }

    /** New alternatives for [best], if its choice is still shown; the selected route stays selected if it is still in it. */
    private fun publishChoices(best: Route, alternatives: List<Route>) {
        _uiState.update { s ->
            if (s.isNavigating) return@update s
            val next = RouteChoiceState(s.routeChoices, s.selectedRouteIndex).withAlternatives(best, alternatives, s.selectedVehicle.weight) ?: return@update s
            s.copy(routeChoices = next.choices, selectedRouteIndex = next.selected, currentRoute = next.selectedRoute)
        }
    }

    private fun cancelAlternatives() {
        alternativesJob?.cancel()
        alternativesJob = null
        _uiState.update { it.copy(routeChoices = emptyList(), selectedRouteIndex = 0, isSearchingAlternatives = false) }
    }

    /** Shows the route [index] of the choice as the route to drive. */
    fun selectRoute(index: Int) {
        _uiState.update { s ->
            if (s.isNavigating) return@update s
            val next = RouteChoiceState(s.routeChoices, s.selectedRouteIndex).select(index) ?: return@update s
            s.copy(selectedRouteIndex = next.selected, currentRoute = next.selectedRoute)
        }
    }

    fun clearRoute() {
        cancelAlternatives()
        stopDemoSimulation()
        lastRoutePointIndex = 0
        _uiState.update { it.copy(currentRoute = null, destinationPoint = null, waypoints = emptyList(), isNavigating = false, isGuidanceActive = false) }
    }
    fun startNavigation() {
        val route = _uiState.value.currentRoute ?: return
        // the selected route is driven; the choice is over
        cancelAlternatives()
        lastSpokenInstructionIndex = -1
        wasCurrentInstructionSpoken = false
        lastRoutePointIndex = 0
        offRoute.reset()
        offRouteAnchor = _uiState.value.snappedLocation
        // the whole route until the first position says more (without a fix the display showed 0 min / 0 km)
        _uiState.update { it.copy(isNavigating = true, isGuidanceActive = true, remainingDistance = route.distance, remainingTime = route.time) }
        if (_uiState.value.isDemoMode) startDemoSimulation()
        else _uiState.value.snappedLocation?.let { updateRouteProgress(it) }
    }

    private val offRoute = OffRouteDetector()
    private var rerouteJob: Job? = null
    /** Where the guidance started or the last reroute was made; null: the first position becomes it. */
    private var offRouteAnchor: LatLng? = null

    /** Off the route ([distanceM] beside it, real positions only): a new route from [position] to the destination. */
    private fun checkOffRoute(position: LatLng, distanceM: Double) {
        val state = _uiState.value
        if (!state.isNavigating || simulationJob?.isActive == true || rerouteJob?.isActive == true) return
        val anchor = offRouteAnchor ?: position.also { offRouteAnchor = it }
        if (!offRoute.update(distanceM, calculateDistance(anchor, position), System.currentTimeMillis())) return
        offRouteAnchor = position
        val destination = state.destinationPoint ?: return
        val route = state.currentRoute ?: return
        val waypoints = waypointsAhead(route, state.waypoints)
        FileLogger.log("MapViewModel: off route (${distanceM.toInt()} m beside it) -> new route, ${waypoints.size} waypoints left")
        rerouteJob = viewModelScope.launch {
            _uiState.update { it.copy(isMinorRecalculation = true, routeNotice = "Route wird neu berechnet …") }
            try {
                val next = routingService.calculateRoute(position, destination, state.selectedVehicle, state.hasTrailer, waypoints)
                if (next != null && _uiState.value.isNavigating) {
                    lastRoutePointIndex = 0
                    lastSpokenInstructionIndex = -1
                    wasCurrentInstructionSpoken = false
                    _uiState.update { it.copy(currentRoute = next, waypoints = waypoints, routeNotice = "Route neu berechnet") }
                    updateRouteProgress(_uiState.value.snappedLocation ?: position)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLogger.log("MapViewModel: new route failed: ${e.message}", "WARN")
                _uiState.update { it.copy(routeNotice = "Neue Route nicht möglich: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isMinorRecalculation = false) }
                launch {
                    delay(5000)
                    _uiState.update { if (it.routeNotice?.startsWith("Route ") == true || it.routeNotice?.startsWith("Neue Route") == true) it.copy(routeNotice = null) else it }
                }
            }
        }
    }

    /** Waypoints the vehicle has not passed yet: their closest route point lies ahead of the current position. */
    private fun waypointsAhead(route: Route, waypoints: List<LatLng>): List<LatLng> {
        if (waypoints.isEmpty()) return waypoints
        val points = route.points
        return waypoints.filter { w ->
            val closest = points.indices.minByOrNull { calculateDistance(points[it], w) } ?: return@filter true
            closest >= lastRoutePointIndex
        }
    }
    fun stopNavigation() {
        cancelAlternatives()
        rerouteJob?.cancel()
        val wasDemo = _uiState.value.isDemoMode
        stopDemoSimulation()
        lastRoutePointIndex = 0
        _uiState.update { it.copy(
            isNavigating = false,
            currentRoute = null,
            currentInstruction = null,
            currentInstructionSign = null,
            currentManeuverLocation = null,
            currentStreetName = null,
            distanceToNextInstruction = null,
            nextSpeedLimit = null,
            distanceToNextSpeedLimit = null,
            remainingDistance = null,
            remainingTime = null,
            routeProjection = null,
            isSnappedToRoute = false,
            // The demo position does not match the real world; fall back to the last real position.
            snappedLocation = if (wasDemo) lastRealFix ?: LastPositionStore.load(graphHopperEngine.context) else it.snappedLocation,
            rawLocation = if (wasDemo) lastRealFix ?: LastPositionStore.load(graphHopperEngine.context) else it.rawLocation,
            currentSpeed = if (wasDemo) 0f else it.currentSpeed
        ) }
    }

    private fun stopDemoSimulation() {
        simulationJob?.cancel()
        simulationJob = null
    }

    /** Drives along the current route with an accelerating, braking vehicle, as if real GPS fixes were received. */
    private fun startDemoSimulation() {
        stopDemoSimulation()
        val route = _uiState.value.currentRoute ?: return
        val points = route.points
        if (points.size < 2) return
        simulationJob = viewModelScope.launch(Dispatchers.Default) {
            val profile = DemoSpeedProfile.build(
                DoubleArray(points.size) { points[it].latitude },
                DoubleArray(points.size) { points[it].longitude },
                route.segmentSpeedKmh
            )
            val lengths = profile.segmentLengths
            var segment = 0
            var offsetInSegment = 0.0
            var position = points[0]
            var shownBearing = bearingBetween(points[0], points[1])
            while (isActive && segment < points.size - 1) {
                val from = points[segment]
                val to = points[segment + 1]
                val segmentLength = lengths[segment]
                val bearing = GeoUtil.normalizeBearing(bearingBetween(from, to))
                if (segmentLength > 0.0) {
                    val f = (offsetInSegment / segmentLength).coerceIn(0.0, 1.0)
                    position = LatLng(
                        from.latitude + (to.latitude - from.latitude) * f,
                        from.longitude + (to.longitude - from.longitude) * f
                    )
                }
                val current = position
                // The demo can run faster than real time to test long routes; speed and distance scale together.
                val timeFactor = _uiState.value.demoSpeedFactor.coerceAtLeast(1)
                val speedMs = profile.speedAt(segment, offsetInSegment) * timeFactor
                // Limit the turn rate so corners do not snap the camera around.
                val maxStep = DEMO_MAX_TURN_DEG_PER_S * DEMO_TICK_MS / 1000f
                var diff = ((bearing - shownBearing + 540f) % 360f) - 180f
                diff = diff.coerceIn(-maxStep, maxStep)
                shownBearing = (shownBearing + diff + 360f) % 360f
                val tickBearing = shownBearing
                refreshRoadInfo(current)
                withContext(Dispatchers.Main) {
                    updateRouteProgress(current) { it.copy(
                        snappedLocation = current,
                        rawLocation = current,
                        currentBearing = tickBearing,
                        currentSpeed = speedMs.toFloat(),
                        isLocationDetermined = true
                    ) }
                    checkNavigationInstructions(current)
                    checkBorder(current)
                }
                delay(DEMO_TICK_MS)
                offsetInSegment += speedMs * DEMO_TICK_MS / 1000.0
                while (segment < points.size - 1) {
                    if (offsetInSegment < lengths[segment]) break
                    offsetInSegment -= lengths[segment]
                    segment++
                }
            }
            if (isActive) {
                withContext(Dispatchers.Main) { stopNavigation() }
            }
        }
    }

    private fun bearingBetween(from: LatLng, to: LatLng): Float {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = Math.sin(dLon) * Math.cos(lat2)
        val x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon)
        return ((Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    private var cachedInstructionRoute: Route? = null
    private var cachedInstructionPointIndex: List<Int> = emptyList()

    /** For each instruction the index of the nearest route point; instructions are ordered along the route. */
    private fun instructionPointIndexFor(route: Route): List<Int> {
        if (cachedInstructionRoute === route) return cachedInstructionPointIndex
        val points = route.points
        var from = 0
        val result = route.instructions.map { instruction ->
            var best = from
            var bestDist = calculateDistance(instruction.location, points[best])
            for (i in from + 1 until points.size) {
                val d = calculateDistance(instruction.location, points[i])
                if (d < bestDist) { bestDist = d; best = i }
            }
            from = best
            best
        }
        cachedInstructionRoute = route
        cachedInstructionPointIndex = result
        return result
    }

    /**
     * Updates remaining distance/time, the route projection and the maneuver shown to the driver.
     * [base] is applied in the same state update, so a position change and its route progress
     * reach the UI as a single emission.
     */
    private fun updateRouteProgress(position: LatLng, base: (MapUiState) -> MapUiState = { it }) {
        val route = _uiState.value.currentRoute
        val points = route?.points
        if (route == null || points == null || points.size < 2) {
            _uiState.update { applySpeedLimit(base(it), position, null) }
            return
        }

        // Project the position onto the route segments, searching forward from the last segment
        // so the progress never jumps back. The projection (not the nearest vertex) keeps the
        // traveled line exactly at the vehicle, however long the route segments are.
        val startSeg = lastRoutePointIndex.coerceIn(0, points.size - 2)
        val endSeg = minOf(points.size - 2, startSeg + ROUTE_SEARCH_WINDOW)
        var bestSeg = startSeg
        var bestFraction = 0.0
        var bestDist = Double.MAX_VALUE
        for (i in startSeg..endSeg) {
            val (fraction, dist) = projectOnSegment(position, points[i], points[i + 1])
            if (dist < bestDist) { bestDist = dist; bestSeg = i; bestFraction = fraction }
        }
        lastRoutePointIndex = bestSeg
        checkOffRoute(position, bestDist)

        val a = points[bestSeg]
        val b = points[bestSeg + 1]
        val projection = LatLng(
            a.latitude + (b.latitude - a.latitude) * bestFraction,
            a.longitude + (b.longitude - a.longitude) * bestFraction
        )

        var remaining = calculateDistance(projection, b)
        for (i in bestSeg + 1 until points.size - 1) remaining += calculateDistance(points[i], points[i + 1])
        val fractionLeft = if (route.distance > 0.0) (remaining / route.distance).coerceIn(0.0, 1.0) else 0.0

        val instructions = route.instructions
        val instructionPointIndex = instructionPointIndexFor(route)
        val nextIdx = instructionPointIndex.indexOfFirst { it > bestSeg }.let { if (it >= 0) it else instructions.size - 1 }
        val next = instructions.getOrNull(nextIdx)
        val following = instructions.getOrNull(nextIdx + 1)

        // Path 1 along the route: limit of the current segment and the next different one ahead.
        val speedLimits = route.speedLimits
        val routeLimitInfo = speedLimits.firstOrNull { bestSeg >= it.startPointIndex && bestSeg < it.endPointIndex }
        val routeLimit = routeLimitInfo?.speed
        var nextLimit: Int? = null
        var nextLimitEstimated = false
        var distanceToNextLimit: Double? = null
        speedLimits.firstOrNull { it.startPointIndex > bestSeg && it.speed != routeLimit }?.let { upcomingLimit ->
            var d = calculateDistance(projection, b)
            for (i in bestSeg + 1 until minOf(upcomingLimit.startPointIndex, points.size - 1)) {
                d += calculateDistance(points[i], points[i + 1])
                if (d > NEXT_SPEED_LIMIT_LOOKAHEAD_M) break
            }
            if (d <= NEXT_SPEED_LIMIT_LOOKAHEAD_M) {
                nextLimit = upcomingLimit.speed
                nextLimitEstimated = upcomingLimit.estimated
                distanceToNextLimit = d
            }
        }

        _uiState.update { state -> applySpeedLimit(base(state), position, routeLimitInfo).copy(
            nextSpeedLimit = nextLimit,
            isNextSpeedLimitEstimated = nextLimitEstimated,
            distanceToNextSpeedLimit = distanceToNextLimit,
            lastRoutePointIndex = bestSeg,
            routeProjection = projection,
            isSnappedToRoute = true,
            remainingDistance = remaining,
            remainingTime = (route.time * fractionLeft).toLong(),
            currentInstruction = next?.text,
            currentInstructionSign = next?.sign,
            currentStreetName = next?.streetName,
            currentManeuverStreet = next?.streetName,
            currentManeuverLocation = next?.location,
            currentRoundaboutExit = next?.roundaboutExit,
            distanceToNextInstruction = next?.let { calculateDistance(position, it.location) },
            upcomingInstruction = following?.text,
            upcomingInstructionSign = following?.sign,
            upcomingManeuverStreet = following?.streetName,
            upcomingRoundaboutExit = following?.roundaboutExit
        ) }
    }

    // ---- border notices (traffic rules of the country ahead / entered) ----------------------------

    private var borderCountry: String? = null
    private var borderCheckMillis = 0L
    private var announcedCrossing: Pair<Route, Int>? = null
    private var announcedCountry: String? = null
    private var announcedAt = 0L
    private var borderNoticeJob: Job? = null

    private fun checkBorder(position: LatLng) {
        if (_uiState.value.activeRegionId == null) return
        val now = System.currentTimeMillis()
        val state = _uiState.value
        val route = state.currentRoute
        // ahead on the route
        if (state.isNavigating && route != null && route.borderCrossings.isNotEmpty()) {
            val idx = lastRoutePointIndex
            val points = route.points
            val next = route.borderCrossings.firstOrNull { it.pointIndex > idx }
            if (next != null && announcedCrossing != (route to next.pointIndex)) {
                var d = calculateDistance(position, points[minOf(idx + 1, points.size - 1)])
                for (i in idx + 1 until minOf(next.pointIndex, points.size - 1)) {
                    d += calculateDistance(points[i], points[i + 1])
                    if (d > BORDER_ANNOUNCE_M) break
                }
                if (d <= BORDER_ANNOUNCE_M) {
                    announcedCrossing = route to next.pointIndex
                    announcedCountry = next.to
                    announcedAt = now
                    showBorderNotice(next.to, aheadM = d)
                }
            }
        }
        // the position changes country (also without route)
        if (now - borderCheckMillis < BORDER_CHECK_INTERVAL_MS) return
        borderCheckMillis = now
        val country = graphHopperEngine.countryAt(position) ?: return
        val previous = borderCountry
        borderCountry = country
        if (previous == null || previous == country) return
        if (announcedCountry == country && now - announcedAt < BORDER_ANNOUNCED_VALID_MS) {
            // already announced before the border: only the headline changes
            _uiState.update { s -> s.borderNotice?.takeIf { it.country == country }
                ?.let { s.copy(borderNotice = it.copy(headline = "Willkommen in ${it.countryName}")) } ?: s }
            return
        }
        showBorderNotice(country, aheadM = null)
    }

    private fun showBorderNotice(code: String, aheadM: Double?) {
        val rules = graphHopperEngine.rulesFor(code)
        val name = graphHopperEngine.countryName(code)
        val vehicle = _uiState.value.selectedVehicle
        val classes = TrafficRules.vehicleClasses(vehicle.weight, _uiState.value.hasTrailer)
        val headline = if (aheadM != null) {
            "Grenze nach $name in " + if (aheadM >= 1000) String.format(java.util.Locale.GERMAN, "%.1f km", aheadM / 1000) else "${(aheadM / 50).toInt() * 50} m"
        } else "Willkommen in $name"
        val speed = rules?.speedFor(classes)
        val notices = rules?.borderNotices(classes).orEmpty().take(BORDER_NOTICES_SHOWN)
        val notice = BorderNotice(
            country = code,
            countryName = name,
            headline = headline,
            speedLabel = speed?.label,
            speedUrban = speed?.urban,
            speedRural = speed?.rural,
            speedExpressway = speed?.expressway,
            speedMotorway = speed?.motorway,
            speedNote = speed?.note?.takeIf { it.isNotBlank() },
            notices = notices.map { BorderNoticeLine(it.category, it.title, it.text) },
            emergencyNumber = rules?.emergencyNumber?.takeIf { it.isNotBlank() },
            footer = if (rules == null) "Keine Verkehrsregeln im Länderpaket." else
                "Stand ${rules.dataAsOf}" + if (rules.reviewed) "" else " · ungeprüft",
        )
        FileLogger.log("MapViewModel: border notice ${notice.headline} (${notices.size} notices, vehicle $classes)")
        _uiState.update { it.copy(borderNotice = notice) }
        val spoken = buildString {
            append(if (aheadM != null) "In Kürze Grenze nach $name." else "Willkommen in $name.")
            speed?.motorway?.let { append(" Autobahn $it.") }
            notices.take(2).forEach { append(" ").append(it.title).append(".") }
        }
        voiceService?.speak(spoken)
        borderNoticeJob?.cancel()
        borderNoticeJob = viewModelScope.launch {
            delay(BORDER_NOTICE_VISIBLE_MS)
            _uiState.update { s -> if (s.borderNotice === notice || s.borderNotice?.country == code) s.copy(borderNotice = null) else s }
        }
    }

    fun dismissBorderNotice() {
        borderNoticeJob?.cancel()
        _uiState.update { it.copy(borderNotice = null) }
    }

    fun showRulesDetail(code: String) {
        borderNoticeJob?.cancel()
        _uiState.update { it.copy(rulesDetail = graphHopperEngine.rulesFor(code), borderNotice = null) }
    }

    fun dismissRulesDetail() { _uiState.update { it.copy(rulesDetail = null) } }

    /** Vehicle classes of the rules for the current vehicle (for the rules dialog). */
    fun rulesVehicleClasses(): Set<String> =
        TrafficRules.vehicleClasses(_uiState.value.selectedVehicle.weight, _uiState.value.hasTrailer)

    /** Returns the position of the point on a-b closest to [p] as a fraction of the segment, and its distance in meters. */
    private fun projectOnSegment(p: LatLng, a: LatLng, b: LatLng): Pair<Double, Double> {
        // Local equirectangular plane around the segment; accurate enough for segments of a few hundred meters.
        val cosLat = Math.cos(Math.toRadians(a.latitude))
        val ax = 0.0
        val ay = 0.0
        val bx = (b.longitude - a.longitude) * cosLat
        val by = b.latitude - a.latitude
        val px = (p.longitude - a.longitude) * cosLat
        val py = p.latitude - a.latitude
        val lenSq = bx * bx + by * by
        val t = if (lenSq == 0.0) 0.0 else (((px - ax) * bx + (py - ay) * by) / lenSq).coerceIn(0.0, 1.0)
        val cx = ax + bx * t
        val cy = ay + by * t
        val metersPerDegree = 111_320.0
        val dist = Math.hypot(px - cx, py - cy) * metersPerDegree
        return t to dist
    }

    fun dismissErrorDialog() { _uiState.update { it.copy(showErrorDialog = null) } }
    fun dismissResumeDialog() { _uiState.update { it.copy(showResumeNavigationDialog = false) } }
    fun resumeNavigation() { startNavigation() }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.length < 3) { _uiState.update { it.copy(searchResults = emptyList()) }; return }
        searchJob = viewModelScope.launch {
            delay(500)
            // Bias towards the current position so that nearby places come first.
            val bias = _uiState.value.snappedLocation ?: _uiState.value.rawLocation
            val results = searchRepository.search(query, bias)
            _uiState.update { it.copy(searchResults = results) }
        }
    }

    fun selectSearchResult(result: SearchResult) {
        val start = _uiState.value.snappedLocation ?: _uiState.value.rawLocation ?: LatLng(48.13, 11.57)
        calculateRoute(start, result.location)
    }

    fun toggleFavorite(result: SearchResult) { }
    fun togglePowerSaveMode() { val n = !_uiState.value.isPowerSaveModeEnabled; _uiState.update { it.copy(isPowerSaveModeEnabled = n) }; saveSetting(KEY_POWER_SAVE, n) }
    fun toggleDemoMode() { _uiState.update { it.copy(isDemoMode = !_uiState.value.isDemoMode) } }
    fun setDemoSpeedFactor(factor: Int) { _uiState.update { it.copy(demoSpeedFactor = factor) }; saveSetting(KEY_DEMO_SPEED_FACTOR, factor) }
    fun setRoutingMode(mode: RoutingMode) {
        _uiState.update { it.copy(routingMode = mode) }
        saveSetting(KEY_ROUTING_MODE, mode.name)
        reloadActiveRegionIfNeeded()
    }
    fun togglePois() { val n = !_uiState.value.showPois; _uiState.update { it.copy(showPois = n) }; saveSetting(KEY_POIS, n) }
    fun toggleBuildings() { val n = !_uiState.value.showBuildings; _uiState.update { it.copy(showBuildings = n) }; saveSetting(KEY_BUILDINGS, n) }
    fun toggleAutoZoom() { val n = !_uiState.value.isAutoZoomEnabled; _uiState.update { it.copy(isAutoZoomEnabled = n) }; saveSetting(KEY_AUTO_ZOOM, n) }
    fun toggleSpeedUnit() { val n = !_uiState.value.isMphEnabled; _uiState.update { it.copy(isMphEnabled = n) }; saveSetting(KEY_MPH, n) }
    fun setMapMode(mode: MapMode) { _uiState.update { it.copy(mapMode = mode) }; saveSetting(KEY_MAP_MODE, mode.name) }
    /** AR view: switch and camera calibration (settings menu). */
    fun updateArSettings(transform: (ArSettings) -> ArSettings) {
        val n = transform(_uiState.value.arSettings)
        _uiState.update { it.copy(arSettings = n) }
        saveSetting(KEY_AR_ENABLED, n.enabled)
        saveSetting(KEY_AR_ALWAYS, n.alwaysShow)
        saveSetting(KEY_AR_HEIGHT, n.cameraHeightM)
        saveSetting(KEY_AR_PITCH, n.pitchDeg)
        saveSetting(KEY_AR_HFOV, n.hfovDeg)
        saveSetting(KEY_AR_YAW, n.yawDeg)
    }
    fun selectCamera(id: String?) { _uiState.update { it.copy(selectedCameraId = id) } }
    fun toggleTrailer() { setTrailer(!_uiState.value.hasTrailer) }
    private fun setTrailer(on: Boolean) {
        if (on == _uiState.value.hasTrailer) return
        _uiState.update { it.copy(hasTrailer = on) }
        saveSetting(KEY_TRAILER, on)
        reloadActiveRegionIfNeeded()
    }

    fun validateMapFile(uri: Uri, onSuccess: () -> Unit) { onSuccess() }
    fun clearFileValidationError() { _uiState.update { it.copy(fileValidationError = null) } }
    fun importRegion(id: String, uri: Uri) { mapDownloadManager.importRegion(id, uri) }
    fun deleteRegion(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { mapDownloadManager.deleteRegion(id) }
            countriesChanged()
        }
    }
    fun clearAllRoutingData() {
        viewModelScope.launch {
            graphHopperEngine.close()
            withContext(Dispatchers.IO) { mapDownloadManager.clearAllRoutingData() }
            countriesChanged()
        }
    }
    fun deleteLegacyMapData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { mapDownloadManager.deleteLegacyData() }
            refreshInstalledRegions()
        }
    }

    /** After a country was imported or deleted: reload the routing graphs and the map tiles. */
    private fun countriesChanged() {
        graphHopperEngine.packsChanged()
        refreshInstalledRegions()
        if (NavigatorRuntime.findWarmRegionId(graphHopperEngine.context) != null) {
            loadRegion(CountryPackStore.REGION_ID)
        } else {
            CountryTiles.setPacks(emptyList())
            viewModelScope.launch { graphHopperEngine.close() }
            _uiState.update { it.copy(activeRegionId = null, hasLocalTiles = false, localMBTilesPath = null, tilesRegionId = null) }
        }
    }
    fun cancelMapImport() { mapDownloadManager.cancelImport(); refreshInstalledRegions() }

    fun importVehicle(name: String, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(vehicleImportState = DownloadState.Processing(0)) }
            vehicleManager.importVehicle(name, uri)
        }
    }
    /** Deletes an installed vehicle profile; the active one cannot be deleted (exactly one stays active). */
    fun deleteVehicle(id: String) {
        if (id == _uiState.value.activeVehicleId) return
        vehicleManager.deleteVehicle(id)
        refreshInstalledVehicles()
    }
    /** [adoptTrailer]: after an import, take the pack's trailer setting over into the "Mit Anhänger" switch. */
    fun loadVehicle(id: String, adoptTrailer: Boolean = false) {
        viewModelScope.launch {
            FileLogger.log("MapViewModel: Loading vehicle profile: $id")
            val internalVehicleDir = File(graphHopperEngine.context.filesDir, "vehicles/$id")
            val externalVehicleDir = File(graphHopperEngine.context.getExternalFilesDir(null), "vehicles/$id")

            val vehicleDir = if (internalVehicleDir.exists()) internalVehicleDir else externalVehicleDir
            val info = VehiclePackInfo.read(vehicleDir)
            if (info == null) {
                FileLogger.log("MapViewModel: No readable JSON in vehicles/$id/vehicles/", "ERROR")
                return@launch
            }
            val profile = VehicleProfile(
                name = info.name ?: id,
                type = VehicleType.CAMPER,
                height = info.height,
                width = info.width,
                length = info.length,
                weight = info.weight,
                trailerLength = info.trailerLength,
                trailerWeight = info.trailerWeight
            )
            val trailer = if (adoptTrailer) info.trailerEnabled else _uiState.value.hasTrailer
            _uiState.update { it.copy(selectedVehicle = profile, activeVehicleId = id, hasTrailer = trailer) }
            saveSetting(KEY_ACTIVE_VEHICLE, id)
            saveSetting(KEY_TRAILER, trailer)
            FileLogger.log("MapViewModel: Vehicle $id loaded successfully (trailer=$trailer)")
            reloadActiveRegionIfNeeded()
        }
    }
    fun setHomeAddress(result: SearchResult) { _uiState.update { it.copy(homeAddress = result) } }
    fun setInitialZoomPerformed(p: Boolean) { _uiState.update { it.copy(isInitialZoomPerformed = p) } }
    fun setMapReady(r: Boolean) { _uiState.update { it.copy(isMapReady = r) }; if (r) startLocationTracking() }
    fun setNavigationUiMode(mode: NavigationUiMode) {
        FileLogger.log("MapViewModel: navigationUiMode changed to $mode")
        _uiState.update {
            it.copy(navigationUiMode = mode)
        }
    }
    fun setCameraTracking(active: Boolean) { _uiState.update { it.copy(isCameraTracking = active) } }

    fun searchCamping(query: String = "", alongRoute: Boolean = false, location: LatLng? = null) { }
    fun clearCampingResults() { _uiState.update { it.copy(campingResults = emptyList()) } }
    fun onCampingSiteSelected(site: SearchResult) { _uiState.update { it.copy(pendingCampingSite = site) } }
    fun cancelCampingSelection() { _uiState.update { it.copy(pendingCampingSite = null) } }
    fun addCampingAsWaypoint(site: SearchResult) { addWaypoint(site.location); _uiState.update { it.copy(pendingCampingSite = null) } }
    fun addWaypoint(point: LatLng) {
        val currentWaypoints = _uiState.value.waypoints.toMutableList()
        currentWaypoints.add(point)
        val start = _uiState.value.snappedLocation ?: _uiState.value.rawLocation ?: return
        val end = _uiState.value.destinationPoint ?: return
        calculateRoute(start, end, waypoints = currentWaypoints)
    }
    fun setCampingAsNewDestination(site: SearchResult) { calculateRoute(_uiState.value.snappedLocation ?: LatLng(48.13, 11.57), site.location); _uiState.update { it.copy(pendingCampingSite = null) } }

    private fun refreshAvailableCameras() { }
    private fun refreshInstalledRegions() {
        viewModelScope.launch {
            val (countries, legacy) = withContext(Dispatchers.IO) {
                graphHopperEngine.store.invalidate()
                val loaded = graphHopperEngine.getRoutingService() != null
                graphHopperEngine.store.installed().map {
                    CountryInfo(it.code, it.name, it.version, it.sizeBytes(), it.rulesDataAsOf, loaded)
                } to mapDownloadManager.legacyDataBytes()
            }
            _uiState.update { it.copy(installedRegionIds = countries.map { c -> c.code }.toSet(), installedCountries = countries, legacyMapBytes = legacy) }
        }
    }
    private fun refreshInstalledVehicles() { _uiState.update { it.copy(installedVehicleIds = vehicleManager.getInstalledVehicles().toSet()) } }

    fun loadRegion(id: String) { viewModelScope.launch { initGraphHopper(id) } }

    /** Map tiles of all installed countries (served merged by the TileInterceptor under [CountryPackStore.REGION_ID]). */
    private fun registerLocalTiles(id: String) {
        CountryTiles.setPacks(graphHopperEngine.store.installed())
        val reference = CountryTiles.referencePath()
        if (reference != null) {
            FileLogger.log("MapViewModel: map tiles of ${graphHopperEngine.store.installed().joinToString { it.code }}")
            LocalTileRegistry.register(CountryPackStore.REGION_ID, reference)
            _uiState.update { it.copy(hasLocalTiles = true, localMBTilesPath = reference, tilesRegionId = CountryPackStore.REGION_ID) }
        } else {
            FileLogger.log("MapViewModel: WARNING - no country pack has map tiles ($id).", "ERROR")
            _uiState.update { it.copy(hasLocalTiles = false, localMBTilesPath = null, tilesRegionId = null) }
        }
    }

    private var routeUpdatesJob: Job? = null

    /** A better route found by the background search replaces the shown one, if that is still the current route. */
    private fun observeRouteUpdates(service: RoutingService) {
        if (routeUpdatesJob != null) return
        routeUpdatesJob = viewModelScope.launch {
            service.routeUpdates.collect { update ->
                val state = _uiState.value
                if (state.currentRoute !== update.previous) return@collect
                val minutes = (update.savedMs / 60000).coerceAtLeast(1)
                FileLogger.log("MapViewModel: better route found, ${update.savedMs / 1000} s faster via ${update.via}")
                if (state.isNavigating) lastRoutePointIndex = 0
                _uiState.update { it.copy(currentRoute = update.route, routeNotice = "Schnellere Route gefunden: $minutes min kürzer (${update.via})") }
                // before the start: the alternatives belong to the replaced route
                if (!state.isNavigating && state.routeChoices.firstOrNull()?.route === update.previous) searchAlternatives(update.route)
                launch {
                    delay(8000)
                    _uiState.update { if (it.routeNotice?.startsWith("Schnellere Route") == true) it.copy(routeNotice = null) else it }
                }
            }
        }
    }

    fun dismissRouteNotice() { _uiState.update { it.copy(routeNotice = null) } }

    private suspend fun initGraphHopper(id: String) {
        if (isInitializingGraphHopper) return
        isInitializingGraphHopper = true
        _uiState.update { it.copy(isLoading = true, loadingMessage = "Lade Länderkarten...") }
        try {
            FileLogger.log("MapViewModel: Initializing GraphHopper for $id")
            // Kacheln zuerst registrieren, damit die Karte auch bei fehlgeschlagenem Routing-Start angezeigt wird
            registerLocalTiles(id)
            routingService = graphHopperEngine.init(
                id,
                _uiState.value.routingMode,
                _uiState.value.activeVehicleId,
                _uiState.value.hasTrailer
            )
            observeRouteUpdates(routingService)
            saveSetting(KEY_ACTIVE_REGION, id)
            _uiState.update { it.copy(activeRegionId = id, isLoading = false) }
            refreshInstalledRegions()
        } catch (e: Exception) {
            FileLogger.log("MapViewModel: GraphHopper initialization FAILED: ${e.message}", "ERROR")
            _uiState.update { it.copy(isLoading = false, showErrorDialog = e.message) }
        } finally { isInitializingGraphHopper = false }
    }

    private fun calculateDistance(p1: LatLng, p2: LatLng): Double {
        val r = 6371e3
        val a = Math.sin(Math.toRadians(p2.latitude - p1.latitude) / 2).let { it * it } +
                Math.cos(Math.toRadians(p1.latitude)) * Math.cos(Math.toRadians(p2.latitude)) *
                Math.sin(Math.toRadians(p2.longitude - p1.longitude) / 2).let { it * it }
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    private fun reloadActiveRegionIfNeeded() {
        val activeRegionId = _uiState.value.activeRegionId ?: return
        if (isInitializingGraphHopper) {
            return
        }
        loadRegion(activeRegionId)
    }

    override fun onCleared() {
        super.onCleared()
        stopDemoSimulation()
        MBTilesManager.closeAll()
        if (isLocationTrackingActive) locationProvider.stopLocationUpdates()
        try {
            graphHopperEngine.context.applicationContext.unregisterReceiver(shutdownReceiver)
        } catch (_: IllegalArgumentException) {
        }
        try {
            graphHopperEngine.context.applicationContext.unregisterReceiver(cameraSpeedLimitReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }
}
