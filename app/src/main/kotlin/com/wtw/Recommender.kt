package com.wtw

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class Weather(
    val tempMin: Double, val tempMax: Double,
    val feelsMin: Double, val feelsMax: Double,
    val rainProb: Int, val rainMm: Double,
    val weatherCode: Int, val windSpeed: Double,
    val location: String, val phrase: String,
)

data class Recommendation(
    val items: List<String>,
    val note: String?,
    val isWet: Boolean,
)

// WMO codes that mean precipitation
private val RAIN_CODES = setOf(
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67,
    71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99,
)

val WMO_PHRASES = mapOf(
    0 to "Clear", 1 to "Mostly clear", 2 to "Partly cloudy", 3 to "Overcast",
    45 to "Foggy", 48 to "Rime fog",
    51 to "Light drizzle", 53 to "Drizzle", 55 to "Heavy drizzle",
    56 to "Freezing drizzle", 57 to "Heavy freezing drizzle",
    61 to "Light rain", 63 to "Rain", 65 to "Heavy rain",
    66 to "Freezing rain", 67 to "Heavy freezing rain",
    71 to "Light snow", 73 to "Snow", 75 to "Heavy snow", 77 to "Snow grains",
    80 to "Light showers", 81 to "Showers", 82 to "Heavy showers",
    85 to "Snow showers", 86 to "Heavy snow showers",
    95 to "Thunderstorm", 96 to "Thunderstorm + hail", 99 to "Thunderstorm + hail",
)

/* ======== Rule-based recommendation (fallback) ======== */

fun recommend(w: Weather): Recommendation {
    val rf = w.feelsMin
    val wet = w.rainProb >= 40 || w.weatherCode in RAIN_CODES
    val shoesWet = w.rainProb >= 20 || w.weatherCode in RAIN_CODES

    val items = mutableListOf("t-shirt")

    if (rf < 12) items.add("heavy jumper")
    else if (rf < 15) items.add("light jumper")

    if (rf < 7) items.add("warm jacket")
    if (wet) items.add("light waterproof")

    items.add(if (rf < 15) "heavy trousers" else "light trousers")
    items.add(if (shoesWet) "waterproof shoes" else "nice shoes")

    val swing = w.feelsMax - w.feelsMin
    val note = if (swing > 8) "${swing.toInt()}\u00B0 swing \u2014 layer up" else null

    return Recommendation(items, note, shoesWet)
}

/* ======== Weather cache (SharedPreferences) ======== */

private const val CACHE_PREFS = "wtw_cache"

fun saveCachedWeather(ctx: Context, w: Weather) {
    ctx.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE).edit().apply {
        putFloat("tempMin", w.tempMin.toFloat())
        putFloat("tempMax", w.tempMax.toFloat())
        putFloat("feelsMin", w.feelsMin.toFloat())
        putFloat("feelsMax", w.feelsMax.toFloat())
        putInt("rainProb", w.rainProb)
        putFloat("rainMm", w.rainMm.toFloat())
        putInt("weatherCode", w.weatherCode)
        putFloat("windSpeed", w.windSpeed.toFloat())
        putString("location", w.location)
        putString("phrase", w.phrase)
        putLong("cachedAt", System.currentTimeMillis())
        apply()
    }
}

fun loadCachedWeather(ctx: Context): Weather? {
    val p = ctx.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
    if (!p.contains("cachedAt")) return null
    return Weather(
        tempMin = p.getFloat("tempMin", 0f).toDouble(),
        tempMax = p.getFloat("tempMax", 0f).toDouble(),
        feelsMin = p.getFloat("feelsMin", 0f).toDouble(),
        feelsMax = p.getFloat("feelsMax", 0f).toDouble(),
        rainProb = p.getInt("rainProb", 0),
        rainMm = p.getFloat("rainMm", 0f).toDouble(),
        weatherCode = p.getInt("weatherCode", 0),
        windSpeed = p.getFloat("windSpeed", 0f).toDouble(),
        location = p.getString("location", "") ?: "",
        phrase = p.getString("phrase", "") ?: "",
    )
}

fun cacheAge(ctx: Context): Long {
    val p = ctx.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
    return System.currentTimeMillis() - p.getLong("cachedAt", 0)
}

/* ======== Item palette ======== */

private const val ITEMS_PREFS = "wtw_items"

val DEFAULT_ITEMS = listOf(
    "t-shirt", "light jumper", "heavy jumper",
    "light waterproof", "warm jacket",
    "light trousers", "heavy trousers",
    "nice shoes", "waterproof shoes",
)

fun getItemPalette(ctx: Context): List<String> {
    val csv = ctx.getSharedPreferences(ITEMS_PREFS, Context.MODE_PRIVATE)
        .getString("items", null) ?: return DEFAULT_ITEMS
    return csv.split(",").filter { it.isNotBlank() }
}

fun addItemToPalette(ctx: Context, item: String) {
    val current = getItemPalette(ctx).toMutableSet()
    current.add(item.trim().lowercase())
    ctx.getSharedPreferences(ITEMS_PREFS, Context.MODE_PRIVATE)
        .edit().putString("items", current.sorted().joinToString(",")).apply()
}

