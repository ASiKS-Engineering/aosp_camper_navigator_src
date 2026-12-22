package com.example.campernavigator.ui.map

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import android.view.WindowManager
import kotlin.math.roundToInt
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowLeft
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RoundaboutLeft
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.RvHookup
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Shower
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.Wc
import com.example.campernavigator.service.CampingFeature
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.FileUpload
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Domain
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewInAr
import com.example.campernavigator.ui.ar.ArNavigationInput
import com.example.campernavigator.ui.ar.ArNavigationView
import com.example.campernavigator.ui.ar.ArSettingsSection
import org.maplibre.android.annotations.MarkerOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.campernavigator.model.RoutingMode
import com.example.campernavigator.service.DownloadState
import com.example.campernavigator.ui.components.VehicleProfileSelector
import com.example.campernavigator.util.FileLogger
import com.example.campernavigator.util.GeoUtil
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnLocationCameraTransitionListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val PADDING_TRANSITION_MS = 650L

// Padding glide before the route overview / the return to the tracking camera, so the map does not jump.
private const val CAMERA_PADDING_GLIDE_MS = 450L

// Layout changes (e.g. the keyboard appearing/disappearing) often come in bursts; only the last one counts.
private const val LAYOUT_PADDING_DEBOUNCE_MS = 150L

// FULLSCREEN overlay layout shared by the AR view placement.
private val OVERLAY_MARGIN = 16.dp
// Speed display and left panel start right of the route progress bar.
private val OVERLAY_SIDE_START = 48.dp
private val MANEUVER_BOX_WIDTH = 340.dp
// Kept free at the bottom left for the collapsed left panel and the street name bar (incl. margins).
private val AR_BOTTOM_RESERVE = 112.dp

// AR view (FULLSCREEN only): the map glides right to make room, then the view appears; on hiding, the
// view disappears and the map glides back. The glide eases in and out (MapLibre's own padding animation
// is linear, which starts and stops abruptly).
private const val AR_MAP_GLIDE_MS = 1200
private const val AR_FADE_MS = 150
// Moving this much beyond the show distance away from the latched maneuver (reroute, wrong turn) releases it.
private const val AR_RELEASE_MARGIN_M = 20.0

/** Position of the AR view in the FULLSCREEN overlay box: [left] edge and [width] (16:9), top at OVERLAY_MARGIN. */
private data class ArPanelBounds(val left: Dp, val width: Dp) {
    val right: Dp get() = left + width
}

/**
 * The AR view only covers map area: right of the speed display ([speedWidth]: widest value incl. unit),
 * left of the maneuver box and above the collapsed left panel. It sits next to the maneuver box.
 */
private fun arPanelBounds(boxWidth: Dp, boxHeight: Dp, speedWidth: Dp): ArPanelBounds {
    val right = boxWidth - MANEUVER_BOX_WIDTH - OVERLAY_MARGIN * 2
    val minLeft = OVERLAY_SIDE_START + speedWidth + OVERLAY_MARGIN
    val maxHeight = boxHeight - OVERLAY_MARGIN - AR_BOTTOM_RESERVE
    val width = minOf(right - minLeft, maxHeight * (16f / 9f)).coerceAtLeast(0.dp)
    return ArPanelBounds(right - width, width)
}

/**
 * Maneuver the AR view (or the map shift for it) is latched to, or null. It latches once the next maneuver
 * is within [showAtM] and stays until that maneuver is passed - the route progress then switches to the
 * next maneuver, which only latches again if it is within [showAtM] as well.
 */
private fun arLatchFor(latched: LatLng?, eligible: Boolean, maneuver: LatLng?, distance: Double?, showAtM: Double): LatLng? =
    when {
        !eligible || maneuver == null || distance == null -> null
        latched == maneuver -> if (distance > showAtM + AR_RELEASE_MARGIN_M) null else maneuver
        distance <= showAtM -> maneuver
        else -> null
    }

