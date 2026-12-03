package com.example.campernavigator.ui.ar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.campernavigator.service.HailoPreviewClient
import com.example.campernavigator.ui.components.HailoCameraView
import org.maplibre.android.geometry.LatLng
import kotlin.math.PI
import kotlin.math.sin

/** What the AR view needs from the navigation state. */
data class ArNavigationInput(
    val routePoints: List<LatLng>,
    /** Segment of [projection] (routePoints[segment] -> routePoints[segment + 1]). */
    val segment: Int,
    /** Vehicle position projected onto the route. */
    val projection: LatLng,
    /** m/s, used to move the vehicle on between position fixes. */
    val speed: Float,
    val maneuver: LatLng?,
    /** GraphHopper sign of the next maneuver. */
    val maneuverSign: Int?,
    val distanceToManeuver: Double?,
    val street: String?,
)

private val CarpetColor = Color(0xFF2F8CFF)
private val ChevronColor = Color.White
private const val CARPET_HALF_WIDTH_M = 1.3
private const val CARPET_START_M = 2.0
private const val CARPET_BEYOND_MANEUVER_M = 30.0
private const val CARPET_MAX_M = 200.0
private const val CHEVRON_SPACING_M = 6.0
private const val CHEVRONS_BEFORE_M = 18.0
private const val CHEVRONS_AFTER_M = 24.0
private const val MARKER_HEIGHT_M = 3.0
private const val MAX_EXTRAPOLATION_S = 2.0

/**
 * Live camera image of the road with the route and the next maneuver drawn into it (simplified AR: no lane
 * accuracy without an IMU; the driving direction is taken from the route geometry). Without a camera image it
 * draws the overlay on a dark background (calibration/test without a mounted camera).
 */
@Composable
fun ArNavigationView(
    input: ArNavigationInput,
    settings: ArSettings,
    maneuverIcon: ImageVector,
    modifier: Modifier = Modifier,
) {
    var cameraState by remember { mutableStateOf<HailoPreviewClient.State>(HailoPreviewClient.State.Disconnected) }

    // Anchor of the extrapolation: the time the current position arrived.
    val anchorNanos = remember(input.projection, input.segment) { System.nanoTime() }
    var frameNanos by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frameNanos = System.nanoTime() }
    }

    val iconPainter = rememberVectorPainter(maneuverIcon)

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF101418))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
    ) {
        HailoCameraView(modifier = Modifier.fillMaxSize(), onState = { cameraState = it })

        Canvas(modifier = Modifier.fillMaxSize()) {
            val elapsed = ((frameNanos - anchorNanos) / 1e9).coerceIn(0.0, MAX_EXTRAPOLATION_S)
            val path = ArPath.build(
                input.routePoints, input.segment, input.projection,
                advance = input.speed * elapsed, maneuver = input.maneuver,
            ) ?: return@Canvas
            val projector = ArProjector(settings, size.width, size.height, path.headingRad())
            val maneuverS = path.maneuverS
            val carpetEnd = minOf(path.length, (maneuverS ?: CARPET_MAX_M) + CARPET_BEYOND_MANEUVER_M, CARPET_MAX_M)
            drawCarpet(path, projector, CARPET_START_M, carpetEnd)
            if (maneuverS != null) {
                drawChevrons(path, projector, maneuverS, frameNanos)
                drawManeuverMarker(path, projector, maneuverS, iconPainter)
            }
        }

        // Distance to the maneuver and street, bottom left.
        val distance = input.distanceToManeuver
        if (distance != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(formatDistance(distance), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                input.street?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1)
                }
            }
            DistanceBar(
                fraction = (distance / settings.showDistanceM).coerceIn(0.0, 1.0).toFloat(),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
            )
        }

        if (cameraState !is HailoPreviewClient.State.Streaming) {
            Text(
                "Kein Kamerabild",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            )
        }
    }
}

/** BMW-like countdown bar: full at [ArSettings.showDistanceM], empty at the maneuver. */
@Composable
private fun DistanceBar(fraction: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.width(10.dp).fillMaxHeight(0.55f)) {
        val corner = CornerRadius(size.width / 2, size.width / 2)
        drawRoundRect(Color.Black.copy(alpha = 0.45f), cornerRadius = corner)
        val h = size.height * fraction
        drawRoundRect(
            CarpetColor,
            topLeft = Offset(0f, size.height - h),
            size = Size(size.width, h),
            cornerRadius = corner,
        )
        drawRoundRect(Color.White.copy(alpha = 0.6f), cornerRadius = corner, style = Stroke(1.dp.toPx()))
    }
}

