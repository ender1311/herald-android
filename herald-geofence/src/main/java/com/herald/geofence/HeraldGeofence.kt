@file:JvmName("HeraldGeofence")

package com.herald.geofence

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.herald.sdk.Herald
import com.herald.sdk.HeraldModuleApi
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Starts monitoring the app's geofences (Settings > Geofences in the console). Crossing one sends a `track` event
 * `$geofence_enter` or `$geofence_exit` with `geofence_id` and `geofence_name`.
 *
 * Call it at every launch, after [Herald.configure], once the app holds ACCESS_FINE_LOCATION and (Android 10+)
 * ACCESS_BACKGROUND_LOCATION. The SDK never asks for them and reads no location before this call. It downloads the
 * app's whole geofence list (no location is sent to choose regions) and registers all of them with Play Services:
 * an app has at most 100, which is Android's limit. Without the permissions it does nothing. The console's
 * "Geofences" SDK setting can turn monitoring off for every device.
 */
fun Herald.enableGeofences() = GeofenceMonitor.enable()

/** Stops monitoring Herald's geofences until [enableGeofences] is called again. */
fun Herald.disableGeofences() = GeofenceMonitor.disable()

internal data class GeofenceItem(val id: String, val name: String, val latitude: Double, val longitude: Double, val radiusMeters: Float)

/** The `data` of a `GET /api/v1/sdk/geofences` 200: the list, and whether the app's "Geofences" SDK setting is on. */
internal data class GeofenceList(val enabled: Boolean, val geofences: List<GeofenceItem>) {
    fun toJson(): String = JSONObject().put("enabled", enabled).put(
        "geofences",
        JSONArray(
            geofences.map {
                JSONObject().put("id", it.id).put("name", it.name).put("latitude", it.latitude)
                    .put("longitude", it.longitude).put("radiusMeters", it.radiusMeters.toDouble())
            },
        ),
    ).toString()

    companion object {
        /** A 200 body `{ "data": { … } }`, or the cached `data` itself; null when unreadable. */
        fun parse(body: String): GeofenceList? = runCatching {
            val json = JSONObject(body)
            val data = json.optJSONObject("data") ?: json
            val items = data.getJSONArray("geofences")
            GeofenceList(
                data.getBoolean("enabled"),
                (0 until items.length()).map { i ->
                    val g = items.getJSONObject(i)
                    GeofenceItem(g.getString("id"), g.getString("name"), g.getDouble("latitude"), g.getDouble("longitude"), g.getDouble("radiusMeters").toFloat())
                },
            )
        }.getOrNull()
    }
}

/** One event per geofence per transition per 5 minutes on the device. */
internal object GeofenceRateLimit {
    const val INTERVAL_MS = 5 * 60 * 1000L

    fun allows(key: String, now: Long, last: Map<String, Long>): Boolean = last[key]?.let { now - it >= INTERVAL_MS } ?: true
}

internal object GeofenceMonitor {
    const val PREFIX = "herald:"

    /** Play Services monitors at most 100 geofences per app; the console allows 100 per app. */
    const val LIMIT = 100
    private const val TAG = "HeraldGeofence"
    private const val PREFS = "herald_geofence"

