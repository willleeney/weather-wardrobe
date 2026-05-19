package com.wtw

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.app.Activity
import android.widget.TextView
import android.widget.LinearLayout
import android.view.Gravity
import android.graphics.Color
import android.util.TypedValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class PermissionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(64, 64, 64, 64)
        }

        val title = TextView(this).apply {
            text = "what to wear"
            setTextColor(Color.parseColor("#E8E8E8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.CENTER
        }

        val sub = TextView(this).apply {
            text = "\nGrant location permission, then add the widget to your home screen.\n\nLong-press home screen → Widgets → What to Wear"
            setTextColor(Color.parseColor("#888888"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.4f)
        }

        layout.addView(title)
        layout.addView(sub)
        setContentView(layout)

        requestLocationPermission()
    }

    private fun requestLocationPermission() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        // Background location requested separately on Android 10+
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.any { it == PackageManager.PERMISSION_GRANTED }) {
            // Also request background location for widget updates
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                        2
                    )
                    return
                }
            }
            triggerWidgetUpdate()
        }
    }

    private fun triggerWidgetUpdate() {
        val intent = Intent("com.wtw.ACTION_REFRESH")
        intent.component = ComponentName(this, WardrobeWidget::class.java)
        sendBroadcast(intent)
    }
}
