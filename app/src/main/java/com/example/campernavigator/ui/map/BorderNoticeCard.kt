package com.example.campernavigator.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardColor = Color(0xF21E293B)
private val TileColor = Color(0x14FFFFFF)
private val TitleColor = Color(0xFFFBBF24)
private val SignBlue = Color(0xFF1D4ED8)

/**
 * Country info at a border: legal speed limits as signs per road type, the most important
 * notices with a symbol per category, emergency number.
 */
@Composable
internal fun BorderNoticeCard(notice: BorderNotice, onDetails: () -> Unit, onClose: () -> Unit) {
    Surface(
        modifier = Modifier.padding(end = 16.dp).width(460.dp),
        shape = RoundedCornerShape(16.dp),
        color = CardColor,
        shadowElevation = 8.dp
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(notice.country, color = Color(0xFF1E293B), fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color.White, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                Spacer(Modifier.width(10.dp))
                Text(notice.headline, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, "Schließen", tint = Color.White)
                }
            }
            val limits = listOf(notice.speedUrban, notice.speedRural, notice.speedExpressway, notice.speedMotorway)
            if (limits.any { it != null }) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedTile("Ort", notice.speedUrban, Modifier.weight(1f)) { PlainPictogram(Icons.Default.LocationCity) }
                    SpeedTile("Land", notice.speedRural, Modifier.weight(1f)) { PlainPictogram(Icons.Default.Park) }
                    SpeedTile("Schnellstr.", notice.speedExpressway, Modifier.weight(1f)) { BluePictogram(Icons.Default.DirectionsCar) }
                    SpeedTile("Autobahn", notice.speedMotorway, Modifier.weight(1f)) { BluePictogram(MotorwayPictogram) }
                }
                val vehicle = listOfNotNull(notice.speedLabel, notice.speedNote).joinToString(" · ")
                if (vehicle.isNotBlank()) {
                    Text(vehicle, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            notice.notices.forEach { line ->
                Spacer(Modifier.height(8.dp))
                NoticeRow(line)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                notice.emergencyNumber?.let { number ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.background(Color(0x33EF4444), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Default.Phone, contentDescription = null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Notruf $number", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(notice.footer, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = onDetails) { Text("Alle Regeln", color = Color(0xFF93C5FD)) }
            }
        }
    }
}

/** Road type tile: name, pictogram and the limit as a round speed sign. */
@Composable
private fun SpeedTile(label: String, limit: Int?, modifier: Modifier, pictogram: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.background(TileColor, RoundedCornerShape(10.dp)).padding(vertical = 6.dp)
    ) {
        Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            pictogram()
            Spacer(Modifier.width(6.dp))
            SpeedSign(limit)
        }
    }
}

/** White sign with red ring like the speed limit on the map; a dash when there is no limit. */
@Composable
private fun SpeedSign(limit: Int?) {
    Surface(
        modifier = Modifier.size(44.dp),
        shape = CircleShape,
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(4.dp, if (limit != null) Color.Red else Color.Gray)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = limit?.toString() ?: "–",
                color = if (limit != null) Color.Black else Color.Gray,
                fontSize = if ((limit ?: 0) >= 100) 16.sp else 19.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PlainPictogram(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
}

/** Blue square like the expressway and motorway signs. */
@Composable
private fun BluePictogram(icon: ImageVector) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(24.dp).background(SignBlue, RoundedCornerShape(4.dp))
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun NoticeRow(line: BorderNoticeLine) {
    val (icon, color) = categoryStyle(line.category)
    Row(verticalAlignment = Alignment.Top) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(32.dp).background(color.copy(alpha = 0.2f), CircleShape)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(line.title, color = TitleColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line.text, color = Color.White, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Symbol and color per notice category of the traffic rules. */
private fun categoryStyle(category: String): Pair<ImageVector, Color> = when (category) {
    "toll" -> Icons.Default.Toll to Color(0xFFF59E0B)
    "winter" -> Icons.Default.AcUnit to Color(0xFF38BDF8)
    "equipment" -> Icons.Default.MedicalServices to Color(0xFFF87171)
    "parking" -> Icons.Default.LocalParking to Color(0xFF60A5FA)
    "behaviour" -> Icons.Default.Traffic to Color(0xFFFB923C)
    "alcohol" -> Icons.Default.LocalBar to Color(0xFFC084FC)
    "lights" -> Icons.Default.WbSunny to Color(0xFFFACC15)
    "speed" -> Icons.Default.Speed to Color(0xFFF87171)
    else -> Icons.Default.Info to Color(0xFF94A3B8)
}

/** Motorway pictogram: two carriageways under a bridge. */
private val MotorwayPictogram: ImageVector by lazy {
    ImageVector.Builder("Motorway", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White)) {
            // bridge
            moveTo(2f, 4f); lineTo(22f, 4f); lineTo(22f, 7f); lineTo(2f, 7f); close()
            // left carriageway
            moveTo(10.2f, 9f); lineTo(11.3f, 9f); lineTo(9.6f, 22f); lineTo(4.5f, 22f); close()
            // right carriageway
            moveTo(12.7f, 9f); lineTo(13.8f, 9f); lineTo(19.5f, 22f); lineTo(14.4f, 22f); close()
        }
    }.build()
}
