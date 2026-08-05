package com.wtw

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread

class FeedbackActivity : Activity() {

    private val selected = mutableSetOf<String>()
    private val chipMap = mutableMapOf<String, TextView>()
    private val rowMap = mutableMapOf<String, LinearLayout>()
    private lateinit var chipContainer: LinearLayout
    private lateinit var rootFrame: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ), 1)
            return
        }

        loadAndBuild()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 1 && results.any { it == PackageManager.PERMISSION_GRANTED }) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                    arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
                return
            }
        }
        loadAndBuild()
    }

    private fun loadAndBuild() {
        // If we have fresh-enough cache, build immediately
        val cached = loadCachedWeather(this)
        if (cached != null && cacheAge(this) < 30 * 60_000) {
            buildUI()
            return
        }
        // Show loading, fetch in background
        setContentView(TextView(this).apply {
            text = "loading weather..."
            setTextColor(Color.parseColor("#666666"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
        })
        thread {
            try {
                val w = fetchWeather(this)
                if (w != null) saveCachedWeather(this, w)
            } catch (_: Exception) {}
            runOnUiThread { buildUI() }
        }
    }

    private fun buildUI() {
        val weather = loadCachedWeather(this)
        val rec = weather?.let { recommendFiltered(this, it) }
        val palette = getItemPalette(this).toSet()

        // Pre-populate from today's saved entry, or from recommendation
        // Only include items still in the palette
        selected.clear()
        chipMap.clear()
        rowMap.clear()
        val todaySaved = FeedbackStore(this).todayEntry()
        if (todaySaved != null) {
            selected.addAll(todaySaved.items.filter { it in palette })
        } else if (rec != null) {
            selected.addAll(rec.items)
        }

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(48), dp(24), dp(32))
        }

        // ── Weather section ──
        if (weather != null) {
            root.addView(TextView(this).apply {
                text = weather.location.lowercase()
                setTextColor(Color.parseColor("#80FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
                letterSpacing = 0.12f
            })

            root.addView(TextView(this).apply {
                text = SimpleDateFormat("EEE d MMM", Locale.UK).format(System.currentTimeMillis())
                setTextColor(Color.parseColor("#4DFFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(2), 0, dp(8))
            })

            root.addView(TextView(this).apply {
                text = "${weather.tempMin.toInt()}\u00B0 \u2014 ${weather.tempMax.toInt()}\u00B0"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
                typeface = Typeface.MONOSPACE
            })

            root.addView(TextView(this).apply {
                text = "feels ${weather.feelsMin.toInt()}\u00B0 \u2014 ${weather.feelsMax.toInt()}\u00B0"
                setTextColor(Color.parseColor("#66FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
            })

            val parts = mutableListOf(weather.phrase.lowercase())
            if (weather.windSpeed > 15) parts.add("${weather.windSpeed.toInt()} km/h")
            if (weather.rainProb >= 20) parts.add("rain ${weather.rainProb}%")
            root.addView(TextView(this).apply {
                text = parts.joinToString(" \u00B7 ")
                setTextColor(Color.parseColor("#66FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(2), 0, 0)
            })

            // Show today's logged items if saved, otherwise model/rules recommendation
            val displayItems = if (todaySaved != null) {
                todaySaved.items.filter { it in palette }
            } else {
                rec?.items ?: emptyList()
            }
            if (displayItems.isNotEmpty()) {
                root.addView(TextView(this).apply {
                    text = displayItems.joinToString(" \u00B7 ")
                    setTextColor(Color.parseColor("#E6FFFFFF"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.MONOSPACE
                    setPadding(0, dp(12), 0, 0)
                })

                val n = modelSampleCount(this)
                if (n > 0) {
                    root.addView(TextView(this).apply {
                        text = "learned from $n entries"
                        setTextColor(Color.parseColor("#444444"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                        typeface = Typeface.MONOSPACE
                        setPadding(0, dp(4), 0, 0)
                    })
                }
            }
        } else {
            root.addView(TextView(this).apply {
                text = "waiting for weather data\nadd the widget to your home screen"
                setTextColor(Color.parseColor("#666666"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.MONOSPACE
                setLineSpacing(0f, 1.4f)
                setPadding(0, 0, 0, dp(12))
            })
        }

        // ── Divider ──
        root.addView(FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#222222"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { topMargin = dp(24); bottomMargin = dp(24) }
        })

        // ── Feedback section ──
        root.addView(TextView(this).apply {
            text = if (todaySaved != null) "logged today" else "what did you wear?"
            setTextColor(Color.parseColor("#E8E8E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(16))
        })

        chipContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnDragListener(chipDragListener)
        }
        for (item in getItemPalette(this)) addChip(item)
        root.addView(chipContainer)

        // Add custom item row
        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        val input = EditText(this).apply {
            hint = "add your own..."
            setHintTextColor(Color.parseColor("#444444"))
            setTextColor(Color.parseColor("#E8E8E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1A"))
                cornerRadius = dp(6).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fun addCustomItem() {
            val name = input.text.toString().trim().lowercase()
            if (name.isNotEmpty() && name !in chipMap) {
                addItemToPalette(this, name)
                addChip(name)
                selected.add(name)
                styleChip(name)
            }
            input.text.clear()
        }

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { addCustomItem(); true } else false
        }

        val addBtn = TextView(this).apply {
            text = "+"
            setTextColor(Color.parseColor("#E8E8E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#333333"))
                cornerRadius = dp(6).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
            setOnClickListener { addCustomItem() }
        }

        addRow.addView(input)
        addRow.addView(addBtn)
        root.addView(addRow)

        // Entry count
        val count = FeedbackStore(this).count()
        if (count > 0) {
            root.addView(TextView(this).apply {
                text = "$count entries logged"
                setTextColor(Color.parseColor("#444444"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(20), 0, 0)
            })
        }

        // Save button
        root.addView(TextView(this).apply {
            text = "save"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(14), dp(24), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E8E8E8"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
            setOnClickListener { save() }
        })

        scroll.addView(root)
        rootFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        rootFrame.addView(scroll)
        setContentView(rootFrame)
    }

    private fun showConfirmDelete(item: String, row: LinearLayout) {
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#CC000000"))
            setOnClickListener { rootFrame.removeView(this) }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(20))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1A1A"))
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply { marginStart = dp(40); marginEnd = dp(40) }
            setOnClickListener {}
        }

        card.addView(TextView(this).apply {
            text = "remove \"$item\"?"
            setTextColor(Color.parseColor("#E8E8E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.MONOSPACE
        })

        card.addView(TextView(this).apply {
            text = "this will permanently delete it from your clothing list"
            setTextColor(Color.parseColor("#666666"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(8), 0, dp(20))
        })

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        buttons.addView(TextView(this).apply {
            text = "cancel"
            setTextColor(Color.parseColor("#888888"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { rootFrame.removeView(overlay) }
        })

        buttons.addView(TextView(this).apply {
            text = "remove"
            setTextColor(Color.parseColor("#FF5555"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
            setOnClickListener {
                removeItemFromPalette(this@FeedbackActivity, item)
                selected.remove(item)
                chipMap.remove(item)
                rowMap.remove(item)
                chipContainer.removeView(row)
                rootFrame.removeView(overlay)
                // Refresh widget so it drops the deleted item
                sendBroadcast(Intent("com.wtw.ACTION_REFRESH").apply {
                    component = ComponentName(this@FeedbackActivity, WardrobeWidget::class.java)
                })
            }
        })

        card.addView(buttons)
        overlay.addView(card)
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun addChip(item: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }

        val label = TextView(this).apply {
            text = item
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (item in selected) selected.remove(item) else selected.add(item)
                styleChip(item)
            }
            setOnLongClickListener {
                val shadow = View.DragShadowBuilder(row)
                row.startDragAndDrop(null, shadow, item, 0)
                row.alpha = 0.3f
                true
            }
        }

        val deleteBtn = TextView(this).apply {
            text = "\u00D7"
            setTextColor(Color.parseColor("#555555"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { showConfirmDelete(item, row) }
        }

        row.addView(label)
        row.addView(deleteBtn)
        chipMap[item] = label
        rowMap[item] = row
        styleChip(item)
        chipContainer.addView(row)
    }

    private fun styleChip(item: String) {
        val chip = chipMap[item] ?: return
        val row = rowMap[item] ?: return
        val on = item in selected
        chip.setTextColor(Color.parseColor(if (on) "#111111" else "#888888"))
        row.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (on) "#E8E8E8" else "#1A1A1A"))
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun save() {
        val weather = loadCachedWeather(this)
        if (weather == null) {
            Toast.makeText(this, "no weather data yet", Toast.LENGTH_SHORT).show()
            return
        }

        FeedbackStore(this).save(FeedbackEntry(
            tempMin = weather.tempMin, tempMax = weather.tempMax,
            feelsMin = weather.feelsMin, feelsMax = weather.feelsMax,
            rainProb = weather.rainProb, rainMm = weather.rainMm,
            weatherCode = weather.weatherCode, windSpeed = weather.windSpeed,
            month = Calendar.getInstance().get(Calendar.MONTH) + 1,
            items = selected,
        ))

        trainModel(this)

        sendBroadcast(Intent("com.wtw.ACTION_REFRESH").apply {
            component = ComponentName(this@FeedbackActivity, WardrobeWidget::class.java)
        })

        Toast.makeText(this, "saved", Toast.LENGTH_SHORT).show()

        // Rebuild UI so recommendations update
        buildUI()
    }

    private val chipDragListener = View.OnDragListener { _, event ->
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> true
            DragEvent.ACTION_DROP -> {
                val draggedItem = event.localState as String
                val draggedRow = rowMap[draggedItem] ?: return@OnDragListener false
                var targetIndex = chipContainer.childCount
                for (i in 0 until chipContainer.childCount) {
                    val child = chipContainer.getChildAt(i)
                    if (event.y < child.top + child.height / 2f) {
                        targetIndex = i
                        break
                    }
                }
                chipContainer.removeView(draggedRow)
                if (targetIndex > chipContainer.childCount) targetIndex = chipContainer.childCount
                chipContainer.addView(draggedRow, targetIndex)
                draggedRow.alpha = 1f
                saveOrder()
                true
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                val draggedItem = event.localState as? String
                if (draggedItem != null) rowMap[draggedItem]?.alpha = 1f
                true
            }
            else -> true
        }
    }

    private fun saveOrder() {
        val items = (0 until chipContainer.childCount).mapNotNull { i ->
            val row = chipContainer.getChildAt(i)
            rowMap.entries.find { it.value === row }?.key
        }
        reorderPalette(this, items)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
