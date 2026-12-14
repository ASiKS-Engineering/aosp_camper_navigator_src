package com.example.campernavigator.util

import org.json.JSONObject
import java.io.File

/**
 * Dimensions from `vehicles/<id>.json` of an imported vehicle pack (weights in tonnes).
 *
 * The trailer values are what the "Mit Anhänger" switch adds on top of the vehicle model; the vehicle model
 * itself only describes the vehicle without trailer.
 */
data class VehiclePackInfo(
    val name: String?,
    val height: Double,
    val width: Double,
    val length: Double,
    val weight: Double,
    val trailerEnabled: Boolean,
    val trailerLength: Double,
    val trailerWeight: Double
) {
    companion object {
        const val DEFAULT_TRAILER_LENGTH = 4.5
        const val DEFAULT_TRAILER_WEIGHT = 0.9

        fun fromJson(vehicle: JSONObject): VehiclePackInfo {
            val trailer = vehicle.optJSONObject("trailer")
            fun positive(value: Double, fallback: Double) = if (value.isNaN() || value <= 0) fallback else value
            return VehiclePackInfo(
                name = vehicle.optString("name").takeIf { it.isNotBlank() },
                height = vehicle.optDouble("height", 3.22),
                width = vehicle.optDouble("width", 2.35),
                length = vehicle.optDouble("length", 7.2),
                weight = vehicle.optDouble("weight", 3.5),
                trailerEnabled = trailer?.optBoolean("enabled", false) ?: false,
                trailerLength = positive(trailer?.optDouble("length") ?: Double.NaN, DEFAULT_TRAILER_LENGTH),
                trailerWeight = positive(trailer?.optDouble("weight") ?: Double.NaN, DEFAULT_TRAILER_WEIGHT)
            )
        }

        /** Reads the first JSON file in `vehicles/` below [vehicleDir]; null if there is none or it cannot be parsed. */
        fun read(vehicleDir: File): VehiclePackInfo? {
            val file = File(vehicleDir, "vehicles").listFiles { f -> f.extension == "json" }?.firstOrNull() ?: return null
            return try {
                JSONObject(JsonUtil.sanitizeJson(file.readText())).optJSONObject("vehicle")?.let { fromJson(it) }
            } catch (e: Exception) {
                FileLogger.log("VehiclePackInfo: $file unreadable: ${e.message}", "WARN")
                null
            }
        }
    }
}
