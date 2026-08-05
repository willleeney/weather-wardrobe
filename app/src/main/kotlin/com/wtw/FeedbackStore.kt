package com.wtw

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar

data class FeedbackEntry(
    val tempMin: Double, val tempMax: Double,
    val feelsMin: Double, val feelsMax: Double,
    val rainProb: Int, val rainMm: Double,
    val weatherCode: Int, val windSpeed: Double,
    val month: Int,
    val items: Set<String>,
)

class FeedbackStore(ctx: Context) : SQLiteOpenHelper(ctx, "feedback.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE feedback (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                temp_min REAL, temp_max REAL,
                feels_min REAL, feels_max REAL,
                rain_prob INTEGER, rain_mm REAL,
                weather_code INTEGER, wind_speed REAL,
                month INTEGER,
                items TEXT,
                created_at INTEGER
            )
        """)
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            db.execSQL("DROP TABLE IF EXISTS feedback")
            onCreate(db)
        }
    }

    fun save(entry: FeedbackEntry) {
        // One entry per day — replace any existing
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        writableDatabase.delete("feedback", "created_at >= ?", arrayOf(startOfDay.toString()))

        writableDatabase.insert("feedback", null, ContentValues().apply {
            put("temp_min", entry.tempMin)
            put("temp_max", entry.tempMax)
            put("feels_min", entry.feelsMin)
            put("feels_max", entry.feelsMax)
            put("rain_prob", entry.rainProb)
            put("rain_mm", entry.rainMm)
            put("weather_code", entry.weatherCode)
            put("wind_speed", entry.windSpeed)
            put("month", entry.month)
            put("items", entry.items.sorted().joinToString(","))
            put("created_at", System.currentTimeMillis())
        })
    }

    fun all(): List<FeedbackEntry> {
        val cursor = readableDatabase.rawQuery("SELECT * FROM feedback ORDER BY created_at", null)
        val out = mutableListOf<FeedbackEntry>()
        while (cursor.moveToNext()) {
            fun col(name: String) = cursor.getColumnIndexOrThrow(name)
            out.add(FeedbackEntry(
                tempMin = cursor.getDouble(col("temp_min")),
                tempMax = cursor.getDouble(col("temp_max")),
                feelsMin = cursor.getDouble(col("feels_min")),
                feelsMax = cursor.getDouble(col("feels_max")),
                rainProb = cursor.getInt(col("rain_prob")),
                rainMm = cursor.getDouble(col("rain_mm")),
                weatherCode = cursor.getInt(col("weather_code")),
                windSpeed = cursor.getDouble(col("wind_speed")),
                month = cursor.getInt(col("month")),
                items = cursor.getString(col("items"))
                    .split(",").filter { it.isNotBlank() }.toSet(),
            ))
        }
        cursor.close()
        return out
    }

    fun todayEntry(): FeedbackEntry? {
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val cursor = readableDatabase.rawQuery(
            "SELECT * FROM feedback WHERE created_at >= ? LIMIT 1",
            arrayOf(startOfDay.toString())
        )
        val entry = if (cursor.moveToFirst()) {
            fun col(name: String) = cursor.getColumnIndexOrThrow(name)
            FeedbackEntry(
                tempMin = cursor.getDouble(col("temp_min")),
                tempMax = cursor.getDouble(col("temp_max")),
                feelsMin = cursor.getDouble(col("feels_min")),
                feelsMax = cursor.getDouble(col("feels_max")),
                rainProb = cursor.getInt(col("rain_prob")),
                rainMm = cursor.getDouble(col("rain_mm")),
                weatherCode = cursor.getInt(col("weather_code")),
                windSpeed = cursor.getDouble(col("wind_speed")),
                month = cursor.getInt(col("month")),
                items = cursor.getString(col("items"))
                    .split(",").filter { it.isNotBlank() }.toSet(),
            )
        } else null
        cursor.close()
        return entry
    }

    fun count(): Int {
        val cursor = readableDatabase.rawQuery("SELECT COUNT(*) FROM feedback", null)
        cursor.moveToFirst()
        val n = cursor.getInt(0)
        cursor.close()
        return n
    }
}
