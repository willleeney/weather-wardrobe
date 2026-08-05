package com.wtw

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.util.Log
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TAG = "WTW"

class WardrobeWidget : AppWidgetProvider() {

    companion object {
        @Volatile private var updating = false
        @Volatile private var lastUpdateStart = 0L
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        Log.d(TAG, "onUpdate called for ${ids.size} widget(s)")
        doUpdate(ctx, mgr, ids)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == "com.wtw.ACTION_REFRESH") {
            Log.d(TAG, "Refresh action received")
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WardrobeWidget::class.java))
            doUpdate(ctx, mgr, ids)
        }
    }

    private fun doUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        if (updating) {
            // Don't stay stuck forever — allow retry after 60s
            val elapsed = System.currentTimeMillis() - lastUpdateStart
            if (elapsed < 60_000) {
                Log.d(TAG, "Already updating (${elapsed / 1000}s ago), skipping")
                return
            }
            Log.w(TAG, "Update stuck for ${elapsed / 1000}s, forcing retry")
        }
        updating = true
        lastUpdateStart = System.currentTimeMillis()
        ids.forEach { id -> updateWidget(ctx, mgr, id) }
    }

    private fun refreshPendingIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, WardrobeWidget::class.java).apply {
            action = "com.wtw.ACTION_REFRESH"
        }
        return PendingIntent.getBroadcast(
            ctx, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun feedbackPendingIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, FeedbackActivity::class.java)
        return PendingIntent.getActivity(
            ctx, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateWidget(ctx: Context, mgr: AppWidgetManager, id: Int) {
        Log.d(TAG, "updateWidget id=$id")
        val views = RemoteViews(ctx.packageName, R.layout.widget_layout)
        val pending = refreshPendingIntent(ctx)

        // Make entire widget tappable to refresh
        views.setOnClickPendingIntent(R.id.widget_root, pending)
        views.setTextViewText(R.id.location, "UPDATING...")
        mgr.updateAppWidget(id, views)

        thread {
            try {
                var weather: Weather? = null
                var fromCache = false

                // Use fresh cache if available (< 30 min)
                val cached = loadCachedWeather(ctx)
                if (cached != null && cacheAge(ctx) < 30 * 60_000) {
                    weather = cached
                    fromCache = true
                    Log.d(TAG, "Using fresh cache (${cacheAge(ctx) / 1000}s old)")
                } else {
                    // Fetch fresh data, retry up to 3 times
                    var lastErr: Exception? = null
                    for (attempt in 1..3) {
                        try {
                            weather = fetchWeather(ctx)
                            break
                        } catch (e: java.net.SocketException) {
                            Log.w(TAG, "Attempt $attempt failed: ${e.message}")
                            lastErr = e
                            Thread.sleep(1000L * attempt)
                        } catch (e: java.io.IOException) {
                            Log.w(TAG, "Attempt $attempt failed: ${e.message}")
                            lastErr = e
                            Thread.sleep(1000L * attempt)
                        }
                    }

                    if (weather == null && cached != null) {
                        Log.w(TAG, "Fetch failed, using stale cache")
                        weather = cached
                        fromCache = true
                    } else if (weather == null && lastErr != null) {
                        throw lastErr
                    }
                }

                if (weather == null) {
                    Log.e(TAG, "No weather and no cache")
                    showError(ctx, mgr, id, "No location \u2014 open app to grant permission")
                    return@thread
                }

                if (!fromCache) saveCachedWeather(ctx, weather)

                // Try learned model first, fall back to rules, filter by palette
                val rec = recommendFiltered(ctx, weather!!)
                val usingModel = modelSampleCount(ctx) > 0

                Log.d(TAG, "Got weather: ${weather.phrase}, ${weather.tempMin}-${weather.tempMax} " +
                    "(cached=$fromCache, model=$usingModel)")

                val v = RemoteViews(ctx.packageName, R.layout.widget_layout)
                v.setOnClickPendingIntent(R.id.widget_root, pending)
                v.setOnClickPendingIntent(R.id.btn_log, feedbackPendingIntent(ctx))

                v.setTextViewText(R.id.location, weather.location.lowercase())
                v.setTextViewText(R.id.date,
                    SimpleDateFormat("EEE d MMM", Locale.UK).format(System.currentTimeMillis()))
                v.setTextViewText(R.id.temp_range,
                    "${weather.tempMin.toInt()}\u00B0 \u2014 ${weather.tempMax.toInt()}\u00B0")
                v.setTextViewText(R.id.feels_like,
                    "feels ${weather.feelsMin.toInt()}\u00B0 \u2014 ${weather.feelsMax.toInt()}\u00B0")

                val parts = mutableListOf(weather.phrase.lowercase())
                if (weather.windSpeed > 15) parts.add("${weather.windSpeed.toInt()} km/h")
                if (rec.isWet) parts.add("rain ${weather.rainProb}%")
                v.setTextViewText(R.id.conditions, parts.joinToString(" \u00B7 "))

                // Weather icon
                v.setImageViewResource(R.id.weather_icon, weatherIcon(weather.weatherCode))

                // Recommendations — distribute items across 4 lines
                val lines = distributeItems(rec.items)
                v.setTextViewText(R.id.rec_coat, lines.getOrElse(0) { "" })
                v.setTextViewText(R.id.rec_top, lines.getOrElse(1) { "" })
                v.setTextViewText(R.id.rec_bottom, lines.getOrElse(2) { "" })
                v.setTextViewText(R.id.rec_shoes, lines.getOrElse(3) { "" })

                // Note line
                val time = SimpleDateFormat("HH:mm", Locale.UK).format(System.currentTimeMillis())
                var noteText = time
                if (usingModel) {
                    val n = modelSampleCount(ctx)
                    noteText = "learned ($n) \u00B7 $noteText"
                }
                if (fromCache) {
                    val mins = cacheAge(ctx) / 60_000
                    val cacheStr = if (mins < 60) "cached ${mins}m ago"
                                   else "cached ${mins / 60}h ago"
                    noteText = "$cacheStr \u00B7 $noteText"
                }
                if (rec.note != null) noteText = "${rec.note} \u00B7 $noteText"
                v.setTextViewText(R.id.note, noteText)

                mgr.updateAppWidget(id, v)
                Log.d(TAG, "Widget updated successfully")

            } catch (e: Exception) {
                Log.e(TAG, "Widget update failed", e)
                showError(ctx, mgr, id, e.message ?: "Error")
            } finally {
                updating = false
            }
        }
    }

    private fun showError(ctx: Context, mgr: AppWidgetManager, id: Int, msg: String) {
        val v = RemoteViews(ctx.packageName, R.layout.widget_layout)
        v.setTextViewText(R.id.location, "WHAT TO WEAR")
        v.setTextViewText(R.id.temp_range, "\u2014")
        v.setTextViewText(R.id.feels_like, msg)
        v.setTextViewText(R.id.conditions, "Tap to retry")
        v.setTextViewText(R.id.rec_coat, "")
        v.setTextViewText(R.id.rec_top, "")
        v.setTextViewText(R.id.rec_bottom, "")
        v.setTextViewText(R.id.rec_shoes, "")
        v.setTextViewText(R.id.note, "")
        v.setTextViewText(R.id.btn_log, "")
        v.setOnClickPendingIntent(R.id.widget_root, refreshPendingIntent(ctx))
        mgr.updateAppWidget(id, v)
    }

    private fun fetchWeather(ctx: Context): Weather? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "No location permission")
            return null
        }

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        Log.d(TAG, "Providers: ${lm.allProviders}, enabled: ${lm.allProviders.filter { lm.isProviderEnabled(it) }}")

        // Try cached location first
        var loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)

        Log.d(TAG, "Cached location: $loc")

        // If no cached location, request one actively
        if (loc == null) {
            Log.d(TAG, "No cached location, requesting fresh fix...")
            loc = requestFreshLocation(lm)
            Log.d(TAG, "Fresh location: $loc")
        }

        if (loc == null) {
            Log.e(TAG, "Could not get any location")
            return null
        }

        val lat = loc.latitude
        val lon = loc.longitude
        Log.d(TAG, "Using location: $lat, $lon")

        val weatherUrl = "https://api.open-meteo.com/v1/forecast?" +
            "latitude=$lat&longitude=$lon" +
            "&daily=temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min," +
            "precipitation_probability_max,precipitation_sum,weather_code,wind_speed_10m_max" +
            "&timezone=auto&forecast_days=1"

        Log.d(TAG, "Fetching weather...")
        val weatherJson = httpGet(weatherUrl)
        val daily = weatherJson.getJSONObject("daily")

        val locationName = try {
            val geoUrl = "https://nominatim.openstreetmap.org/reverse?" +
                "format=json&lat=$lat&lon=$lon&zoom=10"
            val geoJson = httpGet(geoUrl)
            val addr = geoJson.getJSONObject("address")
            addr.optString("city", "")
                .ifEmpty { addr.optString("town", "") }
                .ifEmpty { addr.optString("village", "") }
                .ifEmpty { "%.2f, %.2f".format(lat, lon) }
        } catch (_: Exception) {
            "%.2f, %.2f".format(lat, lon)
        }

        val code = daily.getJSONArray("weather_code").getInt(0)

        return Weather(
            tempMin = daily.getJSONArray("temperature_2m_min").getDouble(0),
            tempMax = daily.getJSONArray("temperature_2m_max").getDouble(0),
            feelsMin = daily.getJSONArray("apparent_temperature_min").getDouble(0),
            feelsMax = daily.getJSONArray("apparent_temperature_max").getDouble(0),
            rainProb = daily.getJSONArray("precipitation_probability_max").optInt(0, 0),
            rainMm = daily.getJSONArray("precipitation_sum").optDouble(0, 0.0),
            weatherCode = code,
            windSpeed = daily.getJSONArray("wind_speed_10m_max").optDouble(0, 0.0),
            location = locationName,
            phrase = WMO_PHRASES[code] ?: "Unknown",
        )
    }

    @Suppress("MissingPermission")
    private fun requestFreshLocation(lm: LocationManager): Location? {
        val latch = CountDownLatch(1)
        var result: Location? = null

        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return null
        }

        Log.d(TAG, "Requesting single update from $provider")

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                result = location
                latch.countDown()
            }
            @Deprecated("Deprecated") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }

        try {
            lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        } catch (e: Exception) {
            Log.e(TAG, "requestSingleUpdate failed", e)
            return null
        }

        latch.await(15, TimeUnit.SECONDS)
        return result
    }

    private fun distributeItems(items: List<String>): List<String> {
        if (items.size <= 4) return items
        // Spread evenly across 4 lines, pairing from the top
        val lines = mutableListOf<String>()
        val perLine = items.size / 4
        val extra = items.size % 4
        var i = 0
        for (line in 0 until 4) {
            val n = perLine + if (line < extra) 1 else 0
            lines.add(items.subList(i, i + n).joinToString(" + "))
            i += n
        }
        return lines
    }

    private fun weatherIcon(code: Int): Int = when (code) {
        0, 1 -> R.drawable.ic_weather_clear
        2, 3 -> R.drawable.ic_weather_cloud
        45, 48 -> R.drawable.ic_weather_fog
        71, 73, 75, 77, 85, 86 -> R.drawable.ic_weather_snow
        95, 96, 99 -> R.drawable.ic_weather_thunder
        else -> R.drawable.ic_weather_rain // drizzle, rain, showers, freezing
    }

    private fun httpGet(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.setRequestProperty("User-Agent", "WhatToWear/1.0")
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        val body = conn.inputStream.bufferedReader().readText()
        Log.d(TAG, "HTTP ${conn.responseCode} from ${URL(url).host}")
        return JSONObject(body)
    }
}