@Composable
fun MapScreen(
    viewModel: MapViewModel,
    openSettingsMenu: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    var isMenuOpen by remember { mutableStateOf(false) }
    var isPanelExpanded by remember { mutableStateOf(false) } // Default collapsed
    var isMapManagementOpen by remember { mutableStateOf(false) }
    var isFavoritesOpen by remember { mutableStateOf(false) }
    var isCampingSubmenuOpen by remember { mutableStateOf(false) }
    var campingSearchQuery by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchOverlayVisible by remember { mutableStateOf(false) }
    var isSettingHome by remember { mutableStateOf(false) }
    var hasInitialLocationZoom by remember { mutableStateOf(false) }
    var showMapClickDialog by remember { mutableStateOf<LatLng?>(null) }
    var lastInteractionTime by remember { mutableLongStateOf(0L) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(openSettingsMenu) {
        if (openSettingsMenu) {
            isMapManagementOpen = true
        }
    }

    // Time for status bar update
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTime = System.currentTimeMillis()
            delay(10000) // Update every 10 seconds
        }
    }

    // Auto collapse when a route is calculated or navigation starts
    LaunchedEffect(uiState.currentRoute, uiState.isNavigating) {
        if (uiState.currentRoute != null || uiState.isNavigating) {
            isPanelExpanded = false
        }
    }

    // Auto collapse after 5 seconds when navigation is active
    LaunchedEffect(isPanelExpanded, uiState.isNavigating) {
        if (isPanelExpanded && uiState.isNavigating) {
            delay(5000)
            isPanelExpanded = false
        }
    }

    // Day/night: in AUTO the map follows the system day/night mode (car: VHAL NIGHT_MODE via
    // CarNightService, later driven by the light sensor), so the whole UI switches together.
    val systemNight = (LocalConfiguration.current.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES
    LaunchedEffect(uiState.mapMode, systemNight) {
        viewModel.updateNightMode(
            when (uiState.mapMode) {
                com.example.campernavigator.ui.map.MapMode.AUTO -> systemNight
                com.example.campernavigator.ui.map.MapMode.NIGHT -> true
                com.example.campernavigator.ui.map.MapMode.DAY -> false
            }
        )
    }

    val mapView = remember(context) {
        FileLogger.log("MapScreen: Creating MapView instance")
        val view = MapView(context)
        // The map takes no rotary focus: neither it nor its attribution icon can be used with the controller, and as
        // the first focusable views of the window the RotaryService would park its first focus on them, invisibly.
        blockRotaryFocus(view)
        // IMPORTANT: onCreate must only be called once.
        // If Activity is moved, onStart/onResume is sufficient.
        view.onCreate(null)
        FileLogger.log("MapScreen: MapView.onCreate finished")
        view
    }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    val isCameraTracking = uiState.isCameraTracking
    var isSystemMovingCamera by remember { mutableStateOf(false) }
    var styleUpdateTrigger by remember { mutableStateOf(0) }
    // Bumped to reload the style, which frees every tile buffer of the map (see the mapping guard below).
    var styleReloadNonce by remember { mutableStateOf(0) }
    
    // Constants for route layers
    val FULL_ROUTE_SOURCE_ID = "full-route-source"
    val FULL_ROUTE_LAYER_ID = "full-route-layer"
    // Alternatives in the choice before the start, grey under the selected route; feature property "index".
    val ALT_ROUTE_SOURCE_ID = "alt-route-source"
    val ALT_ROUTE_LAYER_ID = "alt-route-layer"
    val TRAVELED_PATH_SOURCE_ID = "traveled-path-source"
    val TRAVELED_PATH_LAYER_ID = "traveled-path-layer"
    // The traveled line is split in a long "committed" part, rewritten only when the vehicle passes
    // a route vertex, and a short "tail" up to the vehicle, rewritten on every position update.
    val TRAVELED_TAIL_SOURCE_ID = "traveled-tail-source"
    val TRAVELED_TAIL_LAYER_ID = "traveled-tail-layer"
    
    // Custom location engine for map matching
    class SnappedLocationEngine : org.maplibre.android.location.engine.LocationEngine {
        private var lastLoc: android.location.Location? = null
        private val callbacks = mutableSetOf<org.maplibre.android.location.engine.LocationEngineCallback<org.maplibre.android.location.engine.LocationEngineResult>>()

        fun feed(location: android.location.Location, snapped: LatLng, bearing: Float, speed: Float) {
            val safeBearing = GeoUtil.normalizeBearing(bearing)
            val newLoc = Location(location).apply {
                latitude = snapped.latitude
                longitude = snapped.longitude
                this.bearing = safeBearing
                this.speed = speed
            }
            lastLoc = newLoc
            val result = org.maplibre.android.location.engine.LocationEngineResult.create(newLoc)
            callbacks.forEach { it.onSuccess(result) }
        }

        override fun getLastLocation(callback: org.maplibre.android.location.engine.LocationEngineCallback<org.maplibre.android.location.engine.LocationEngineResult>) {
            lastLoc?.let { callback.onSuccess(org.maplibre.android.location.engine.LocationEngineResult.create(it)) }
        }

        override fun requestLocationUpdates(request: org.maplibre.android.location.engine.LocationEngineRequest, callback: org.maplibre.android.location.engine.LocationEngineCallback<org.maplibre.android.location.engine.LocationEngineResult>, looper: android.os.Looper?) {
            callbacks.add(callback)
        }

        override fun requestLocationUpdates(request: org.maplibre.android.location.engine.LocationEngineRequest, pendingIntent: android.app.PendingIntent?) {}
        override fun removeLocationUpdates(callback: org.maplibre.android.location.engine.LocationEngineCallback<org.maplibre.android.location.engine.LocationEngineResult>) { callbacks.remove(callback) }
        override fun removeLocationUpdates(pendingIntent: android.app.PendingIntent?) {}
    }

	data class NavigationSafeArea(
		val left: Int = 0,
		val top: Int = 0,
		val right: Int = 0,
		val bottom: Int = 0
	)

    fun homeModePaddingForDisplay(width: Int, height: Int): Pair<Int, Int> {
        // Reserve the left 1/3 (33%) of the screen for the launcher widget overlay.
        // The map center and CCP will be horizontally centered in the right 2/3 of the display.
        val leftPadding = (width * 0.33f).roundToInt()
        // Position the CCP in the lower third (33% top padding -> focal point at 66.7% height)
        val topPadding = (height * 0.33f).roundToInt()
        return leftPadding to topPadding
    }

    // --- AR view and the map shift that makes room for it (FULLSCREEN only) ---
    val arSettings = uiState.arSettings
    val arEligible = arSettings.enabled && uiState.isNavigating && uiState.currentRoute != null &&
        uiState.routeProjection != null && uiState.navigationUiMode == NavigationUiMode.FULLSCREEN
    // Not a State: derived from uiState during composition only.
    val arLatch = remember { arrayOfNulls<LatLng>(1) }
    // The glide starts early by the distance driven during it, so the view appears at about showDistanceM.
    val arGlideLeadM = uiState.currentSpeed.coerceAtLeast(0f) * AR_MAP_GLIDE_MS / 1000.0
    arLatch[0] = arLatchFor(arLatch[0], arEligible, uiState.currentManeuverLocation,
        uiState.distanceToNextInstruction, arSettings.showDistanceM + arGlideLeadM)
    val arMapShifted = arEligible && (arSettings.alwaysShow || arLatch[0] != null)
    // Set once the map has glided aside; the AR view appears only then and disappears before the glide back.
    var arMapReady by remember { mutableStateOf(false) }
    val arShown = arMapShifted && arMapReady
    // Read by the padding functions, which also run from listeners registered in an earlier composition.
    val arMapShift = remember { booleanArrayOf(false) }
    arMapShift[0] = arMapShifted

    // Widest speed display ("888 km/h"), so the AR view never covers it whatever the speed.
    val overlayDensity = androidx.compose.ui.platform.LocalDensity.current
    val speedTextMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val speedValueStyle = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold)
    val speedUnitStyle = MaterialTheme.typography.labelLarge
    val speedWidth = remember(overlayDensity, speedValueStyle, speedUnitStyle, uiState.isMphEnabled) {
        with(overlayDensity) {
            speedTextMeasurer.measure("888", speedValueStyle).size.width.toDp() + 4.dp +
                speedTextMeasurer.measure(if (uiState.isMphEnabled) "mph" else "km/h", speedUnitStyle).size.width.toDp()
        }
    }
    // System bar insets of the overlay box, for the map padding (read outside composition as well).
    val overlayInsets = remember { intArrayOf(0, 0, 0, 0) }
    val overlayLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    WindowInsets.systemBars.let { bars ->
        overlayInsets[0] = bars.getLeft(overlayDensity, overlayLayoutDirection)
        overlayInsets[1] = bars.getTop(overlayDensity)
        overlayInsets[2] = bars.getRight(overlayDensity, overlayLayoutDirection)
        overlayInsets[3] = bars.getBottom(overlayDensity)
    }

    /** Left map padding that centers the CCP in the map area right of the AR view. */
    fun arShiftLeft(width: Int, height: Int): Int = with(overlayDensity) {
        val boxWidth = (width - overlayInsets[0] - overlayInsets[2]).toDp()
        val boxHeight = (height - overlayInsets[1] - overlayInsets[3]).toDp()
        overlayInsets[0] + arPanelBounds(boxWidth, boxHeight, speedWidth).right.roundToPx()
    }

	fun calculateNavigationSafeArea(
		mode: NavigationUiMode,
		width: Int,
		height: Int
	): NavigationSafeArea {
		return when (mode) {
			NavigationUiMode.HOME -> {
				val homePadding = homeModePaddingForDisplay(width, height)
				NavigationSafeArea(
					left = homePadding.first,
					top = homePadding.second
				)
			}

			NavigationUiMode.FULLSCREEN -> {
				NavigationSafeArea(
					left = if (arMapShift[0]) arShiftLeft(width, height) else 0,
					top = (height * 0.33f).roundToInt()
				)
			}
		}
	}

    // Hilfsfunktion zum Initialisieren der Route-Layer
    fun setupRouteLayers(style: org.maplibre.android.maps.Style) {
        android.util.Log.d("MapScreen", "Initialisiere Route-Layer...")
        
        // Wir platzieren die Route UNTER dem Fahrzeug-Schatten (unterste Ebene des LocationComponents)
        val locationShadowLayer = org.maplibre.android.location.LocationComponentConstants.SHADOW_LAYER
        
        if (style.getSource(FULL_ROUTE_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(FULL_ROUTE_SOURCE_ID))
            val layer = LineLayer(FULL_ROUTE_LAYER_ID, FULL_ROUTE_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color(0xFF8BC34A).toArgb()), // Material Green (matching progress bar)
                PropertyFactory.lineWidth(10f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            
            // Place under vehicle if possible
            if (style.getLayer(locationShadowLayer) != null) {
                style.addLayerBelow(layer, locationShadowLayer)
            } else {
                style.addLayer(layer)
            }
        }

        if (style.getSource(ALT_ROUTE_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(ALT_ROUTE_SOURCE_ID))
            val layer = LineLayer(ALT_ROUTE_LAYER_ID, ALT_ROUTE_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color(0xFF8A9199).toArgb()),
                PropertyFactory.lineWidth(8f),
                PropertyFactory.lineOpacity(0.9f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayerBelow(layer, FULL_ROUTE_LAYER_ID)
        }

        if (style.getSource(TRAVELED_PATH_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(TRAVELED_PATH_SOURCE_ID))
            val layer = LineLayer(TRAVELED_PATH_LAYER_ID, TRAVELED_PATH_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color.LightGray.toArgb()),
                PropertyFactory.lineWidth(10f),
                PropertyFactory.lineCap(Property.LINE_CAP_BUTT),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayerAbove(layer, FULL_ROUTE_LAYER_ID)
        }

        if (style.getSource(TRAVELED_TAIL_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(TRAVELED_TAIL_SOURCE_ID))
            val layer = LineLayer(TRAVELED_TAIL_LAYER_ID, TRAVELED_TAIL_SOURCE_ID).withProperties(
                PropertyFactory.lineColor(Color.LightGray.toArgb()),
                PropertyFactory.lineWidth(10f),
                PropertyFactory.lineCap(Property.LINE_CAP_BUTT),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayerAbove(layer, TRAVELED_PATH_LAYER_ID)
        }
        android.util.Log.i("MapScreen", "Route-Layer bereit.")
    }

    val snappedLocationEngine = remember { SnappedLocationEngine() }
    // [last feed time, smoothed interval between position updates] in ms. The vehicle symbol
    // glides to each new position over one interval, so it trails the data by about that long.
    val feedTiming = remember { longArrayOf(0L, 250L) }
    // Route vertex index up to which the traveled line is currently written to the map.
    val committedTraveledIdx = remember { intArrayOf(-1) }

    // Modus, fuer den das Padding zuletzt endgueltig gesetzt wurde. Weicht er vom aktuellen Modus ab, laeuft
    // (oder startet gleich) die HOME/NAVI-Animation und updateMapPadding() darf das Padding nicht ueberschreiben.
    val paddingAppliedMode = remember { arrayOfNulls<NavigationUiMode>(1) }

    // While the route overview is shown the map padding must stay at 0; layout changes must not restore it.
    val overviewPaddingActive = remember { booleanArrayOf(false) }
    val cameraScope = rememberCoroutineScope()
    val resetTrackingJob = remember { arrayOfNulls<Job>(1) }
    val pendingPaddingUpdate = remember { arrayOfNulls<Runnable>(1) }
    // Padding last applied to the LocationComponent style; applying it again triggers a new layout pass.
    val appliedStylePadding = remember { intArrayOf(-1, -1) }
    fun buildLocationOptions(leftPadding: Int = 0, topPadding: Int = 0): org.maplibre.android.location.LocationComponentOptions {
        return org.maplibre.android.location.LocationComponentOptions.builder(context)
            .padding(intArrayOf(leftPadding, topPadding, 0, 0))
            .accuracyAlpha(0f) // Hide gray circle
            .trackingAnimationDurationMultiplier(1.0f) // ENABLE SMOOTH GLIDING
            .maxZoomIconScale(1.0f) // Standard size
            .minZoomIconScale(1.0f)
            .compassAnimationEnabled(false)
            .build()
    }

    /**
     * Applies the map padding only when it changed. Each setPadding/applyStyle triggers a layout pass,
     * and the layout listener calls back into the padding update - unconditional calls loop forever.
     * Returns true if something was changed.
     */
    fun applyMapPadding(map: MapLibreMap, left: Int, top: Int): Boolean {
        var changed = false
        val cur = map.padding
        if (cur[0] != left || cur[1] != top || cur[2] != 0 || cur[3] != 0) {
            map.setPadding(left, top, 0, 0)
            changed = true
        }
        if (appliedStylePadding[0] != left || appliedStylePadding[1] != top) {
            try {
                map.locationComponent.applyStyle(buildLocationOptions(left, top))
                appliedStylePadding[0] = left
                appliedStylePadding[1] = top
                changed = true
            } catch (e: Exception) {
                // Ignore while map/location component is initializing.
            }
        }
        return changed
    }

    @SuppressLint("MissingPermission")
    fun enableLocation(map: MapLibreMap) {
        val style = map.style ?: return
        
        val hasFineLocation = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        
        if (!hasFineLocation) {
            android.util.Log.w("MapScreen", "Location permission missing.")
            return
        }

        val locationComponent = map.locationComponent
        
        val (leftPadding, topPadding) = when {
            !uiState.isInitialZoomPerformed -> 0 to 0

            uiState.navigationUiMode == NavigationUiMode.HOME ->
                if (mapView.width > 0 && mapView.height > 0) {
                    homeModePaddingForDisplay(mapView.width, mapView.height)
                } else {
                    0 to 0
                }

            NavigationUiMode.FULLSCREEN == uiState.navigationUiMode ->
                if (mapView.height > 0) {
                    0 to (mapView.height * 0.33f).roundToInt()
                } else {
                    0 to 0
                }

            else -> 0 to 0
        }
        
        android.util.Log.d("MapScreen", "Aktiviere LocationComponent (LeftPadding: $leftPadding, TopPadding: $topPadding)")

        val options = LocationComponentActivationOptions.builder(context, style)
            .locationEngine(snappedLocationEngine)
            .locationComponentOptions(buildLocationOptions(leftPadding, topPadding))
            .build()
        
        locationComponent.activateLocationComponent(options)
        appliedStylePadding[0] = leftPadding
        appliedStylePadding[1] = topPadding
        locationComponent.isLocationComponentEnabled = true
        // Ensure camera modes remain correct after style change
        locationComponent.cameraMode = if (uiState.isInitialZoomPerformed) CameraMode.TRACKING else CameraMode.NONE
        locationComponent.renderMode = RenderMode.GPS

        android.util.Log.i("MapScreen", "LocationComponent bereit: Enabled=${locationComponent.isLocationComponentEnabled}")

        locationComponent.addOnCameraTrackingChangedListener(object : org.maplibre.android.location.OnCameraTrackingChangedListener {
            override fun onCameraTrackingDismissed() {
                if (!isSystemMovingCamera) {
                    viewModel.setCameraTracking(false)
                }
            }

            override fun onCameraTrackingChanged(currentMode: Int) {
                if (!isSystemMovingCamera) {
                    viewModel.setCameraTracking(currentMode != CameraMode.NONE)
                }
            }
        })
    }

    fun updateMapPadding(isOverview: Boolean = false) {
		val map = mapInstance ?: return
        val h = mapView.height
        val w = mapView.width
        if (h <= 0) return
        if (!isOverview) {
            // The route overview shows the map without padding; keep it that way until the tracking camera returns.
            if (overviewPaddingActive[0]) return
            val applied = paddingAppliedMode[0]
            if (applied != null && applied != uiState.navigationUiMode) return
            paddingAppliedMode[0] = uiState.navigationUiMode
        }

        val safeArea = calculateNavigationSafeArea(
            uiState.navigationUiMode,
            w,
            h
        )

        // In overview mode (route preview) we use full screen
        if (isOverview) {
            map.setPadding(0, 0, 0, 0)
            try {
                map.locationComponent.applyStyle(buildLocationOptions(0, 0))
            } catch (e: Exception) {}
            return
        }

        when (uiState.navigationUiMode) {

            NavigationUiMode.HOME -> {
                Log.d(
                    "MapScreen",
                    "updateMapPadding: HOME on ${w}x${h}, launcher overlays reserved"
                )

                // Map stays physically fullscreen.
                // Only the camera/CCP is shifted to make room
                // for the CarLauncher overlay.
                val homePadding = homeModePaddingForDisplay(w, h)
                val leftPadding = homePadding.first
                val topPadding = homePadding.second

                // Update map padding for FULLSCREEN mode while keeping visibility
                if (applyMapPadding(map, leftPadding, topPadding)) {
                    // Notify ViewModel that launcher is coming into foreground
                    FileLogger.log("MapScreen: HOME mode - Map going to background")
                }

                return
            }

            NavigationUiMode.FULLSCREEN -> {
                // safeArea.left is non-zero while the map makes room for the AR view.
                if (applyMapPadding(map, safeArea.left, safeArea.top)) {
                    Log.d(
                        "MapScreen",
                        "updateMapPadding: FULLSCREEN on ${w}x${h}, CCP in lower third"
                    )
                    // Notify ViewModel that map is in full foreground
                    FileLogger.log("MapScreen: FULLSCREEN mode - Map in full foreground")
                }
            }
        }
    }

    /** Target map padding (left, top) of the current UI mode, or null while a HOME/NAVI padding transition is running. */
    fun targetMapPadding(): Pair<Int, Int>? {
        val h = mapView.height
        if (h <= 0) return null
        val applied = paddingAppliedMode[0]
        if (applied != null && applied != uiState.navigationUiMode) return null
        val area = calculateNavigationSafeArea(uiState.navigationUiMode, mapView.width, h)
        return area.left to area.top
    }

    /**
     * Moves the map padding smoothly along [easing]; a plain setPadding makes the map content jump.
     * The padding is set frame by frame: MapLibre's own paddingWhileTracking animation is linear,
     * which starts and stops abruptly.
     */
    suspend fun glidePaddingTo(
        targetLeft: Int,
        targetTop: Int,
        durationMs: Long,
        easing: androidx.compose.animation.core.Easing = androidx.compose.animation.core.FastOutSlowInEasing
    ) {
        val map = mapInstance ?: return
        val from = map.padding
        if (from[0] == targetLeft && from[1] == targetTop && from[2] == 0 && from[3] == 0) return
        val lc = map.locationComponent
        fun setPadding(p: DoubleArray) {
            // While tracking, only paddingWhileTracking moves the camera without waiting for the next fix.
            if (lc.isLocationComponentActivated && lc.cameraMode != CameraMode.NONE) {
                lc.paddingWhileTracking(p, 0)
            } else {
                map.setPadding(p[0].roundToInt(), p[1].roundToInt(), p[2].roundToInt(), p[3].roundToInt())
            }
        }
        androidx.compose.animation.core.animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = durationMs.toInt(), easing = easing)
        ) { f, _ ->
            setPadding(doubleArrayOf(
                from[0] + (targetLeft - from[0]) * f.toDouble(),
                from[1] + (targetTop - from[1]) * f.toDouble(),
                from[2] * (1.0 - f),
                from[3] * (1.0 - f)
            ))
        }
        setPadding(doubleArrayOf(targetLeft.toDouble(), targetTop.toDouble(), 0.0, 0.0))
    }

    // Layout changes (keyboard, system bars) come in bursts with changing sizes; only the settled size counts.
    fun schedulePaddingUpdate() {
        pendingPaddingUpdate[0]?.let { mapView.removeCallbacks(it) }
        val update = Runnable { updateMapPadding() }
        pendingPaddingUpdate[0] = update
        mapView.postDelayed(update, LAYOUT_PADDING_DEBOUNCE_MS)
    }

    fun resetCameraTracking() {
        val map = mapInstance ?: return
        
        // Safety check: LocationComponent must be activated before calling setCameraMode
        if (!uiState.isMapReady || !map.locationComponent.isLocationComponentActivated) {
            updateMapPadding()
            Log.w("MapScreen", "resetCameraTracking: LocationComponent not activated, skipping.")
            return
        }

        // WICHTIG: Alle laufenden Animationen (z.B. Overview-Zoom) abbrechen,
        // bevor wir das Tracking neu setzen, um Konflikte zu vermeiden.
        map.cancelTransitions()
        isSystemMovingCamera = true
        overviewPaddingActive[0] = false

        resetTrackingJob[0]?.cancel()
        resetTrackingJob[0] = cameraScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // The padding glides to its target first (e.g. back from the route overview); setting it
            // abruptly would make the map jump before the camera transition starts.
            targetMapPadding()?.let { (left, top) -> glidePaddingTo(left, top, CAMERA_PADDING_GLIDE_MS) }
            updateMapPadding()

            // Unified logic for returning to CCP (with/without navigation)
            // We use setCameraMode for perfect synchronization between camera and icon.
            val targetMode = if (uiState.isNorthUp) {
                CameraMode.TRACKING 
            } else {
                // Wenn nicht North-Up, dann immer 3D Verfolgung (GPS Mode)
                CameraMode.TRACKING_GPS
            }

            val targetZoom = if (uiState.isNavigating) (uiState.suggestedZoom ?: 16.5) else 17.5
            val targetBearing = if (!uiState.isNorthUp) uiState.currentBearing.toDouble() else 0.0
            val targetTilt = if (!uiState.isNorthUp) (uiState.suggestedTilt ?: 45.0) else 0.0

            try {
                map.locationComponent.setCameraMode(
                    targetMode,
                    1000, // Duration of transition
                    targetZoom,
                    targetBearing,
                    targetTilt,
                    object : OnLocationCameraTransitionListener {
                        override fun onLocationCameraTransitionFinished(cameraMode: Int) {
                            isSystemMovingCamera = false
                            viewModel.setCameraTracking(true)
                            if (uiState.isNavigating) {
                                viewModel.onNavigationCameraReady()
                            }
                        }
                        override fun onLocationCameraTransitionCanceled(cameraMode: Int) {
                            isSystemMovingCamera = false
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e("MapScreen", "Error in setCameraMode: ${e.message}")
                isSystemMovingCamera = false
            }
        }
    }

    // Display-Logik: Keep Screen On & Energiespar-Dimmen
    LaunchedEffect(uiState.isNavigating, uiState.isPowerSaveModeEnabled, uiState.distanceToNextInstruction, lastInteractionTime) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val window = activity.window

        if (uiState.isNavigating) {
            // 1. Keep screen on permanently during navigation
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            // 2. Dimmen bei Energiesparmodus
            if (uiState.isPowerSaveModeEnabled) {
                val dist = uiState.distanceToNextInstruction ?: 0.0
                val isRecentlyInteracted = System.currentTimeMillis() - lastInteractionTime < 5000 // 5s Puffer
                
                if (dist > 500.0 && !isRecentlyInteracted) {
                    // Far from next turn: dim screen (10% brightness)
                    val lp = window.attributes
                    lp.screenBrightness = 0.1f
                    window.attributes = lp
                } else {
                    // Nah dran oder Interaktion: Hell machen (System-Default)
                    val lp = window.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            } else {
                // Energiesparmodus aus: Immer hell
                val lp = window.attributes
                if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            }
        } else {
            // Navigation finished: reset flags and brightness
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val lp = window.attributes
            if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    // Camera states for transitions
    var wasNavigating by remember { mutableStateOf(false) }
    var lastZoomedRoute by remember { mutableStateOf<com.example.campernavigator.service.Route?>(null) }
    // Number of routes in the choice at the last overview zoom: new alternatives zoom out to show them.
    var lastZoomedCount by remember { mutableStateOf(0) }
    var isWaitingForFirstFixAfterStop by remember { mutableStateOf(false) }

    LaunchedEffect(isWaitingForFirstFixAfterStop, uiState.snappedLocation) {
        if (isWaitingForFirstFixAfterStop && uiState.snappedLocation != null) {
            viewModel.setCameraTracking(true)
            resetCameraTracking()
            isWaitingForFirstFixAfterStop = false
        }
    }

    Box(modifier = modifier
        .fillMaxSize()
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(pass = PointerEventPass.Initial)
                lastInteractionTime = System.currentTimeMillis()
            }
        }
    ) {
        AndroidView(
            factory = {
                mapView.apply {
                    // Auto update padding on layout changes (guarded during the HOME/NAVI animation)
                    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        schedulePaddingUpdate()
                    }

                    getMapAsync { map ->
                        mapInstance = map
                        blockRotaryFocus(this) // views the map adds once it is ready
                        
                        // Zoom-Limits festlegen
                        map.setMaxZoomPreference(19.0) // Prevents zoom closer than approx 25m scale (was 20.0)
                        map.setMinZoomPreference(2.0)  // Verhindert zu weites Auszoomen
                        
                        // Der Stil wird vom LaunchedEffect (Key: mapInstance) gesetzt, auch offline.
                        map.addOnMapClickListener { point ->
                            // A tap on an alternative's line selects it (instead of routing to the tapped point).
                            if (!uiState.isNavigating && uiState.routeChoices.size > 1) {
                                val px = map.projection.toScreenLocation(point)
                                val r = 24f * context.resources.displayMetrics.density
                                val hit = map.queryRenderedFeatures(android.graphics.RectF(px.x - r, px.y - r, px.x + r, px.y + r), ALT_ROUTE_LAYER_ID)
                                    .mapNotNull { it.getNumberProperty("index")?.toInt() }
                                    .minOrNull()   // lines on top of each other: the better route
                                if (hit != null) {
                                    viewModel.selectRoute(hit)
                                    return@addOnMapClickListener true
                                }
                            }
                            // Klick nur verarbeiten, wenn Karte bereit ist UND wir reale Koordinaten haben
                            if (uiState.isMapReady && point.latitude > -1.0) {
                                if (!uiState.isNavigating) {
                                    val start = uiState.snappedLocation ?: uiState.rawLocation ?: LatLng(48.13, 11.57)
                                    viewModel.calculateRoute(start, point)
                                }
                            }
                            true
                        }

                        map.addOnMapLongClickListener { point ->
                            showMapClickDialog = point
                            true
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { }
        )

        // The map runs edge to edge behind the transparent system bars; everything on top of it
        // keeps clear of them.
        Box(modifier = Modifier.fillMaxSize().padding(WindowInsets.systemBars.asPaddingValues())) {
        if (uiState.navigationUiMode == NavigationUiMode.HOME) {
            // HOME layout keeps the left launcher widget area non-interactive for the map.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .fillMaxWidth(0.33f)
                    .pointerInteropFilter { true }
            )
        }

        // AR view (live camera with route guidance) before maneuvers, next to the maneuver box in map area
        // only (arPanelBounds). Shown from showDistanceM before a maneuver until it is passed, once the map
        // has glided aside (arShown). Composed before the FULLSCREEN overlays, so the expanded left panel
        // stays on top of it. It is already composed, invisible, while the map glides: the camera stream
        // is running by the time the view fades in.
        val arAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (arShown) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(AR_FADE_MS),
            label = "arAlpha",
        )
        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val bounds = arPanelBounds(maxWidth, maxHeight, speedWidth)
            val arRoute = uiState.currentRoute
            val arProjection = uiState.routeProjection
            if ((arMapShifted || arAlpha > 0f) && arRoute != null && arProjection != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = bounds.left, top = OVERLAY_MARGIN)
                        .width(bounds.width)
                        .graphicsLayer { alpha = arAlpha },
                ) {
                    ArNavigationView(
                        input = ArNavigationInput(
                            routePoints = arRoute.points,
                            segment = uiState.lastRoutePointIndex,
                            projection = arProjection,
                            speed = uiState.currentSpeed,
                            maneuver = uiState.currentManeuverLocation,
                            maneuverSign = uiState.currentInstructionSign,
                            distanceToManeuver = uiState.distanceToNextInstruction,
                            street = uiState.currentManeuverStreet,
                        ),
                        settings = uiState.arSettings,
                        maneuverIcon = getManeuverIcon(uiState.currentInstructionSign),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // --- NEW AUTOMOTIVE LAYOUT ---
        if (uiState.navigationUiMode == NavigationUiMode.FULLSCREEN) {
            // --- LEFT ROUTE PROGRESS BAR ---
            if (uiState.isNavigating && uiState.currentRoute != null) {
                val totalDist = uiState.currentRoute?.distance ?: 1.0
                val remainDist = uiState.remainingDistance ?: totalDist
                val progress = (1.0 - (remainDist / totalDist)).coerceIn(0.0, 1.0).toFloat()
                
                Surface(
                    modifier = Modifier
                        .padding(start = 8.dp, top = 16.dp, bottom = 16.dp)
                        .width(32.dp)
                        .align(Alignment.TopStart),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxHeight().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Flag, 
                            null, 
                            tint = Color.White, 
                            modifier = Modifier.size(20.dp)
                        )
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            // Background Track (Gray)
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(4.dp)
                                    .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(2.dp))
                            )
                            
                            // Remaining Route (Green - decreases as we drive)
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight(1f - progress)
                                    .align(Alignment.TopCenter)
                                    .background(Color(0xFF8BC34A), RoundedCornerShape(2.dp))
                            )
                            
                            // Small CCP Indicator (Moving Arrow)
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight(progress)
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Navigation,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .offset(y = (-8).dp) // Center the arrow on the progress point
                                )
                            }
                        }
                        
                        Icon(
                            Icons.Default.MyLocation, 
                            null, 
                            tint = Color.White.copy(alpha = 0.5f), 
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Left Panel (Menu + Search or Navigation Info)
            Surface(
                modifier = Modifier
                    .padding(start = 48.dp, bottom = 16.dp)
                    .width(if (uiState.isNavigating) 240.dp else 280.dp)
                    .align(Alignment.BottomStart),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.85f),
                tonalElevation = 8.dp
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    // Icon Grid (Always available when expanded)
                    AnimatedVisibility(visible = isPanelExpanded) {
                        Column {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.heightIn(max = 200.dp),
                                contentPadding = PaddingValues(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item { 
                                    IconButton(onClick = { 
                                        uiState.homeAddress?.let { home ->
                                            val start = uiState.snappedLocation ?: uiState.rawLocation ?: LatLng(52.5200, 13.4050)
                                            viewModel.calculateRoute(start = start, end = home.location)
                                            isPanelExpanded = false
                                        } ?: run { isMapManagementOpen = true }
                                    }) { 
                                        Icon(
                                            Icons.Default.Home, 
                                            "Home", 
                                            tint = if (uiState.homeAddress != null) Color.White else Color.White.copy(alpha = 0.3f)
                                        ) 
                                    } 
                                }
                                item { 
                                    IconButton(onClick = { 
                                        isCampingSubmenuOpen = true
                                        isPanelExpanded = false
                                    }) { 
                                        Icon(
                                            Icons.Default.Terrain, 
                                            "Campingplätze", 
                                            tint = Color.White
                                        ) 
                                    } 
                                }
                                item { 
                                    IconButton(onClick = { 
                                        if (uiState.isNavigating) {
                                            viewModel.stopNavigation()
                                        } else {
                                            isFavoritesOpen = true
                                        }
                                    }) { 
                                        Icon(
                                            Icons.Default.Flag, 
                                            contentDescription = if (uiState.isNavigating) "Navigation beenden" else "Ziele", 
                                            tint = if (uiState.isNavigating) MaterialTheme.colorScheme.error else Color.White
                                        ) 
                                    } 
                                }
                                item { IconButton(onClick = { }) { Icon(Icons.Default.LocalParking, "Parking", tint = Color.White) } }
                                item { IconButton(onClick = { }) { Icon(Icons.Default.EvStation, "Charging", tint = Color.White) } }
                                item { IconButton(onClick = { isMapManagementOpen = true }) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) } }
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }

                    // Bottom Row (Stats or Search)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiState.isNavigating) {
                            // --- NAVIGATION INFO ---
                            // Stop Button (Gray / Matching design)
                            Surface(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clickable { viewModel.stopNavigation() },
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.15f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Stop",
                                        tint = Color(0xFFE57373), // Soft Red
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            
                            Spacer(Modifier.width(16.dp))
                            
                            // Remaining Stats
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Flag, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = formatDuration(uiState.remainingTime ?: 0L),
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${String.format("%.0f", (uiState.remainingDistance ?: 0.0) / 1000.0)} km",
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        } else {
                            // --- SEARCH BAR ---
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                                    .clickable { isSearchOverlayVisible = true }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Search, null, tint = Color.White.copy(alpha = 0.6f))
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = if (searchQuery.isEmpty()) "Hier suchen" else searchQuery,
                                    color = if (searchQuery.isEmpty()) Color.Gray else Color.White,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1
                                )
                            }
                        }

                        // Expand/Collapse Chevron (Always available)
                        IconButton(onClick = { isPanelExpanded = !isPanelExpanded }) {
                            Icon(
                                imageVector = if (isPanelExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                contentDescription = null,
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Bottom Street Name Bar
            if (!uiState.currentStreetName.isNullOrBlank()) {
                val panelWidth = if (uiState.isNavigating) 240.dp else 280.dp
                Surface(
                    modifier = Modifier
                        .padding(start = 48.dp + panelWidth + 16.dp, bottom = 16.dp)
                        .align(Alignment.BottomStart),
                    shape = RoundedCornerShape(4.dp),
                    color = Color.Black.copy(alpha = 0.7f)
                ) {
                    Text(
                        uiState.currentStreetName!!,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            // --- SPEED INDICATOR (Top Left) ---
            // Same text styles as speedWidth, which keeps the AR view clear of it.
            Column(
                modifier = Modifier
                    .padding(top = OVERLAY_MARGIN, start = OVERLAY_SIDE_START)
                    .align(Alignment.TopStart)
            ) {
                val speedValue = when {
                    uiState.currentSpeed < 0.277f -> 0 // Stillstand-Schwelle (~1 km/h)
                    uiState.isMphEnabled -> (uiState.currentSpeed * 2.23694 + 1.86).toInt() // +3 km/h (~1.86 mph)
                    else -> (uiState.currentSpeed * 3.6 + 3.0).toInt() // +3 km/h Aufschlag
                }
                val textColor = if (uiState.isNightMode) Color.White else Color.Black
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$speedValue",
                        color = textColor,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (uiState.isMphEnabled) "mph" else "km/h",
                        color = textColor.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
            }
        }

        // The route choice covers the right side before the start: speed limit and location button make way.
        val routeChoiceShown = uiState.routeChoices.isNotEmpty() && !uiState.isNavigating

        // Right Action Column
        if (uiState.navigationUiMode == NavigationUiMode.FULLSCREEN && !routeChoiceShown) {
            Column(
                modifier = Modifier
                    .padding(bottom = 60.dp, end = 16.dp)
                    .align(Alignment.BottomEnd),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
            // Speed Limit Sign
            SpeedLimitSigns(uiState)

            // Location / Re-center Button
            AnimatedVisibility(
                visible = uiState.isInitialZoomPerformed && !isCameraTracking,
                enter = expandHorizontally(),
                exit = shrinkHorizontally()
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (!isCameraTracking && uiState.isNavigating) 
                        MaterialTheme.colorScheme.primary 
                    else 
                        Color.Black.copy(alpha = 0.75f),
                    tonalElevation = 6.dp
                ) {
                    IconButton(
                        onClick = { resetCameraTracking() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.MyLocation, 
                            "My Location", 
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

        // Speed limit also on the home screen (the right action column exists only in FULLSCREEN)
        if (uiState.navigationUiMode == NavigationUiMode.HOME && !routeChoiceShown) {
            Box(
                modifier = Modifier
                    .padding(bottom = 60.dp, end = 16.dp)
                    .align(Alignment.BottomEnd)
            ) {
                SpeedLimitSigns(uiState)
            }
        }

    // Elevation & Scale Card
        Row(
            modifier = Modifier
                .padding(bottom = 16.dp, end = 16.dp)
                .align(Alignment.BottomEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Orientation Toggle
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.7f)
            ) {
                IconButton(
                    onClick = { viewModel.toggleMapOrientation() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        if (uiState.isNorthUp) Icons.Default.Explore else Icons.Default.Navigation,
                        contentDescription = "Ansicht",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Altitude
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Terrain, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${uiState.currentAltitude?.toInt() ?: "---"} m", 
                        color = Color.White, 
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Scale Bar
            mapInstance?.let { map ->
                ScaleBar(map = map)
            }
        }

        // Side Menu (Overlay) - REMOVED (Replaced by Full Screen Settings)

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        val message = uiState.loadingMessage ?: "Route wird berechnet..."
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(message, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Route Card
        AnimatedVisibility(
            visible = uiState.currentRoute != null && !uiState.isNavigating, 
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp)
        ) {
            uiState.currentRoute?.let { route ->
                if (uiState.routeChoices.isNotEmpty()) {
                    RouteChoicePanel(
                        choices = uiState.routeChoices,
                        selected = uiState.selectedRouteIndex,
                        searching = uiState.isSearchingAlternatives,
                        onSelect = { viewModel.selectRoute(it) },
                        onClear = { viewModel.clearRoute() },
                        onStart = { viewModel.startNavigation() },
                    )
                } else {
                    RouteSummaryCard(
                        route = route,
                        onClear = { viewModel.clearRoute() },
                        onStart = { viewModel.startNavigation() }
                    )
                }
            }
        }
        
        // Navigation Overlay (Maneuver Box Top Right)
        if (uiState.isNavigating && uiState.currentInstruction != null) {
            Surface(
                modifier = Modifier
                    .padding(top = OVERLAY_MARGIN, end = OVERLAY_MARGIN)
                    .width(MANEUVER_BOX_WIDTH)
                    .align(Alignment.TopEnd),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.85f), // Darker for better contrast
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)), // Thin border
                tonalElevation = 12.dp
            ) {
                Column {
                    // Distance Progress Bar (Top of the card)
                    val rawDist = uiState.distanceToNextInstruction ?: 0.0
                    // Typical "Near" distance for maneuvers is 500m
                    val maneuverProgress = (1.0 - (rawDist / 500.0)).coerceIn(0.0, 1.0).toFloat()
                    
                    if (rawDist < 500.0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(Color.White.copy(alpha = 0.1f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(maneuverProgress)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }

                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Maneuver Icon
                            val maneuverIcon = getManeuverIcon(uiState.currentInstructionSign)
                            
                            Box(contentAlignment = Alignment.Center) {
                                Surface(
                                    modifier = Modifier.size(60.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = maneuverIcon,
                                            contentDescription = null,
                                            tint = Color.White, // Always white for maximum contrast
                                            modifier = Modifier.size(42.dp)
                                        )
                                    }
                                }
                                
                                // Exit Number Badge for Roundabouts
                                if ((uiState.currentInstructionSign == 6 || uiState.currentInstructionSign == 7) && 
                                    uiState.currentRoundaboutExit != null) {
                                    Surface(
                                        modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        border = BorderStroke(2.dp, Color.Black)
                                    ) {
                                        Text(
                                            text = "${uiState.currentRoundaboutExit}",
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                            
                            Spacer(Modifier.width(16.dp))
                            
                            Column(modifier = Modifier.weight(1f)) {
                                val distToManeuver = (Math.round(rawDist / 10.0) * 10).toDouble()
                                
                                val isMph = uiState.isMphEnabled
                                val distStr = if (isMph) {
                                    if (distToManeuver >= 1609.34) "${String.format("%.1f", distToManeuver / 1609.34)} mi"
                                    else "${(distToManeuver * 1.09361).toInt()} yd"
                                } else {
                                    if (distToManeuver >= 1000.0) "${String.format("%.1f", distToManeuver / 1000.0)} km"
                                    else "${distToManeuver.toInt()} m"
                                }

                                val primaryText = if (!uiState.currentManeuverStreet.isNullOrBlank()) {
                                    uiState.currentManeuverStreet!!
                                } else {
                                    when(uiState.currentInstructionSign) {
                                        1, 2, 3 -> "Rechts abbiegen"
                                        -1, -2, -3 -> "Links abbiegen"
                                        4, 5 -> "Ankunft"
                                        6, 7 -> "Kreisverkehr"
                                        8, 9, 10 -> "Wenden"
                                        else -> "Geradeaus"
                                    }
                                }

                                Text(
                                    text = primaryText,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                
                                Text(
                                    text = distStr,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        // Placeholder for Lane Assist
                        // (Would show icons here if lane data existed in uiState)
                        
                        // Upcoming Maneuver Preview (Look-ahead)
                        if (uiState.upcomingInstructionSign != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 12.dp), 
                                color = Color.White.copy(alpha = 0.15f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Dann: ", 
                                    style = MaterialTheme.typography.labelMedium, 
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                Icon(
                                    imageVector = getManeuverIcon(uiState.upcomingInstructionSign),
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = (uiState.upcomingManeuverStreet ?: "Weiterfahren") + 
                                           if ((uiState.upcomingInstructionSign == 6 || uiState.upcomingInstructionSign == 7) && uiState.upcomingRoundaboutExit != null) " (Ausfahrt ${uiState.upcomingRoundaboutExit})" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Notice over the map (better route found in the background)
        uiState.routeNotice?.let { notice ->
            androidx.compose.ui.window.Popup(alignment = Alignment.TopCenter, onDismissRequest = { viewModel.dismissRouteNotice() }) {
                Surface(
                    modifier = Modifier.padding(top = 96.dp).clickable { viewModel.dismissRouteNotice() },
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1B5E20),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp
                ) {
                    Text(notice, color = Color.White, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
        }

        // Traffic rules at a border
        uiState.borderNotice?.let { notice ->
            androidx.compose.ui.window.Popup(alignment = Alignment.CenterEnd, onDismissRequest = { viewModel.dismissBorderNotice() }) {
                BorderNoticeCard(notice, onDetails = { viewModel.showRulesDetail(notice.country) }, onClose = { viewModel.dismissBorderNotice() })
            }
        }
        uiState.rulesDetail?.let { rules ->
            TrafficRulesDialog(rules, viewModel.rulesVehicleClasses(), onClose = { viewModel.dismissRulesDetail() })
        }

        // Error Dialog
        uiState.showErrorDialog?.let { message ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissErrorDialog() },
                title = { Text("Hinweis") },
                text = { Text(message) },
                confirmButton = {
                    Button(onClick = { viewModel.dismissErrorDialog() }) {
                        Text("OK")
                    }
                }
            )
        }

        // Resume Navigation Dialog
        val isSplashScreenGone = (uiState.isLocationDetermined && uiState.isMapReady && uiState.isInitialZoomPerformed) || uiState.forceExitSplash
        if (uiState.showResumeNavigationDialog && isSplashScreenGone) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissResumeDialog() },
                title = { Text("Zielführung fortsetzen?") },
                text = { 
                    Text("Möchtest du die Navigation zu '${uiState.savedNavigationDestination?.name ?: "deinem letzten Ziel"}' fortsetzen?")
                },
                confirmButton = {
                    Button(onClick = { viewModel.resumeNavigation() }) {
                        Text("Fortsetzen")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissResumeDialog() }) {
                        Text("Abbrechen")
                    }
                }
            )
        }

        // --- MAP CLICK DIALOG (Add Waypoint / Start New) ---
        showMapClickDialog?.let { point ->
            Dialog(onDismissRequest = { showMapClickDialog = null }) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.9f),
                    contentColor = Color.White,
                    tonalElevation = 8.dp,
                    modifier = Modifier.width(320.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Zieloptionen",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Was möchtest du mit diesem Standort tun?",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        
                        // Buttons
                        Button(
                            onClick = {
                                viewModel.addWaypoint(point)
                                showMapClickDialog = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Als Zwischenziel hinzufügen")
                        }
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Button(
                            onClick = {
                                val start = uiState.snappedLocation ?: uiState.rawLocation ?: LatLng(52.5200, 13.4050)
                                viewModel.calculateRoute(start, point)
                                showMapClickDialog = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Text("Zielführung hierhin starten")
                        }
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        TextButton(
                            onClick = { showMapClickDialog = null },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Abbrechen", color = Color.White.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }

        // --- CAMPING SUBMENU ---
        if (isCampingSubmenuOpen) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { 
                            isCampingSubmenuOpen = false
                            viewModel.clearCampingResults()
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Campingplatz suchen", style = MaterialTheme.typography.headlineMedium)
                    }

                    if (uiState.isNavigating) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.searchCamping(query = "", alongRoute = true) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Entlang Route")
                            }
                            Button(
                                onClick = { viewModel.searchCamping(query = "", location = uiState.destinationPoint) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Am Ziel")
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = campingSearchQuery,
                            onValueChange = { 
                                campingSearchQuery = it
                                viewModel.searchCamping(query = it)
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            placeholder = { Text("Ort eingeben für Campingplätze...") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            singleLine = true
                        )
                    }

                    if (uiState.isCampingSearchLoading) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(uiState.campingResults) { site ->
                                ListItem(
                                    headlineContent = { 
                                        Column {
                                            Text(site.name)
                                            if (site.campingFeatures.isNotEmpty()) {
                                                Row(
                                                    modifier = Modifier.padding(top = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    site.campingFeatures.forEach { feature ->
                                                        val icon = when(feature) {
                                                            CampingFeature.WATER -> Icons.Default.WaterDrop
                                                            CampingFeature.ELECTRICITY -> Icons.Default.Bolt
                                                            CampingFeature.WASTE -> Icons.Default.Delete
                                                            CampingFeature.WIFI -> Icons.Default.Wifi
                                                            CampingFeature.SHOWER -> Icons.Default.Shower
                                                            CampingFeature.PETS -> Icons.Default.Pets
                                                            CampingFeature.GREY_WATER -> Icons.Default.Waves
                                                            CampingFeature.BLACK_WATER -> Icons.Default.Wc
                                                        }
                                                        Icon(
                                                            imageVector = icon,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                            tint = MaterialTheme.colorScheme.secondary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    supportingContent = { Text(site.description) },
                                    leadingContent = { Icon(Icons.Default.Terrain, null, tint = MaterialTheme.colorScheme.primary) },
                                    modifier = Modifier.clickable {
                                        viewModel.onCampingSiteSelected(site)
                                        isCampingSubmenuOpen = false
                                    }
                                )
                                HorizontalDivider()
                            }
                            if (uiState.campingResults.isEmpty()) {
                                item {
                                    Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            if (uiState.isNavigating) "Wähle eine Option oben aus" else "Suche nach einem Ort",
                                            color = Color.Gray
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- CAMPING SELECTION DIALOG (Waypoint vs Destination) ---
        uiState.pendingCampingSite?.let { site ->
            AlertDialog(
                onDismissRequest = { viewModel.cancelCampingSelection() },
                title = { Text("Campingplatz hinzufügen") },
                text = { Text("Möchtest du '${site.name}' als Zwischenziel hinzufügen oder als neues Hauptziel festlegen?") },
                confirmButton = {
                    Button(onClick = { viewModel.addCampingAsWaypoint(site) }) {
                        Text("Zwischenziel")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.setCampingAsNewDestination(site) }) {
                        Text("Neues Ziel")
                    }
                }
            )
        }

        // --- FULL SCREEN FAVORITES & HISTORY OVERLAY ---
        if (isFavoritesOpen) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isFavoritesOpen = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Meine Ziele", style = MaterialTheme.typography.headlineMedium)
                    }

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        if (uiState.favorites.isNotEmpty()) {
                            item {
                                Text("Favoriten", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.primary)
                            }
                            items(uiState.favorites) { fav ->
                                DestinationItem(
                                    result = fav,
                                    isFavorite = true,
                                    onSelect = {
                                        isFavoritesOpen = false
                                        viewModel.selectSearchResult(fav)
                                        mapInstance?.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(fav.location, 19.0))
                                    },
                                    onToggleFavorite = { viewModel.toggleFavorite(fav) }
                                )
                                HorizontalDivider()
                            }
                        }

                        if (uiState.recentDestinations.isNotEmpty()) {
                            item {
                                Text("Letzte Ziele", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.primary)
                            }
                            items(uiState.recentDestinations) { recent ->
                                DestinationItem(
                                    result = recent,
                                    isFavorite = uiState.favorites.any { it.name == recent.name },
                                    onSelect = {
                                        isFavoritesOpen = false
                                        viewModel.selectSearchResult(recent)
                                        mapInstance?.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(recent.location, 19.0))
                                    },
                                    onToggleFavorite = { viewModel.toggleFavorite(recent) }
                                )
                                HorizontalDivider()
                            }
                        }
                        
                        if (uiState.favorites.isEmpty() && uiState.recentDestinations.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Noch keine Favoriten oder Ziele vorhanden.", style = MaterialTheme.typography.bodyLarge, color = Color.Gray)
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- FULL SCREEN MAP MANAGEMENT OVERLAY ---
        if (isMapManagementOpen) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    // Header with Back Button
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isMapManagementOpen = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Einstellungen & Karten", 
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }
                    
                    HorizontalDivider()
                    
                    LazyColumn(modifier = Modifier.weight(1f).padding(top = 16.dp)) {
                        item {
                            MenuSection(title = "Allgemein", icon = Icons.Default.Settings) {
                                Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                                    ListItem(
                                        headlineContent = { Text("Heimatadresse") },
                                        supportingContent = { Text(uiState.homeAddress?.name ?: "Nicht festgelegt") },
                                        leadingContent = { Icon(Icons.Default.Home, null) },
                                        trailingContent = {
                                            TextButton(onClick = { 
                                                isSettingHome = true
                                                isSearchOverlayVisible = true 
                                            }) {
                                                Text(if (uiState.homeAddress == null) "Einrichten" else "Ändern")
                                            }
                                        }
                                    )
                                    ListItem(
                                        headlineContent = { Text("Display-Energiesparmodus") },
                                        supportingContent = { Text("Bildschirm bei gerader Strecke automatisch abdunkeln") },
                                        leadingContent = { Icon(Icons.Default.Bolt, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.isPowerSaveModeEnabled,
                                                onCheckedChange = { viewModel.togglePowerSaveMode() }
                                            )
                                        }
                                    )
                                    ListItem(
                                        headlineContent = { Text("Demo Modus") },
                                        supportingContent = { Text("Virtuelle Fahrt entlang der Route simulieren") },
                                        leadingContent = { Icon(Icons.Default.PlayArrow, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.isDemoMode,
                                                onCheckedChange = { viewModel.toggleDemoMode() }
                                            )
                                        }
                                    )
                                    if (uiState.isDemoMode) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Demo-Tempo", style = MaterialTheme.typography.labelMedium, color = Color.Gray, modifier = Modifier.padding(end = 8.dp))
                                            listOf(1, 2, 4, 8).forEach { factor ->
                                                val isSelected = uiState.demoSpeedFactor == factor
                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(36.dp)
                                                        .clickable { viewModel.setDemoSpeedFactor(factor) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.3f),
                                                    border = if (isSelected) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text("${factor}×", color = if (isSelected) Color.White else Color.Gray, style = MaterialTheme.typography.labelLarge)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
                                    Text("Routen-Optimierung", style = MaterialTheme.typography.labelMedium, color = Color.Gray, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            RoutingMode.FASTEST to "Schnellste",
                                            RoutingMode.SHORTEST to "Kürzeste"
                                        ).forEach { (mode, label) ->
                                            val isSelected = uiState.routingMode == mode
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(40.dp)
                                                    .clickable { viewModel.setRoutingMode(mode) },
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.3f),
                                                border = if (isSelected) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(label, color = if (isSelected) Color.White else Color.Gray, style = MaterialTheme.typography.labelLarge)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        item {
                            MenuSection(title = "Karten-Optionen", icon = Icons.Default.Layers) {
                                Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                                    ListItem(
                                        headlineContent = { Text("Interessenpunkte (POIs) anzeigen") },
                                        leadingContent = { Icon(Icons.Default.Place, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.showPois,
                                                onCheckedChange = { viewModel.togglePois() }
                                            )
                                        }
                                    )
                                    ListItem(
                                        headlineContent = { Text("3D-Gebäude anzeigen") },
                                        leadingContent = { Icon(Icons.Default.Domain, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.showBuildings,
                                                onCheckedChange = { viewModel.toggleBuildings() }
                                            )
                                        }
                                    )
                                    ListItem(
                                        headlineContent = { Text("Automatischer Zoom (Navigation)") },
                                        leadingContent = { Icon(Icons.Default.Navigation, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.isAutoZoomEnabled,
                                                onCheckedChange = { viewModel.toggleAutoZoom() }
                                            )
                                        }
                                    )
                                    ListItem(
                                        headlineContent = { Text("Einheit Geschwindigkeit") },
                                        supportingContent = { Text(if (uiState.isMphEnabled) "Meilen pro Stunde (mph)" else "Kilometer pro Stunde (km/h)") },
                                        leadingContent = { Icon(Icons.Default.SignalCellularAlt, null) },
                                        trailingContent = {
                                            Switch(
                                                checked = uiState.isMphEnabled,
                                                onCheckedChange = { viewModel.toggleSpeedUnit() }
                                            )
                                        }
                                    )

                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
                                    Text("Kartendesign", style = MaterialTheme.typography.labelMedium, color = Color.Gray, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            com.example.campernavigator.ui.map.MapMode.AUTO to "Auto",
                                            com.example.campernavigator.ui.map.MapMode.DAY to "Tag",
                                            com.example.campernavigator.ui.map.MapMode.NIGHT to "Nacht"
                                        ).forEach { (mode, label) ->
                                            Button(
                                                onClick = { viewModel.setMapMode(mode) },
                                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                                    containerColor = if (uiState.mapMode == mode) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f)
                                                ),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(label)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        item {
                            MenuSection(title = "AR-Navigation", icon = Icons.Default.ViewInAr) {
                                ArSettingsSection(uiState.arSettings) { viewModel.updateArSettings(it) }
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        if (uiState.availableCameras.isNotEmpty()) {
                            item {
                                MenuSection(title = "Kamerasystem", icon = Icons.Default.Videocam) {
                                    Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                                        Text(
                                            "Wähle eine Kamera für die Rückfahr- oder Seitenansicht:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.Gray,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )
                                        
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            uiState.availableCameras.forEach { cameraId ->
                                                val isSelected = uiState.selectedCameraId == cameraId
                                                Button(
                                                    onClick = { viewModel.selectCamera(cameraId) },
                                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f)
                                                    ),
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(8.dp)
                                                ) {
                                                    Text("Kamera $cameraId")
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(24.dp))
                            }
                        }

                        item {
                            MenuSection(title = "Fahrzeug-Konfiguration", icon = Icons.Default.RvHookup) {
                                ListItem(
                                    headlineContent = { Text("Mit Anhänger") },
                                    supportingContent = {
                                        val v = uiState.selectedVehicle
                                        Text("Routet als Gespann: + ${String.format("%.1f", v.trailerLength)} m, " +
                                            "+ ${String.format("%.1f", v.trailerWeight)} t (aus dem Fahrzeugpaket)")
                                    },
                                    leadingContent = { Icon(Icons.Default.RvHookup, null) },
                                    trailingContent = {
                                        Switch(
                                            checked = uiState.hasTrailer,
                                            onCheckedChange = { viewModel.toggleTrailer() }
                                        )
                                    }
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        item {
                            MenuSection(title = "Kartenverwaltung", icon = Icons.Default.Map) {
                                MapManagementSection(
                                    state = uiState.downloadState,
                                    countries = uiState.installedCountries,
                                    legacyMapBytes = uiState.legacyMapBytes,
                                    isValidating = uiState.isValidatingFile,
                                    validationError = uiState.fileValidationError,
                                    onValidateFile = { uri, onSuccess -> viewModel.validateMapFile(uri, onSuccess) },
                                    onClearValidationError = { viewModel.clearFileValidationError() },
                                    onImportLocalRegion = { name, uri -> viewModel.importRegion(name, uri) },
                                    onDeleteRegion = { viewModel.deleteRegion(it) },
                                    onDeleteLegacy = { viewModel.deleteLegacyMapData() },
                                    onClearAll = { viewModel.clearAllRoutingData() },
                                    onCancelImport = { viewModel.cancelMapImport() }
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        item {
                            MenuSection(title = "Fahrzeugverwaltung", icon = Icons.Default.DirectionsCar) {
                                VehicleManagementSection(
                                    state = uiState.vehicleImportState,
                                    installedVehicleIds = uiState.installedVehicleIds,
                                    activeVehicleId = uiState.activeVehicleId,
                                    onImportVehicle = { name, uri -> viewModel.importVehicle(name, uri) },
                                    onDeleteVehicle = { viewModel.deleteVehicle(it) },
                                    onLoadVehicle = { viewModel.loadVehicle(it) }
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                        }

                        if (uiState.supportedEncodedValues.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(24.dp))
                                MenuSection(title = "Aktive Routing-Parameter", icon = Icons.Default.SignalCellularAlt) {
                                    Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                                        Text(
                                            "Folgende Fahrzeugmaße werden bei der Routenberechnung berücksichtigt:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.Gray
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        
                                        val profile = uiState.selectedVehicle
                                        // With trailer the route uses the combination's length and weight.
                                        val trailerOn = uiState.hasTrailer
                                        val length = profile.length + if (trailerOn) profile.trailerLength else 0.0
                                        val weight = profile.weight + if (trailerOn) profile.trailerWeight else 0.0
                                        val parameters = mutableListOf(
                                            "Max. Höhe" to "${String.format("%.2f", profile.height)} m",
                                            "Max. Breite" to "${String.format("%.2f", profile.width)} m",
                                            "Gewicht" to "${String.format("%.1f", weight)} t",
                                            "Länge" to "${String.format("%.1f", length)} m"
                                        )
                                        
                                        if (uiState.hasTrailer) {
                                            parameters.add("Gespann" to "Aktiv")
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                                .padding(16.dp)
                                        ) {
                                            parameters.chunked(2).forEach { rowItems ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                                ) {
                                                    rowItems.forEach { (label, value) ->
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                                                            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                        }
                                                    }
                                                    if (rowItems.size == 1) {
                                                        Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                        
                                        Spacer(Modifier.height(16.dp))
                                        Text(
                                            "Hinweis: Die Route wird unter Berücksichtigung dieser Durchfahrtsbeschränkungen berechnet.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.Gray.copy(alpha = 0.6f),
                                            lineHeight = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- FULL SCREEN SEARCH OVERLAY ---
        if (isSearchOverlayVisible) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top Input Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { 
                            isSearchOverlayVisible = false
                            isSettingHome = false
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { 
                                searchQuery = it
                                viewModel.search(it)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester),
                            placeholder = { Text("Ziel suchen...") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { 
                                        searchQuery = ""
                                        viewModel.search("")
                                    }) {
                                        Icon(Icons.Default.Clear, "Löschen")
                                    }
                                }
                            },
                            singleLine = true
                        )
                    }

                    // Results List
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(uiState.searchResults) { result ->
                            ListItem(
                                headlineContent = { Text(result.name) },
                                supportingContent = { Text(result.description) },
                                leadingContent = { Icon(Icons.Default.Flag, null) },
                                modifier = Modifier.clickable {
                                    searchQuery = result.name
                                    if (isSettingHome) {
                                        viewModel.setHomeAddress(result)
                                        isSettingHome = false
                                        isSearchOverlayVisible = false
                                        isMapManagementOpen = true // Back to settings
                                    } else {
                                        // The camera is moved by the route overview once the route is calculated.
                                        viewModel.selectSearchResult(result)
                                        isSearchOverlayVisible = false
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }

                // Auto-Focus when visible
                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }
            }
        }
        }
    }

    // Auto zoom & tilt during driving (OEM Style Floating Camera)
    LaunchedEffect(uiState.suggestedZoom, uiState.suggestedTilt, uiState.isNavigating, uiState.isNorthUp) {
        val map = mapInstance ?: return@LaunchedEffect
        // Hard-limit to 19.0 (approx 25m) also enforce in UI-Layer
        var zoom = (uiState.suggestedZoom ?: return@LaunchedEffect).coerceAtMost(19.0)
        
        // MANDATORY: Set tilt to 0.0 when North-Up is active
        val tilt = if (uiState.isNorthUp) 0.0 else (uiState.suggestedTilt ?: 45.0)
        
        // Quantize zoom to 0.1 steps for stable "steps"
        zoom = Math.round(zoom * 10.0) / 10.0
        
        // Only zoom when tracking is active AND we're not manually moving camera
        if (isCameraTracking && !isSystemMovingCamera) {
            if (uiState.isNavigating) {
                // Strict tracking: We use internal LocationComponent methods.
                // This keeps the CCP exactly at its screen position.
                // We enforce the correct mode here, in case it was lost.
                val targetMode = if (uiState.isNorthUp) CameraMode.TRACKING else CameraMode.TRACKING_GPS
                if (map.locationComponent.cameraMode != targetMode) {
                    map.locationComponent.cameraMode = targetMode
                }
                
                // OEM Style: Shorter animations (500ms) prevent stalls on rapid changes
                map.locationComponent.zoomWhileTracking(zoom, 500)
                map.locationComponent.tiltWhileTracking(tilt, 500)
            } else {
                isSystemMovingCamera = true
                map.animateCamera(
                    org.maplibre.android.camera.CameraUpdateFactory.zoomTo(zoom),
                    1500, // Reduced from 3000ms for more responsive tracking
                    object : MapLibreMap.CancelableCallback {
                        override fun onFinish() { isSystemMovingCamera = false }
                        override fun onCancel() { isSystemMovingCamera = false }
                    }
                )
            }
        }
    }

    // Zoom camera to location once available (on startup)
    LaunchedEffect(mapInstance, hasInitialLocationZoom, uiState.isNavigating, uiState.rawLocation, mapView.height, uiState.isMapReady) {
        val map = mapInstance ?: return@LaunchedEffect
        if (!uiState.isMapReady || hasInitialLocationZoom || uiState.isNavigating || mapView.height <= 0) {
            // android.util.Log.d("MapScreen", "InitialZoom skip: Ready=${uiState.isMapReady}, Done=$hasInitialLocationZoom, Nav=${uiState.isNavigating}, H=${mapView.height}")
            return@LaunchedEffect
        }

        uiState.rawLocation?.let { loc ->
            FileLogger.log("MapScreen: TRIGGERING INITIAL ZOOM to $loc")
            isSystemMovingCamera = true
            viewModel.setCameraTracking(true) // Force tracking on first fix
            
// Padding ensure CCP lands in lower third
            updateMapPadding()
            
            map.animateCamera(
                org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(loc, 17.5),
                1500,
                object : MapLibreMap.CancelableCallback {
                    override fun onFinish() {
                        if (uiState.isMapReady) {
                            try {
                                map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING
                            } catch (e: Exception) {
                                android.util.Log.e("MapScreen", "onFinish LocationComponent error: ${e.message}")
                            }
                        }
                        hasInitialLocationZoom = true
                        viewModel.setCameraTracking(true)
                        isSystemMovingCamera = false
                        viewModel.setInitialZoomPerformed(true)
                        resetCameraTracking() // Ensure perfect alignment
                    }
                    override fun onCancel() {
                        if (uiState.isMapReady) {
                            try {
                                map.locationComponent.cameraMode = org.maplibre.android.location.modes.CameraMode.TRACKING
                            } catch (e: Exception) {
                                android.util.Log.e("MapScreen", "onCancel LocationComponent error: ${e.message}")
                            }
                        }
                        hasInitialLocationZoom = true
                        viewModel.setCameraTracking(true)
                        isSystemMovingCamera = false
                        viewModel.setInitialZoomPerformed(true)
                    }
                }
            )
        }
    }

    val displayLocation = uiState.snappedLocation ?: uiState.rawLocation
    LaunchedEffect(displayLocation, uiState.currentBearing, uiState.currentSpeed) {
        val loc = displayLocation ?: return@LaunchedEffect
        val now = android.os.SystemClock.elapsedRealtime()
        if (feedTiming[0] > 0L) {
            val measured = (now - feedTiming[0]).coerceIn(100L, 2000L)
            feedTiming[1] = (feedTiming[1] * 7 + measured * 3) / 10
        }
        feedTiming[0] = now
        
        val dummyLocation = android.location.Location("fused").apply {
            latitude = loc.latitude
            longitude = loc.longitude
            time = System.currentTimeMillis()
            accuracy = 5f
            altitude = uiState.currentAltitude ?: 0.0
            bearing = GeoUtil.normalizeBearing(uiState.currentBearing)
            speed = uiState.currentSpeed
        }
        
        snappedLocationEngine.feed(
            location = dummyLocation,
            snapped = loc,
            bearing = GeoUtil.normalizeBearing(uiState.currentBearing),
            speed = uiState.currentSpeed
        )
    }

    // --- STATIC MAP CONTENT (Markers, Full Route) ---
    LaunchedEffect(uiState.currentRoute, uiState.routeChoices, uiState.startPoint, uiState.destinationPoint, styleUpdateTrigger, mapInstance) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        // Note: We no longer check style.isFullyLoaded since local styles
        // often take longer to report this status, but can still render anyway.

        // We clear the map only for markers and annotations
        map.clear()
        
        uiState.waypoints.forEachIndexed { index, point ->
            map.addMarker(MarkerOptions().position(point).title("Waypoint ${index + 1}"))
        }
        uiState.destinationPoint?.let { map.addMarker(MarkerOptions().position(it).title("Destination")) }

        // Display traffic events
        uiState.trafficEvents.forEach { event ->
            map.addMarker(
                MarkerOptions()
                    .position(event.location)
                    .title(event.headline)
                    .snippet(event.description)
            )
        }

        uiState.currentRoute?.let { route ->
            android.util.Log.d("MapScreen", "Drawing route with ${route.points.size} points. Start: ${route.points.firstOrNull()?.latitude},${route.points.firstOrNull()?.longitude}")
            // Update full route in GeoJsonSource
            var source = style.getSourceAs<GeoJsonSource>(FULL_ROUTE_SOURCE_ID)
            if (source == null) {
                android.util.Log.w("MapScreen", "Route source '$FULL_ROUTE_SOURCE_ID' not found! Reinitializing layers...")
                setupRouteLayers(style)
                source = style.getSourceAs<GeoJsonSource>(FULL_ROUTE_SOURCE_ID)
            }

            if (source != null) {
                val points = route.points.map { Point.fromLngLat(it.longitude, it.latitude) }
                source.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(points))))
                // the other routes of the choice, grey below
                val alternatives = uiState.routeChoices.withIndex().filter { it.value.route !== route }.map { (i, c) ->
                    Feature.fromGeometry(LineString.fromLngLats(c.route.points.map { Point.fromLngLat(it.longitude, it.latitude) }))
                        .also { it.addNumberProperty("index", i) }
                }
                style.getSourceAs<GeoJsonSource>(ALT_ROUTE_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(alternatives))
                android.util.Log.i("MapScreen", "GeoJsonSource successfully updated.")
            } else {
                android.util.Log.e("MapScreen", "CRITICAL: GeoJsonSource could not be created.")
            }

            // Only zoom when we're NOT navigating - let navigation control camera
            if (route.points.isNotEmpty() && !uiState.isNavigating) {
                // Camera zoom is now controlled via CENTRAL LOGIC to avoid conflicts.
                android.util.Log.d("MapScreen", "Route drawn. Camera handover to central logic.")
            }
        } ?: run {
            android.util.Log.d("MapScreen", "No route present, clearing overlays.")
            // Clear route
            style.getSourceAs<GeoJsonSource>(FULL_ROUTE_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            style.getSourceAs<GeoJsonSource>(ALT_ROUTE_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            style.getSourceAs<GeoJsonSource>(TRAVELED_PATH_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            style.getSourceAs<GeoJsonSource>(TRAVELED_TAIL_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            committedTraveledIdx[0] = -1
        }
    }

    // --- DYNAMIC MAP CONTENT (Traveled Path Overlay) ---
    LaunchedEffect(uiState.routeProjection, uiState.lastRoutePointIndex, uiState.isNavigating, styleUpdateTrigger, mapInstance) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (!style.isFullyLoaded) return@LaunchedEffect

        if (!uiState.isNavigating || uiState.currentRoute == null) {
            style.getSourceAs<GeoJsonSource>(TRAVELED_PATH_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            style.getSourceAs<GeoJsonSource>(TRAVELED_TAIL_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            committedTraveledIdx[0] = -1
            return@LaunchedEffect
        }

        // If we have no route projection (off-route), leave line at last known point
        // to avoid visual jumps.
        val projection = uiState.routeProjection ?: return@LaunchedEffect

        uiState.currentRoute?.let { route ->
            val routePoints = route.points
            if (style.getSource(TRAVELED_TAIL_SOURCE_ID) == null) setupRouteLayers(style)
            val source = style.getSourceAs<GeoJsonSource>(TRAVELED_PATH_SOURCE_ID) ?: return@LaunchedEffect
            val tailSource = style.getSourceAs<GeoJsonSource>(TRAVELED_TAIL_SOURCE_ID) ?: return@LaunchedEffect

            // Buffer logic: the vehicle symbol glides to every new position over one update interval,
            // so it trails the data by about speed * interval. The gray line ends that far behind the
            // projection, so it never appears "in front" of the vehicle nose.
            val bufferMeters = 3.0 + uiState.currentSpeed.coerceAtLeast(0f) * feedTiming[1] / 1000.0
            var remaining = bufferMeters
            var lastPos = projection
            var currentIdx = uiState.lastRoutePointIndex.coerceAtMost(routePoints.size - 1)
            var bufferPoint = projection
            
            fun dist(p1: LatLng, p2: LatLng): Double {
                val r = 6371000.0
                val dLat = Math.toRadians(p2.latitude - p1.latitude)
                val dLon = Math.toRadians(p2.longitude - p1.longitude)
                val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                        Math.cos(Math.toRadians(p1.latitude)) * Math.cos(Math.toRadians(p2.latitude)) *
                        Math.sin(dLon / 2) * Math.sin(dLon / 2)
                return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
            }

            while (currentIdx >= 0 && remaining > 0) {
                val prev = routePoints[currentIdx]
                val d = dist(lastPos, prev)
                if (d > remaining) {
                    val ratio = (d - remaining) / d
                    bufferPoint = LatLng(
                        prev.latitude + (lastPos.latitude - prev.latitude) * ratio,
                        prev.longitude + (lastPos.longitude - prev.longitude) * ratio
                    )
                    remaining = 0.0
                } else {
                    remaining -= d
                    lastPos = prev
                    bufferPoint = prev
                    currentIdx--
                }
            }

            // Committed part: the long line up to a vertex behind the buffer point. Rewriting it forces the map to
            // re-tile the whole line and rebuild GL buffers, so it only grows in steps of a few vertices; the
            // small tail source carries the vertices in between.
            val commitStepVertices = 12
            val tailIdx = currentIdx.coerceIn(0, routePoints.size - 1)
            if (committedTraveledIdx[0] < 0 || tailIdx < committedTraveledIdx[0] || tailIdx - committedTraveledIdx[0] >= commitStepVertices) {
                val committed = routePoints.subList(0, tailIdx + 1)
                    .map { Point.fromLngLat(it.longitude, it.latitude) }
                source.setGeoJson(
                    if (committed.size >= 2) FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(committed)))
                    else FeatureCollection.fromFeatures(emptyArray())
                )
                committedTraveledIdx[0] = tailIdx
            }

            // Tail: from the last committed vertex over the vertices passed since to the buffer point, rewritten on every update.
            val tailPoints = ArrayList<Point>(tailIdx - committedTraveledIdx[0] + 2)
            for (i in committedTraveledIdx[0]..tailIdx) tailPoints.add(Point.fromLngLat(routePoints[i].longitude, routePoints[i].latitude))
            tailPoints.add(Point.fromLngLat(bufferPoint.longitude, bufferPoint.latitude))
            tailSource.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(tailPoints))))
        }
    }

    // CENTRAL LOGIC: Camera tracking & mode switching (navigation, overview, free driving)
    LaunchedEffect(uiState.isNavigating, uiState.isNorthUp, uiState.currentRoute, uiState.routeChoices.size, mapInstance) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.style
        if (style == null || !style.isFullyLoaded) return@LaunchedEffect

        val isNavigating = uiState.isNavigating
        val route = uiState.currentRoute

        try {
            if (isNavigating) {
                // CASE 1: Guidance starts or is active
                if (!wasNavigating) {
                    android.util.Log.d("MapScreen", "Navigation started -> Reset tracking")
                    resetCameraTracking()
                    lastZoomedRoute = null // Reset so we zoom again next time
                }
            } else if (route != null) {
                // CASE 2: Route overview (route preview)
                // We only perform zoom if route is NEW or we just came from navigation.
                // We also check distance change if route was only slightly corrected.
                // Selecting another route of the choice does not move the camera; a new recommended route or new
                // alternatives do.
                val overviewRoute = uiState.routeChoices.firstOrNull()?.route ?: route
                val overviewCount = uiState.routeChoices.size
                val isNewRoute = overviewRoute !== lastZoomedRoute || overviewCount != lastZoomedCount
                
                if (isNewRoute || wasNavigating) {
                    android.util.Log.d("MapScreen", "Route overview active (New: $isNewRoute, WasNav: $wasNavigating) -> Zoom")
                    
                    // MANDATORY: First stop all animations
                    map.cancelTransitions()
                    map.locationComponent.cameraMode = CameraMode.NONE
                    viewModel.setCameraTracking(false)
                    isSystemMovingCamera = true
                    overviewPaddingActive[0] = true

                    val routePoints = if (uiState.routeChoices.isEmpty()) route.points else uiState.routeChoices.flatMap { it.route.points }
                    resetTrackingJob[0]?.cancel()
                    resetTrackingJob[0] = cameraScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            // The map padding glides to 0 first. Setting it directly and resetting tilt/bearing with
                            // moveCamera made the view jump before the overview animation even started.
                            glidePaddingTo(0, 0, CAMERA_PADDING_GLIDE_MS)

                            val builder = LatLngBounds.Builder()
                            routePoints.forEach { builder.include(it) }
                            val bounds = builder.build()

                            // Dynamic percent padding (OEM Style: centering in free area)
                            val w = mapView.width.coerceAtLeast(100)
                            val h = mapView.height.coerceAtLeast(100)

                            val padLeft = (w * 0.15).toInt()  // 15% space for menu
                            val padRight = (w * 0.42).toInt() // 42% space for info card (generous)
                            val padTop = (h * 0.15).toInt()
                            val padBottom = (h * 0.15).toInt()

                            android.util.Log.d("MapScreen", "Starte Overview-Zoom: L=$padLeft, T=$padTop, R=$padRight, B=$padBottom")

                            // Center, zoom, tilt and bearing (both 0 to avoid distortion) in a single animation.
                            val target = map.getCameraForLatLngBounds(
                                bounds, intArrayOf(padLeft, padTop, padRight, padBottom), 0.0, 0.0
                            )
                            val update = if (target != null) {
                                org.maplibre.android.camera.CameraUpdateFactory.newCameraPosition(target)
                            } else {
                                org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(
                                    bounds, padLeft, padTop, padRight, padBottom
                                )
                            }

                            map.animateCamera(
                                update,
                                2000,
                                object : MapLibreMap.CancelableCallback {
                                    override fun onFinish() { isSystemMovingCamera = false }
                                    override fun onCancel() { isSystemMovingCamera = false }
                                }
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e("MapScreen", "Fehler beim Übersichts-Zoom", e)
                            isSystemMovingCamera = false
                        }
                    }
                    lastZoomedRoute = overviewRoute
                    lastZoomedCount = overviewCount
                }
            } else {
                // FALL 3: Freies Fahren (keine Route, keine Navigation)
                // If we just finished navigation or overview, jump back.
                val hadRoute = lastZoomedRoute != null
                if (wasNavigating || hadRoute) {
                    android.util.Log.d("MapScreen", "Nav/Route beendet -> Rücksprung zum GPS")
                    lastZoomedRoute = null
                    
                    if (uiState.snappedLocation != null || uiState.rawLocation != null) {
                        viewModel.setCameraTracking(true)
                        resetCameraTracking()
                        isWaitingForFirstFixAfterStop = false
                    } else {
                        isWaitingForFirstFixAfterStop = true
                    }
                } else if (uiState.isCameraTracking) {
                    // Normales Tracking sicherstellen (z.B. nach App-Resume)
                    if (map.locationComponent.cameraMode == CameraMode.NONE) {
                        resetCameraTracking()
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("MapScreen", "Kamera-Update fehlgeschlagen: ${e.message}")
        }
        
        wasNavigating = isNavigating
    }

    // TRIGGER: Padding aktualisieren, sobald der initiale Zoom durch ist
    LaunchedEffect(uiState.isInitialZoomPerformed) {
        if (uiState.isInitialZoomPerformed) {
            android.util.Log.d("MapScreen", "Initialer Zoom beendet, aktualisiere Padding auf Soll-Position.")
            updateMapPadding()
        }
    }

    // TRIGGER: Sofortige Reaktion auf Launcher-Sichtbarkeit (Home/Nav Wechsel)
    LaunchedEffect(uiState.navigationUiMode) {
        Log.d(
            "MapScreen",
            "navigationUiMode=${uiState.navigationUiMode} -> update padding, touch area, and overlays"
        )

        if (uiState.navigationUiMode == NavigationUiMode.HOME) {
            // Im HOME-Modus alle Overlays/Menüs schließen, damit die Karte mit CCP direkt sichtbar ist
            isMenuOpen = false
            isPanelExpanded = false
            isMapManagementOpen = false
            isFavoritesOpen = false
            isCampingSubmenuOpen = false
            isSearchOverlayVisible = false
            isSettingHome = false
            showMapClickDialog = null
        }

        // Sanftes, langsames Ueberblenden der Karte und des CCP beim HOME/NAVI-Wechsel
        val map = mapInstance
        val w = mapView.width
        val h = mapView.height
        if (map != null && uiState.isInitialZoomPerformed && w > 0 && h > 0 && !overviewPaddingActive[0]) {
            val from = map.padding
            val to = calculateNavigationSafeArea(uiState.navigationUiMode, w, h)
            val targetLeft = to.left
            val targetTop = to.top

            if (from[0] != targetLeft || from[1] != targetTop) {
                FileLogger.log("MapScreen: padding transition ${uiState.navigationUiMode} (${from[0]},${from[1]}) -> ($targetLeft,$targetTop)")
                // While tracking, only paddingWhileTracking moves the camera steadily without a new GPS fix
                // (setPadding/applyStyle/paddingTo alone do not visibly move the map).
                glidePaddingTo(targetLeft, targetTop, PADDING_TRANSITION_MS)
            }
        }

        // Erst jetzt gilt der neue Modus als angewendet (bei Abbruch durch einen neuen Wechsel bleibt der Guard aktiv).
        paddingAppliedMode[0] = uiState.navigationUiMode
        updateMapPadding()
    }

    // AR view: glide map and CCP right, then show the view the moment the glide ends. On hiding, the view
    // goes first and the map glides back right away. Leaving FULLSCREEN is handled by the mode transition above.
    LaunchedEffect(arMapShifted) {
        if (!arMapShifted) arMapReady = false
        val map = mapInstance
        val w = mapView.width
        val h = mapView.height
        if (map != null && uiState.isInitialZoomPerformed && w > 0 && h > 0 && !overviewPaddingActive[0] &&
            uiState.navigationUiMode == NavigationUiMode.FULLSCREEN &&
            paddingAppliedMode[0] == NavigationUiMode.FULLSCREEN
        ) {
            val to = calculateNavigationSafeArea(NavigationUiMode.FULLSCREEN, w, h)
            FileLogger.log("MapScreen: AR map shift=$arMapShifted -> padding (${to.left},${to.top})")
            glidePaddingTo(to.left, to.top, AR_MAP_GLIDE_MS.toLong(), androidx.compose.animation.core.EaseInOutCubic)
            updateMapPadding()
        }
        if (arMapShifted) arMapReady = true
    }

    // TRIGGER: Sofortige Reaktion auf den Orientierungs-Toggle
    LaunchedEffect(uiState.isNorthUp) {
        if (styleUpdateTrigger == 0) return@LaunchedEffect // Warte bis Karte initial geladen ist
        android.util.Log.d("MapScreen", "Orientierung gewechselt: NorthUp=${uiState.isNorthUp} -> Reset Tracking")
        
        // Wir nutzen die bestehende reset-Logik, da diese setCameraMode verwendet.
        // setCameraMode unterbricht das Tracking NICHT, im Gegensatz zu animateCamera.
        resetCameraTracking()
    }

    // Map Style Effect (Night Mode / Local Tiles / Offline Fallback)
    // Der Offline-Stil haengt nicht vom reinen Netzstatus ab, sobald lokale Kacheln existieren:
    // Key daher auf das Ergebnis, damit ein Netz-Wechsel beim Boot den Stil nicht mehrfach neu laedt.
    val useOfflineStyle = uiState.isOffline || uiState.onlineMapUnavailable ||
        (uiState.hasLocalTiles && uiState.localMBTilesPath != null)
    LaunchedEffect(mapInstance, uiState.isNightMode, uiState.hasLocalTiles, uiState.activeRegionId, uiState.tilesRegionId, useOfflineStyle, uiState.onlineTilesReady, styleReloadNonce) {
        val map = mapInstance ?: return@LaunchedEffect
        // Erst nach dem lokalen Start online nachladen (Neuladen des Stils holt alle Kacheln erneut).
        com.example.campernavigator.util.TileInterceptor.onlineEnabled = uiState.onlineTilesReady
        
        // Kacheln kommen nur aus einer Region mit MBTiles; sonst aus der gebuendelten Fallback-Karte.
        val regionId = uiState.tilesRegionId ?: "fallback"
        
        val builder = Style.Builder()
        val isOfflineMode = useOfflineStyle
        val defaultBgColor = if (uiState.isNightMode) "#1e293b" else "#efede6"
        
        // Zoomgrenze der Kacheldaten, damit MapLibre ueber den Daten nur hochskaliert statt falsche Kacheln anzufragen
        val tilesPath = if (isOfflineMode) com.example.campernavigator.util.LocalTileRegistry.getPath(regionId) else null
        val tileMinZoom = tilesPath?.let {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.campernavigator.util.MBTilesManager.getMinZoom(it)
            }
        } ?: 0
        val tileMaxZoom = tilesPath?.let {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.campernavigator.util.MBTilesManager.getMaxZoom(it)
            }
        } ?: 14

        if (isOfflineMode) {
            try {
                // Vollstaendiger Tag/Nacht-Stil (wie online), Sprites und Schriften kommen aus den Assets.
                val styleAsset = if (uiState.isNightMode) "offline_map/style_night.json" else "offline_map/style_day.json"
                val template = try {
                    context.assets.open(styleAsset).bufferedReader().use { it.readText() }
                } catch (e: java.io.IOException) {
                    FileLogger.log("MapScreen: $styleAsset missing, using minimal offline_style.json")
                    context.assets.open("offline_style.json").bufferedReader().use { it.readText() }
                        .replace("#efede6", defaultBgColor)
                }
                val encodedRegion = android.net.Uri.encode(regionId) +
                    // Eigene URL fuer die Online-Phase, damit MapLibre die lokal gecachten Kacheln nicht wiederverwendet.
                    if (uiState.onlineTilesReady) "&src=online" else ""
                FileLogger.log("MapScreen: Offline style region=$regionId path=$tilesPath minzoom=$tileMinZoom maxzoom=$tileMaxZoom")
                val finalJson = template
                    .replace("PLACEHOLDER_REGION", encodedRegion)
                    .replace("PLACEHOLDER_MINZOOM", tileMinZoom.coerceIn(0, 22).toString())
                    .replace("PLACEHOLDER_MAXZOOM", tileMaxZoom.coerceIn(0, 22).toString())
                
                Log.d("MapScreen", "Lade Offline-Stil (isOffline=${uiState.isOffline}, region=$regionId)")
                builder.fromJson(finalJson)
            } catch (e: Exception) {
                Log.e("MapScreen", "Error loading offline style, using simple background fallback", e)
                builder.fromJson("""{"version": 8, "sources": {}, "layers": [{"id": "background", "type": "background", "paint": {"background-color": "$defaultBgColor"}}]}""")
            }
        } else {
            val url = if (uiState.isNightMode) "https://tiles.openfreemap.org/styles/fiord" 
                     else "https://tiles.openfreemap.org/styles/liberty"
                                     
            android.util.Log.d("MapScreen", "Wechsle zu Online-Stil (URI): $url")
            builder.fromUri(url)
        }
            
        var styleLoaded = false
        map.setStyle(builder) { style ->
            styleLoaded = true
            Log.i("MapScreen", "Stil erfolgreich gesetzt (Offline=$isOfflineMode)")
            updateMapPadding()
            enableLocation(map)
            setupRouteLayers(style)
            styleUpdateTrigger++
            viewModel.setMapReady(true)

            // Kamera nur vor dem initialen Zoom setzen; ein spaeteres Neuladen (z.B. Online-Nachladen)
            // darf Zoom und Position des Nutzers nicht zuruecksetzen.
            if (!uiState.isInitialZoomPerformed) uiState.rawLocation?.let { loc ->
                try {
                    map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(loc, 17.5))
                } catch (e: Exception) {}
            }
        }

        // Ohne Netz und ohne Kartendaten darf der Start nicht an einem haengenden Stil scheitern.
        delay(if (isOfflineMode) 2000L else 8000L)
        if (!styleLoaded) {
            if (!isOfflineMode) {
                // Online-Stil nicht ladbar: Bei fehlenden lokalen Kartendaten gebuendelte Karte (Marienplatz) nutzen.
                FileLogger.log("MapScreen: Online style timeout after 8s. Falling back to bundled offline map.")
                viewModel.setOnlineMapUnavailable(true)
                return@LaunchedEffect
            }
            FileLogger.log("MapScreen: Offline style not loaded after 2s. Using plain background style.")
            map.setStyle(Style.Builder().fromJson("""{"version": 8, "sources": {}, "layers": [{"id": "background", "type": "background", "paint": {"background-color": "$defaultBgColor"}}]}""")) { style ->
                styleLoaded = true
                updateMapPadding()
                enableLocation(map)
                setupRouteLayers(style)
                styleUpdateTrigger++
                viewModel.setMapReady(true)
            }
        }
    }

    // Map Options Effect (POIs, Buildings)
    LaunchedEffect(mapInstance, uiState.showPois, uiState.showBuildings) {
        val map = mapInstance ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (!style.isFullyLoaded) return@LaunchedEffect

        style.layers.forEach { layer ->
            val layerId = layer.id
            if (layerId.contains("poi", ignoreCase = true) || 
                layerId.contains("place", ignoreCase = true) ||
                layerId.contains("park", ignoreCase = true)) {
                layer.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(
                    if (uiState.showPois) org.maplibre.android.style.layers.Property.VISIBLE else org.maplibre.android.style.layers.Property.NONE
                ))
            }
            if (layerId.contains("building", ignoreCase = true)) {
                layer.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(
                    if (uiState.showBuildings) org.maplibre.android.style.layers.Property.VISIBLE else org.maplibre.android.style.layers.Property.NONE
                ))
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    // The GPU driver maps every GL buffer; hitting the per-process mapping limit kills the app. Trimming the map's
    // caches does not release those buffers, a style reload does (brief redraw), so reload well before the limit.
    LaunchedEffect(mapView) {
        val limit = com.example.campernavigator.util.MappingUsage.limit()
        while (true) {
            delay(3_000)
            val count = withContext(Dispatchers.IO) { com.example.campernavigator.util.MappingUsage.count() }
            // The count can jump by tens of thousands within seconds, so leave plenty of headroom.
            if (count < limit * 0.6) continue
            Log.w("MapScreen", "Mappings $count/$limit: reloading style to release GL buffers")
            styleReloadNonce++
            delay(60_000)
        }
    }
    DisposableEffect(mapView, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    // On app resume, check if we need to reactivate tracking
                    // WICHTIG: Nur wenn die Karte wirklich bereit ist (LocationComponent aktiviert)
                    if (uiState.isCameraTracking && !uiState.isNavigating && uiState.currentRoute == null && uiState.isMapReady) {
                        try {
                            resetCameraTracking()
                        } catch (e: Exception) {
                            Log.w("MapScreen", "ON_RESUME: resetCameraTracking failed")
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> {
                    android.util.Log.d("MapScreen", "ON_DESTROY: Clearing map instance and destroying view")
                    mapInstance = null
                    mapView.onDestroy()
                }
                else -> {}
            }
        }
        
        // Jede Layout-Runde wendet das Padding erneut an (korrigiert es auch nach Style-Reloads).
        // Waehrend der HOME/NAVI-Animation verhindert paddingTransitionRunning das Ueberschreiben.
        val layoutListener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            schedulePaddingUpdate()
        }
        
        lifecycleOwner.lifecycle.addObserver(observer)
        mapView.addOnLayoutChangeListener(layoutListener)

        // Other apps share the RAM: when the system asks for memory, let the map drop its tile cache and GL buffers.
        val appContext = context.applicationContext
        val memoryCallbacks = object : android.content.ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}
            override fun onLowMemory() { mapView.onLowMemory() }
            override fun onTrimMemory(level: Int) {
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) mapView.onLowMemory()
            }
        }
        appContext.registerComponentCallbacks(memoryCallbacks)
        
        onDispose { 
            pendingPaddingUpdate[0]?.let { mapView.removeCallbacks(it) }
            resetTrackingJob[0]?.cancel()
            appContext.unregisterComponentCallbacks(memoryCallbacks)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.removeOnLayoutChangeListener(layoutListener)
        }
    }
}

@Composable
fun getManeuverIcon(sign: Int?): ImageVector {
    return when(sign) {
        1 -> Icons.Default.TurnSlightRight
        2 -> Icons.AutoMirrored.Filled.ArrowRight
        3 -> Icons.Default.TurnSharpRight
        -1 -> Icons.Default.TurnSlightLeft
        -2 -> Icons.AutoMirrored.Filled.ArrowLeft
        -3 -> Icons.Default.TurnSharpLeft
        4, 5 -> Icons.Default.Flag
        6, 7 -> Icons.Default.RoundaboutLeft
        8, 9, 10 -> Icons.AutoMirrored.Filled.ArrowBack
        else -> Icons.Default.Straight
    }
}

private fun formatDuration(ms: Long): String {
    val totalMinutes = ms / 60000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    
    return if (hours > 0) {
        "$hours h $minutes min"
    } else {
        "$minutes min"
    }
}

private fun formatArrivalTime(ms: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(ms))
}

@Composable
fun ScaleBar(map: org.maplibre.android.maps.MapLibreMap, modifier: Modifier = Modifier) {
    var scaleText by remember { mutableStateOf("---") }
    val fixedWidthDp = 64.dp
    val density = androidx.compose.ui.platform.LocalDensity.current

    LaunchedEffect(map) {
        while (true) {
            try {
                val cameraPosition = map.cameraPosition
                val target = cameraPosition.target
                if (target != null) {
                    val lat = target.latitude
                    val metersPerPixel = map.projection.getMetersPerPixelAtLatitude(lat)
                    val widthPx = with(density) { fixedWidthDp.toPx() }
                    val meters = metersPerPixel * widthPx
                    
                    scaleText = when {
                        meters >= 10000 -> "${(meters / 1000).toInt()} km"
                        meters >= 1000 -> "${String.format(java.util.Locale.getDefault(), "%.1f", meters / 1000.0)} km"
                        else -> "${(Math.round(meters / 10.0) * 10).toInt()} m"
                    }
                }
            } catch (e: Exception) {
                // If map is being destroyed
                break
            }
            delay(500)
        }
    }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color.Black.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .width(fixedWidthDp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = scaleText,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun BorderNoticeCard(notice: BorderNotice, onDetails: () -> Unit, onClose: () -> Unit) {
    Surface(
        modifier = Modifier.padding(end = 16.dp).width(440.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xF21E293B),
        shadowElevation = 8.dp
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(notice.country, color = Color(0xFF1E293B), fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color.White, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                Spacer(Modifier.width(10.dp))
                Text(notice.headline, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, "Schließen", tint = Color.White)
                }
            }
            notice.speed?.let { speed ->
                Spacer(Modifier.height(8.dp))
                Text(notice.speedLabel ?: "Tempolimits", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                Text(speed, color = Color.White, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                notice.speedNote?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            notice.notices.forEach { (title, text) ->
                Spacer(Modifier.height(8.dp))
                Text(title, color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(text, color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(notice.footer, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onDetails) { Text("Alle Regeln", color = Color(0xFF93C5FD)) }
            }
        }
    }
}

@Composable
private fun TrafficRulesDialog(rules: com.example.campernavigator.country.TrafficRules, vehicle: Set<String>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Verkehrsregeln ${rules.name}") },
        text = {
            LazyColumn(modifier = Modifier.fillMaxHeight(0.75f)) {
                item {
                    Text("Stand ${rules.dataAsOf}" + (if (rules.reviewed) "" else " – nicht geprüft, ohne Gewähr") + " · Notruf ${rules.emergencyNumber}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(8.dp))
                    Text("Tempolimits (km/h)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(rules.speedLimits) { row ->
                    val mine = row.vehicle in vehicle
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(row.label + if (mine) " (dein Fahrzeug)" else "", style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (mine) FontWeight.Bold else null)
                        Text(row.summary(), style = MaterialTheme.typography.bodyMedium)
                        if (row.note.isNotBlank()) Text(row.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Hinweise", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(rules.noticesFor(vehicle) + rules.notices.filter { n -> n.vehicles.isNotEmpty() && n.vehicles.none { it in vehicle } }) { n ->
                    val mine = n.vehicles.isEmpty() || n.vehicles.any { it in vehicle }
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(n.title + if (mine) "" else " (andere Fahrzeuge)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                            color = if (mine) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        Text(n.text, style = MaterialTheme.typography.bodySmall)
                        if (n.uncertain.isNotBlank()) Text("Unsicher: ${n.uncertain}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Quellen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(rules.sources) { src -> Text("• ${src.title}", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Schließen") } }
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.GERMAN, "%.1f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(java.util.Locale.GERMAN, "%.0f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(java.util.Locale.GERMAN, "%.0f KB", bytes / 1024.0)
}

@Composable
fun MapManagementSection(
    state: DownloadState,
    countries: List<CountryInfo>,
    legacyMapBytes: Long,
    isValidating: Boolean,
    validationError: String?,
    onValidateFile: (android.net.Uri, () -> Unit) -> Unit,
    onClearValidationError: () -> Unit,
    onImportLocalRegion: (String, android.net.Uri) -> Unit,
    onDeleteRegion: (String) -> Unit,
    onDeleteLegacy: () -> Unit,
    onClearAll: () -> Unit,
    onCancelImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showManageDialog by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    
    val activity = LocalActivity.current
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null && activity != null) {
                try {
                    activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) {}
                
                // Namen aus URI extrahieren
                val fileName = activity.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst()) cursor.getString(nameIndex) else null
                } ?: "Map"
                
                val cleanName = fileName.substringBeforeLast(".")
                
                onValidateFile(uri) {
                    onImportLocalRegion(cleanName, uri)
                }
            }
        }
    )

    Column(modifier = modifier) {
        if (countries.isNotEmpty()) {
            Text("Länder: ${countries.joinToString(", ") { it.code }}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 4.dp))
        } else {
            Text("Keine Länderkarte installiert – Länderpaket (CountryPack_…mpk) importieren.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (legacyMapBytes > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Alte Kartendaten (nicht mehr nutzbar): ${formatBytes(legacyMapBytes)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onDeleteLegacy) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
            }
        }

        if (isValidating) {
            Text("Prüfe Datei...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.secondary)
        } else if (validationError != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(validationError, style = MaterialTheme.typography.bodySmall, color = Color.Red, modifier = Modifier.weight(1f))
                IconButton(onClick = onClearValidationError, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, "Fehler schließen", tint = Color.Red, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (state is DownloadState.Processing) {
            val progress = state.progress
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Verarbeite Karte... ", style = MaterialTheme.typography.bodySmall)
                Text("$progress%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCancelImport) {
                    Text("Abbrechen", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            LinearProgressIndicator(
                progress = progress / 100f,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        } else if (state is DownloadState.Cancelling) {
            Text("Import wird abgebrochen...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            LinearProgressIndicator(
                progress = 0.3f,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.error
            )
        } else if (state is DownloadState.Completed) {
            Text("Import erfolgreich!", style = MaterialTheme.typography.bodySmall, color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
        } else if (state is DownloadState.Error) {
            Text(state.message, style = MaterialTheme.typography.bodySmall, color = Color.Red)
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { showManageDialog = true }, modifier = Modifier.weight(1f)) {
                Text("Länder (${countries.size})")
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { filePickerLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.Default.FileUpload, "Lokal importieren")
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { showClearConfirmDialog = true },
                modifier = Modifier.background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.Default.Delete, "Alles löschen", tint = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("Daten löschen") },
            text = { Text("Möchtest du wirklich alle Routing-Daten und importierten Karten löschen? Dieser Vorgang kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAll()
                        showClearConfirmDialog = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Alles löschen") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirmDialog = false }) { Text("Abbrechen") } }
        )
    }

    if (showManageDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showManageDialog = false }) {
            Surface(modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.7f), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 8.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Installierte Länder", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                    Text("Alle Länder sind gleichzeitig aktiv; Routen über Grenzen werden aus den Ländern zusammengesetzt.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp))
                    var confirmDelete by remember { mutableStateOf<CountryInfo?>(null) }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(countries) { country ->
                            ListItem(
                                headlineContent = { Text("${country.name} (${country.code})", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                                supportingContent = {
                                    Text("Stand ${country.version} · ${formatBytes(country.sizeBytes)}" +
                                        (country.rulesDataAsOf?.let { " · Verkehrsregeln $it" } ?: " · ohne Verkehrsregeln"))
                                },
                                trailingContent = {
                                    IconButton(onClick = { confirmDelete = country }) {
                                        Icon(Icons.Default.Delete, "Löschen", tint = Color.Red)
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                    confirmDelete?.let { country ->
                        AlertDialog(
                            onDismissRequest = { confirmDelete = null },
                            title = { Text("${country.name} löschen?") },
                            text = { Text("Karte und Routing-Daten von ${country.name} werden gelöscht (${formatBytes(country.sizeBytes)}). Routen in dieses Land sind danach nicht mehr möglich.") },
                            confirmButton = {
                                Button(
                                    onClick = { onDeleteRegion(country.code); confirmDelete = null },
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Löschen") }
                            },
                            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } }
                        )
                    }
                    Button(onClick = { showManageDialog = false }, modifier = Modifier.align(Alignment.End)) { Text("Schließen") }
                }
            }
        }
    }
}

@Composable
fun VehicleManagementSection(
    state: DownloadState,
    installedVehicleIds: Set<String>,
    activeVehicleId: String?,
    onImportVehicle: (String, android.net.Uri) -> Unit,
    onDeleteVehicle: (String) -> Unit,
    onLoadVehicle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showVehicleDialog by remember { mutableStateOf(false) }
    
    val vehiclePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportVehicle("Vehicle", uri)
            }
        }
    )

    Column(modifier = modifier) {
        if (activeVehicleId != null) {
            Text("Aktiv: $activeVehicleId", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 4.dp))
        }

        if (state is DownloadState.Processing) {
            val progress = state.progress
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Verarbeite Fahrzeug... ", style = MaterialTheme.typography.bodySmall)
                Text("$progress%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(
                progress = progress / 100f,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        } else if (state is DownloadState.Error) {
            Text(state.message, style = MaterialTheme.typography.bodySmall, color = Color.Red)
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { showVehicleDialog = true }, modifier = Modifier.weight(1f)) {
                Text("Fahrzeuge wählen (${installedVehicleIds.size})")
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { vehiclePickerLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.Default.FileUpload, "Fahrzeug importieren")
            }
        }
    }

    if (showVehicleDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showVehicleDialog = false }) {
            Surface(modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.7f), shape = MaterialTheme.shapes.extraLarge, tonalElevation = 8.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Installierte Fahrzeuge", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                    Text("Es ist immer genau ein Fahrzeug aktiv; Routen werden für dessen Maße und Gewicht berechnet.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 12.dp))
                    var confirmDelete by remember { mutableStateOf<String?>(null) }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(installedVehicleIds.sorted()) { vehicleId ->
                            val isActive = vehicleId == activeVehicleId
                            ListItem(
                                leadingContent = {
                                    if (isActive) {
                                        Icon(Icons.Default.CheckCircle, "Aktiv", tint = MaterialTheme.colorScheme.primary)
                                    } else {
                                        Icon(Icons.Default.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                headlineContent = { Text(vehicleId, fontWeight = if (isActive) FontWeight.Bold else null) },
                                supportingContent = {
                                    Text(if (isActive) "Aktives Fahrzeug – zum Löschen zuerst ein anderes aktivieren" else "Nicht aktiv")
                                },
                                trailingContent = {
                                    if (!isActive) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(onClick = { onLoadVehicle(vehicleId); showVehicleDialog = false }) {
                                                Text("Aktivieren")
                                            }
                                            IconButton(onClick = { confirmDelete = vehicleId }) {
                                                Icon(Icons.Default.Delete, "Löschen", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                    confirmDelete?.let { vehicleId ->
                        AlertDialog(
                            onDismissRequest = { confirmDelete = null },
                            title = { Text("$vehicleId löschen?") },
                            text = { Text("Das Fahrzeugprofil $vehicleId wird gelöscht. Es kann später erneut importiert werden.") },
                            confirmButton = {
                                Button(
                                    onClick = { onDeleteVehicle(vehicleId); confirmDelete = null },
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Löschen") }
                            },
                            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } }
                        )
                    }
                    Button(onClick = { showVehicleDialog = false }, modifier = Modifier.align(Alignment.End)) { Text("Schließen") }
                }
            }
        }
    }
}

@Composable
fun KeyButton(
    text: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.DarkGray
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(8.dp),
        color = color,
        tonalElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                if (text != null) {
                    if (icon != null) Spacer(Modifier.width(8.dp))
                    Text(text, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
fun MenuSection(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
fun DestinationItem(
    result: com.example.campernavigator.service.SearchResult,
    isFavorite: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    ListItem(
        modifier = Modifier.clickable { onSelect() },
        headlineContent = { Text(result.name) },
        supportingContent = { Text(result.description) },
        leadingContent = { Icon(Icons.Default.Flag, null) },
        trailingContent = {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarOutline,
                    contentDescription = "Favorit",
                    tint = if (isFavorite) Color(0xFFFFD700) else Color.Gray
                )
            }
        }
    )
}

/**
 * The choice of routes before the start: the recommended route and its alternatives (title, time, difference, features).
 * Touch or rotary: moving the focus onto a route selects it (the map shows it), the button starts the guidance.
 */
@Composable
fun RouteChoicePanel(
    choices: List<com.example.campernavigator.service.RouteChoice>,
    selected: Int,
    searching: Boolean,
    onSelect: (Int) -> Unit,
    onClear: () -> Unit,
    onStart: () -> Unit,
) {
    Surface(
        modifier = Modifier.width(340.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.8f),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Routen", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                if (searching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.width(8.dp))
                    Text("Suche Alternativen", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = "Route löschen", tint = Color.White.copy(alpha = 0.7f))
                }
            }
            // The rotary controller starts at the selected route (instead of going through the whole screen first).
            val selectedFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { selectedFocus.requestFocus() } }
            choices.forEachIndexed { i, choice ->
                RouteChoiceRow(
                    choice, isSelected = i == selected, onSelect = { onSelect(i) },
                    modifier = if (i == selected) Modifier.focusRequester(selectedFocus) else Modifier,
                )
            }
            var startFocused by remember { mutableStateOf(false) }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(52.dp)
                    .border(BorderStroke(2.dp, if (startFocused) Color.White else Color.Transparent), RoundedCornerShape(8.dp))
                    .onFocusChanged { startFocused = it.isFocused }
                    .rotaryClickable(onStart),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                val onPrimary = MaterialTheme.colorScheme.onPrimary
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Navigation, contentDescription = null, tint = onPrimary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Zielführung starten", style = MaterialTheme.typography.titleSmall, color = onPrimary)
                }
            }
        }
    }
}

/**
 * Clickable that is focusable in touch mode too (Modifier.clickable is not): the panel can take the focus when it
 * appears. Tap by touch; the rotary press arrives as DPAD_CENTER in the focused window (accessibility click as well).
 */
private fun Modifier.rotaryClickable(onClick: () -> Unit): Modifier = this
    .semantics { onClick { onClick(); true } }
    .onKeyEvent { e ->
        val press = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        if (press && e.type == KeyEventType.KeyUp) onClick()
        press
    }
    .focusable()
    .pointerInput(onClick) { detectTapGestures { onClick() } }

@Composable
private fun RouteChoiceRow(
    choice: com.example.campernavigator.service.RouteChoice,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .background(
                if (isSelected) accent.copy(alpha = 0.22f) else Color.Transparent,
                RoundedCornerShape(8.dp)
            )
            .border(
                BorderStroke(2.dp, if (focused) Color.White else Color.Transparent),
                RoundedCornerShape(8.dp)
            )
            // rotary/D-pad: the focused route is the selected one
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onSelect()
            }
            .rotaryClickable(onSelect)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(40.dp)
                .background(if (isSelected) accent else Color(0xFF8A9199), RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    choice.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    com.example.campernavigator.service.RouteLabels.formatDuration(choice.route.time),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
            }
            val sub = listOf(choice.subtitle, "${(choice.route.distance / 1000).toInt()} km").filter { it.isNotEmpty() }
            Text(
                if (choice.recommended) sub.joinToString(" · ") else choice.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 1
            )
            if (choice.features.isNotEmpty()) {
                Text(
                    choice.features.joinToString(" · ") { it.text },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun RouteSummaryCard(route: com.example.campernavigator.service.Route, onClear: () -> Unit, onStart: () -> Unit) {
    Surface(
        modifier = Modifier.width(320.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.75f),
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon Container (Primary color alpha 0.2)
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Explore, 
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            
            Spacer(Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Zielführung starten",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = "${String.format(java.util.Locale.getDefault(), "%.1f", route.distance / 1000.0)} km | ${formatDuration(route.time)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
            
            // Clear Button (X)
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Default.Close, 
                    contentDescription = "Löschen", 
                    tint = Color.White.copy(alpha = 0.7f)
                )
            }
            
            // Start Button (Primary color)
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clickable { onStart() },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Navigation, 
                        contentDescription = "Start", 
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Current speed limit sign (red, or blue for an advisory speed) with the camera marker when the
 * Hailo-8 recognised it, plus the grey preview of the next limit on the route.
 * Shown in both UI modes: in FULLSCREEN in the right action column, in HOME bottom right.
 */
@Composable
private fun SpeedLimitSigns(uiState: MapUiState) {
    Box(contentAlignment = Alignment.BottomEnd) {
        // Next Speed Limit Preview (Shadow)
        uiState.nextSpeedLimit?.let { nextLimit ->
            val displayedNextLimit = if (uiState.isMphEnabled) {
                (nextLimit * 0.621371).toInt()
            } else {
                nextLimit
            }
            
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset(x = (-38).dp, y = (-32).dp)
            ) {
                // Distance to next speed limit (Now attached to the preview sign)
                uiState.distanceToNextSpeedLimit?.let { dist ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier.padding(bottom = 2.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "${dist.toInt()} m",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (uiState.isNextSpeedLimitEstimated) EstimatedSpeedLimitLabel()
                        }
                    }
                }

                Surface(
                    modifier = Modifier.size(64.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = Color.White.copy(alpha = 0.9f),
                    border = androidx.compose.foundation.BorderStroke(6.dp, Color.Gray)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$displayedNextLimit",
                            color = Color.Gray,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Current Speed Limit Sign
        uiState.currentSpeedLimit?.let { limit ->
            val displayedLimit = if (uiState.isMphEnabled) {
                (limit * 0.621371).toInt()
            } else {
                limit
            }
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (uiState.isAdvisorySpeed) {
                    // Richtgeschwindigkeit (Blaues Schild, quadratisch)
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF003399), // Autobahn-Blau
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.White)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "$displayedLimit",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    // Standard speed limit (white sign, red border, round). An estimated legal default
                    // (no sign in the map data) is drawn muted, so it does not look like a signposted limit.
                    val estimated = uiState.speedLimitSource == com.example.campernavigator.service.SpeedLimitSource.ESTIMATED
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(6.dp, if (estimated) Color.Red.copy(alpha = 0.4f) else Color.Red),
                        tonalElevation = 4.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "$displayedLimit",
                                color = if (estimated) Color.DarkGray else Color.Black,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
                // Recognised by the camera (overrides the map database)
                if (uiState.speedLimitSource == com.example.campernavigator.service.SpeedLimitSource.CAMERA) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Kamera",
                            tint = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp).size(14.dp)
                        )
                    }
                }
                if (uiState.speedLimitSource == com.example.campernavigator.service.SpeedLimitSource.ESTIMATED) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        EstimatedSpeedLimitLabel(Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                }
            }
        }
    }
}

/** Marks a speed limit that the map builder estimated (legal default, no sign in the map data). */
@Composable
private fun EstimatedSpeedLimitLabel(modifier: Modifier = Modifier) {
    Text(
        text = "geschätzt",
        color = Color.White.copy(alpha = 0.85f),
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
    )
}

/**
 * Takes [view] and all views below it out of the rotary focus chain. Each view has to be made non-focusable itself: the
 * RotaryService reads the focusable flag of every node and would still pick a child of a FOCUS_BLOCK_DESCENDANTS group,
 * fail to focus it and then move on to another window.
 */
private fun blockRotaryFocus(view: android.view.View) {
    view.isFocusable = false
    view.isFocusableInTouchMode = false
    if (view is android.view.ViewGroup) for (i in 0 until view.childCount) blockRotaryFocus(view.getChildAt(i))
}
