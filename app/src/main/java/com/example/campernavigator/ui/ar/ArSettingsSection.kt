package com.example.campernavigator.ui.ar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

/** Settings menu entries of the AR view: switch, test mode and camera calibration. */
@Composable
fun ArSettingsSection(settings: ArSettings, onChange: ((ArSettings) -> ArSettings) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 8.dp)) {
        ListItem(
            headlineContent = { Text("AR-Ansicht an Manöverpunkten") },
            supportingContent = { Text("Kamerabild mit Routenführung ab ${settings.showDistanceM} m vor dem Abbiegen") },
            leadingContent = { Icon(Icons.Default.ViewInAr, null) },
            trailingContent = {
                Switch(checked = settings.enabled, onCheckedChange = { on -> onChange { it.copy(enabled = on) } })
            },
        )
        if (!settings.enabled) return@Column

        ListItem(
            headlineContent = { Text("Immer anzeigen (Test)") },
            supportingContent = { Text("Während der ganzen Navigation im Vollbild, auch ohne Kamerabild – zum Kalibrieren") },
            leadingContent = { Icon(Icons.Default.BugReport, null) },
            trailingContent = {
                Switch(checked = settings.alwaysShow, onCheckedChange = { on -> onChange { it.copy(alwaysShow = on) } })
            },
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
        Text(
            "Kamera-Kalibrierung",
            style = MaterialTheme.typography.labelMedium,
            color = Color.Gray,
            modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
        )
        CalibrationSlider("Höhe über der Straße", settings.cameraHeightM, 0.5f..3.5f, 0.05f, "m", 2) { v ->
            onChange { it.copy(cameraHeightM = v) }
        }
        CalibrationSlider("Neigung nach unten", settings.pitchDeg, -10f..25f, 0.5f, "°", 1) { v ->
            onChange { it.copy(pitchDeg = v) }
        }
        CalibrationSlider("Horizontales Sichtfeld", settings.hfovDeg, 30f..120f, 1f, "°", 0) { v ->
            onChange { it.copy(hfovDeg = v) }
        }
        CalibrationSlider("Seitliche Ausrichtung", settings.yawDeg, -15f..15f, 0.5f, "°", 1) { v ->
            onChange { it.copy(yawDeg = v) }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            TextButton(onClick = {
                onChange { ArSettings().copy(enabled = it.enabled, alwaysShow = it.alwaysShow) }
            }) { Text("Kalibrierung zurücksetzen") }
        }
    }
}

@Composable
private fun CalibrationSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    unit: String,
    decimals: Int,
    onValue: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(180.dp))
        Slider(
            value = value,
            onValueChange = { v -> onValue(((v / step).roundToInt() * step)) },
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            String.format(Locale.GERMANY, "%.${decimals}f %s", value, unit),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(72.dp).padding(start = 8.dp),
        )
    }
}
