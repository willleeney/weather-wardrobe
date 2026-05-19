package com.wtw

data class Weather(
    val tempMin: Double,
    val tempMax: Double,
    val feelsMin: Double,
    val feelsMax: Double,
    val rainProb: Int,
    val rainMm: Double,
    val weatherCode: Int,
    val windSpeed: Double,
    val location: String,
    val phrase: String,
)

data class Recommendation(
    val coat: String?,
    val top: String,
    val bottoms: String,
    val shoes: String,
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

fun recommend(w: Weather): Recommendation {
    val rf = w.feelsMin
    val needsWaterproof = w.rainProb >= 40 || w.weatherCode in RAIN_CODES
    val shoesWet = w.rainProb >= 20 || w.weatherCode in RAIN_CODES

    // Tops: pick ONE jumper, not both
    val top = when {
        rf >= 15 -> "t-shirt"
        rf >= 12 -> "t-shirt + light jumper"
        else     -> "t-shirt + heavy jumper"
    }

    // Coat: < 7° = warm jacket, waterproof only if rain >= 40%
    val coat = when {
        rf < 7 && needsWaterproof -> "warm + waterproof"
        rf < 7                    -> "warm jacket"
        needsWaterproof           -> "light waterproof"
        else                      -> null
    }

    // Bottoms
    val bottoms = if (rf < 15) "heavy trousers" else "light trousers"

    // Shoes: >= 20% rain = no nice shoes
    val shoes = if (shoesWet) "no nice shoes" else "nice shoes ok"

    // Note for big swings
    val swing = w.feelsMax - w.feelsMin
    val note = if (swing > 8) {
        "${swing.toInt()}° swing — layer up"
    } else null

    return Recommendation(coat, top, bottoms, shoes, note, shoesWet)
}
