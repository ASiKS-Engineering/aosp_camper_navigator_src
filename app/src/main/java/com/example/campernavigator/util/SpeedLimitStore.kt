package com.example.campernavigator.util

import android.content.Context
import com.example.campernavigator.NavigatorRuntime
import com.example.campernavigator.service.SpeedLimitResolver
import org.json.JSONObject
import org.maplibre.android.geometry.LatLng

/** Last speed limit state (camera sign and map limit), saved like [LastPositionStore] and loaded at start. */
object SpeedLimitStore {
    private const val KEY = "last_speed_limit"

    fun load(context: Context): SpeedLimitResolver.Snapshot? {
        val json = prefs(context).getString(KEY, null) ?: return null
        return try {
            val o = JSONObject(json)
            val lat = o.getDouble("lat")
            val lon = o.getDouble("lon")
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            SpeedLimitResolver.Snapshot(
                position = LatLng(lat, lon),
                cameraLimit = o.optIntOrNull("cameraLimit"),
                cameraDrivenM = o.optDouble("cameraDrivenM", 0.0),
                cameraStreet = o.optStringOrNull("cameraStreet"),
                cameraMapLimit = o.optIntOrNull("cameraMapLimit"),
                street = o.optStringOrNull("street"),
                mapLimit = o.optIntOrNull("mapLimit"),
                mapEstimated = o.optBoolean("mapEstimated", false),
            )
        } catch (e: Exception) {
            null
        }
    }

    /** [sync] uses commit() so the value survives a process kill right after shutdown. */
    fun save(context: Context, s: SpeedLimitResolver.Snapshot, sync: Boolean) {
        val o = JSONObject()
            .put("lat", s.position.latitude)
            .put("lon", s.position.longitude)
            .put("cameraDrivenM", s.cameraDrivenM)
            .put("mapEstimated", s.mapEstimated)
        s.cameraLimit?.let { o.put("cameraLimit", it) }
        s.cameraStreet?.let { o.put("cameraStreet", it) }
        s.cameraMapLimit?.let { o.put("cameraMapLimit", it) }
        s.street?.let { o.put("street", it) }
        s.mapLimit?.let { o.put("mapLimit", it) }
        val editor = prefs(context).edit().putString(KEY, o.toString())
        if (sync) editor.commit() else editor.apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(NavigatorRuntime.PREFS_NAME, Context.MODE_PRIVATE)

    private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
    private fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null
}