    @OptIn(HeraldModuleApi::class)
    fun enable() {
        val config = Herald.moduleConfig
        if (config == null) {
            Log.e(TAG, "enableGeofences: call Herald.configure first")
            return
        }
        val context = config.context
        if (!Herald.isEnabled(context)) return
        if (!hasPermission(context)) {
            Log.w(TAG, "enableGeofences: needs fine and background location permission, which the app must request")
            return
        }
        val prefs = prefs(context)
        if (prefs.getString("appKey", null) != config.appKey) prefs.edit().clear().putString("appKey", config.appKey).apply()
        cached(prefs)?.let { apply(context, it) }
        thread(isDaemon = true, name = "herald-geofence") {
            // A network error or any status but 200 keeps the cached list.
            val connection = runCatching { URL("${config.endpoint}/api/v1/sdk/geofences").openConnection() as HttpURLConnection }.getOrNull()
                ?: return@thread
            try {
                connection.setRequestProperty("x-herald-app-key", config.appKey)
                prefs.getString("etag", null)?.let { connection.setRequestProperty("If-None-Match", it) }
                connection.connectTimeout = 15_000
                connection.readTimeout = 15_000
                if (connection.responseCode != 200) return@thread
                val list = GeofenceList.parse(connection.inputStream.bufferedReader().readText()) ?: return@thread
                prefs.edit().putString("etag", connection.getHeaderField("ETag")).putString("list", list.toJson()).apply()
                apply(context, list)
            } catch (e: Exception) {
                Log.i(TAG, "Geofence fetch failed (${e.javaClass.simpleName}); keeping the cached list")
            } finally {
                connection.disconnect()
            }
        }
    }

    @OptIn(HeraldModuleApi::class)
    fun disable() {
        val context = Herald.moduleConfig?.context ?: return
        LocationServices.getGeofencingClient(context).removeGeofences(pendingIntent(context))
    }

    private fun hasPermission(context: Context): Boolean {
        val granted = { p: String -> context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED }
        return granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    }

    /** Replaces Herald's registered geofences with the list (none while the setting is off). */
    @SuppressLint("MissingPermission") // checked in enable()
    private fun apply(context: Context, list: GeofenceList) {
        val client = LocationServices.getGeofencingClient(context)
        val intent = pendingIntent(context)
        client.removeGeofences(intent).addOnCompleteListener {
            if (!list.enabled) {
                Log.i(TAG, "Geofences are turned off remotely")
                return@addOnCompleteListener
            }
            val fences = list.geofences.take(LIMIT).map {
                Geofence.Builder().setRequestId(PREFIX + it.id).setCircularRegion(it.latitude, it.longitude, it.radiusMeters)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT).build()
            }
            if (fences.isEmpty()) return@addOnCompleteListener
            // No initial trigger: being inside one already when it is registered sends nothing, as on iOS.
            val request = GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build()
            client.addGeofences(request, intent).addOnFailureListener { Log.e(TAG, "Could not register geofences", it) }
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        // Play Services fills in the event, so the intent must be mutable from Android 12.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, 0, Intent(context, GeofenceReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun cached(prefs: SharedPreferences): GeofenceList? = prefs.getString("list", null)?.let(GeofenceList::parse)

    /** A transition Play Services reported: rate-limited, then tracked with the geofence's name from the cached list. */
    fun crossed(context: Context, requestId: String, event: String, now: Long = System.currentTimeMillis()) {
        if (!requestId.startsWith(PREFIX) || !Herald.isEnabled(context)) return
        val prefs = prefs(context)
        val list = cached(prefs)?.takeIf { it.enabled } ?: return
        val id = requestId.removePrefix(PREFIX)
        val key = "$id:$event"
        val stored = runCatching { JSONObject(prefs.getString("lastEvents", "{}")!!) }.getOrDefault(JSONObject())
        val last = stored.keys().asSequence().associateWith { stored.getLong(it) }
        if (!GeofenceRateLimit.allows(key, now, last)) return
        val kept = last.filterValues { now - it < GeofenceRateLimit.INTERVAL_MS } + (key to now)
        prefs.edit().putString("lastEvents", JSONObject(kept).toString()).apply()
        val name = list.geofences.firstOrNull { it.id == id }?.name ?: ""
        Herald.track(event, mapOf("geofence_id" to id, "geofence_name" to name))
        Herald.flush()
    }
}

/** Receives Play Services geofence transitions. Declared in this module's manifest. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            Log.e("HeraldGeofence", "Geofence error: ${GeofenceStatusCodes.getStatusCodeString(event.errorCode)}")
            return
        }
        val name = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "\$geofence_enter"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "\$geofence_exit"
            else -> return
        }
        event.triggeringGeofences?.forEach { GeofenceMonitor.crossed(context, it.requestId, name) }
    }
}