fun removeItemFromPalette(ctx: Context, item: String) {
    val current = getItemPalette(ctx).toMutableList()
    current.remove(item)
    ctx.getSharedPreferences(ITEMS_PREFS, Context.MODE_PRIVATE)
        .edit().putString("items", current.joinToString(",")).apply()
}

fun reorderPalette(ctx: Context, items: List<String>) {
    ctx.getSharedPreferences(ITEMS_PREFS, Context.MODE_PRIVATE)
        .edit().putString("items", items.joinToString(",")).apply()
}

/* ======== On-device learned model (single decision tree) ======== */

private const val MODEL_PREFS = "wtw_model"
private const val MIN_SAMPLES = 5
private const val TAG = "WTW_ML"

fun weatherFeatures(w: Weather, month: Int) = doubleArrayOf(
    w.tempMin, w.tempMax, w.feelsMin, w.feelsMax,
    w.rainProb.toDouble(), w.rainMm,
    w.weatherCode.toDouble(), w.windSpeed,
    month.toDouble(),
)

fun trainModel(ctx: Context) {
    val entries = FeedbackStore(ctx).all()
    if (entries.size < MIN_SAMPLES) {
        Log.d(TAG, "Only ${entries.size} samples, need $MIN_SAMPLES — skipping")
        return
    }

    Log.d(TAG, "Training on ${entries.size} samples...")

    val X = entries.map { e ->
        weatherFeatures(
            Weather(e.tempMin, e.tempMax, e.feelsMin, e.feelsMax,
                e.rainProb, e.rainMm, e.weatherCode, e.windSpeed, "", ""),
            e.month
        )
    }
    // Label = the full outfit as a sorted comma-joined string
    val Y = entries.map { it.items.sorted().joinToString(",") }

    val tree = DecisionTree.train(X, Y)

    val model = JSONObject()
    tree?.let { model.put("tree", it.toJson()) }
    model.put("n", entries.size)

    ctx.getSharedPreferences(MODEL_PREFS, Context.MODE_PRIVATE)
        .edit().putString("model", model.toString()).apply()

    Log.d(TAG, "Model saved (${entries.size} samples)")
}

fun recommendLearned(ctx: Context, w: Weather): Recommendation? {
    val json = ctx.getSharedPreferences(MODEL_PREFS, Context.MODE_PRIVATE)
        .getString("model", null) ?: return null
    val model = try { JSONObject(json) } catch (_: Exception) { return null }
    if (!model.has("tree")) return null

    val month = Calendar.getInstance().get(Calendar.MONTH) + 1
    val f = weatherFeatures(w, month)

    val outfit = try {
        DecisionTree.fromJson(model.getJSONObject("tree")).predict(f)
    } catch (_: Exception) { return null }

    val items = outfit.split(",").filter { it.isNotBlank() }
    if (items.isEmpty()) return null

    val isWet = w.rainProb >= 20 || w.weatherCode in RAIN_CODES
    val swing = w.feelsMax - w.feelsMin
    val note = if (swing > 8) "${swing.toInt()}\u00B0 swing \u2014 layer up" else null

    return Recommendation(items, note, isWet)
}

fun modelSampleCount(ctx: Context): Int {
    val json = ctx.getSharedPreferences(MODEL_PREFS, Context.MODE_PRIVATE)
        .getString("model", null) ?: return 0
    return try { JSONObject(json).optInt("n", 0) } catch (_: Exception) { 0 }
}

/** Filter recommendation items to only those in the user's palette. */
fun recommendFiltered(ctx: Context, w: Weather): Recommendation {
    val rec = recommendLearned(ctx, w) ?: recommend(w)
    val palette = getItemPalette(ctx).toSet()
    return rec.copy(items = rec.items.filter { it in palette })
}

/* ======== Shared weather fetching ======== */

private const val FETCH_TAG = "WTW"

fun fetchWeather(ctx: Context): Weather? {
    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
        != PackageManager.PERMISSION_GRANTED) return null

    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @Suppress("MissingPermission")
    var loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        ?: lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
        ?: lm.getLastKnownLocation(LocationManager.FUSED_PROVIDER)

    if (loc == null) {
        loc = requestFreshLocation(lm)
    }
    if (loc == null) return null

    val lat = loc.latitude
    val lon = loc.longitude

    val weatherUrl = "https://api.open-meteo.com/v1/forecast?" +
        "latitude=$lat&longitude=$lon" +
        "&daily=temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min," +
        "precipitation_probability_max,precipitation_sum,weather_code,wind_speed_10m_max" +
        "&timezone=auto&forecast_days=1"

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

    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) { result = location; latch.countDown() }
        @Deprecated("Deprecated") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    try {
        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
    } catch (_: Exception) { return null }

    latch.await(15, TimeUnit.SECONDS)
    return result
}

private fun httpGet(url: String): JSONObject {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.requestMethod = "GET"
    conn.setRequestProperty("User-Agent", "WhatToWear/1.0")
    conn.connectTimeout = 10000
    conn.readTimeout = 10000
    val body = conn.inputStream.bufferedReader().readText()
    return JSONObject(body)
}