/** The route as a band on the road, fading out with distance. */
private fun DrawScope.drawCarpet(path: ArPath, projector: ArProjector, from: Double, to: Double) {
    if (to <= from) return
    // Short steps near the vehicle (strong perspective), longer ones further away.
    val samples = ArrayList<Double>()
    var s = from
    while (s < to) {
        samples += s
        s += if (s < 40.0) 1.0 else if (s < 100.0) 3.0 else 6.0
    }
    samples += to

    // One polygon per run of samples in front of the camera (left edge forward, right edge back), so that the
    // translucent band has no seams. It fades towards the horizon.
    val runs = ArrayList<List<Pair<Pair<Float, Float>, Pair<Float, Float>>>>()
    var run = ArrayList<Pair<Pair<Float, Float>, Pair<Float, Float>>>()
    for (sample in samples) {
        val (e, n) = path.at(sample)
        val (de, dn) = path.direction(sample)
        // Normal to the right of the path direction: (dn, -de).
        val left = projector.project(projector.toVehicle(e - dn * CARPET_HALF_WIDTH_M, n + de * CARPET_HALF_WIDTH_M))
        val right = projector.project(projector.toVehicle(e + dn * CARPET_HALF_WIDTH_M, n - de * CARPET_HALF_WIDTH_M))
        if (left != null && right != null) {
            run.add(left to right)
        } else if (run.isNotEmpty()) {
            runs.add(run)
            run = ArrayList()
        }
    }
    if (run.isNotEmpty()) runs.add(run)

    for (r in runs) {
        if (r.size < 2) continue
        val band = Path().apply {
            moveTo(r[0].first.first, r[0].first.second)
            for (k in 1 until r.size) lineTo(r[k].first.first, r[k].first.second)
            for (k in r.indices.reversed()) lineTo(r[k].second.first, r[k].second.second)
            close()
        }
        val top = r.minOf { minOf(it.first.second, it.second.second) }
        drawPath(
            band,
            Brush.verticalGradient(
                0f to CarpetColor.copy(alpha = 0.2f),
                1f to CarpetColor.copy(alpha = 0.6f),
                startY = top,
                endY = size.height,
            ),
        )
    }
}

/**
 * Chevrons on the road along the path through the maneuver, lit one after another in driving direction.
 * Each chevron is a ground polygon in (lateral u, longitudinal v) meters.
 */
private fun DrawScope.drawChevrons(path: ArPath, projector: ArProjector, maneuverS: Double, frameNanos: Long) {
    val shape = listOf(0.0 to 1.2, 1.1 to 0.1, 1.1 to -0.5, 0.0 to 0.6, -1.1 to -0.5, -1.1 to 0.1)
    val first = maxOf(CARPET_START_M + 2.0, maneuverS - CHEVRONS_BEFORE_M)
    val last = minOf(path.length - 1.0, maneuverS + CHEVRONS_AFTER_M)
    val phase = (frameNanos / 1e9 * 1.5) % 1.0 // one sweep per 0.67 s
    var s = first
    val count = ((last - first) / CHEVRON_SPACING_M).toInt().coerceAtLeast(1)
    var index = 0
    while (s <= last) {
        val (e, n) = path.at(s)
        val (de, dn) = path.direction(s, 3.0)
        val corners = shape.map { (u, v) ->
            // u to the right (dn, -de), v along the path (de, dn).
            projector.project(projector.toVehicle(e + dn * u + de * v, n - de * u + dn * v), up = 0.02)
        }
        if (corners.all { it != null }) {
            val poly = Path().apply {
                corners.forEachIndexed { i, c -> if (i == 0) moveTo(c!!.first, c.second) else lineTo(c!!.first, c.second) }
                close()
            }
            val lit = 0.5 + 0.5 * sin(2 * PI * (phase - index.toDouble() / count))
            drawPath(poly, ChevronColor.copy(alpha = (0.45 + 0.5 * lit).toFloat()))
            drawPath(poly, CarpetColor, style = Stroke(1.5f))
        }
        s += CHEVRON_SPACING_M
        index++
    }
}

/** Maneuver symbol floating above the maneuver point, sized with distance within readable limits. */
private fun DrawScope.drawManeuverMarker(
    path: ArPath,
    projector: ArProjector,
    maneuverS: Double,
    painter: VectorPainter,
) {
    val (e, n) = path.at(maneuverS)
    val ground = projector.toVehicle(e, n)
    val anchor = projector.project(ground, up = MARKER_HEIGHT_M) ?: return
    val depth = projector.depth(ground, MARKER_HEIGHT_M)
    val diameter = projector.scale(2.5, depth).coerceIn(36.dp.toPx(), 80.dp.toPx())
    // Keep it inside the image when the maneuver is off to the side.
    val cx = anchor.first.coerceIn(diameter / 2, size.width - diameter / 2)
    val cy = anchor.second.coerceIn(diameter / 2, size.height - diameter / 2)
    drawCircle(CarpetColor.copy(alpha = 0.9f), radius = diameter / 2, center = Offset(cx, cy))
    drawCircle(Color.White, radius = diameter / 2, center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
    val iconSize = diameter * 0.7f
    translate(cx - iconSize / 2, cy - iconSize / 2) {
        with(painter) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(Color.White)) }
    }
}

private fun formatDistance(meters: Double): String =
    if (meters >= 1000) String.format(java.util.Locale.GERMANY, "%.1f km", meters / 1000) else "${Math.round(meters / 10) * 10} m"
