package com.pocsc

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.LinearLayout
import android.text.Editable
import android.text.TextWatcher
import android.content.Context
import android.widget.Toast

class ScreenPermissionActivity : Activity() {
    private var projectionData: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), 1001)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK && data != null) {
            projectionData = data
            // Show app selection dialog
            showAppSelectionDialog()
        } else {
            finish()
        }
    }

    private fun showAppSelectionDialog() {
        val prefs = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
        val lastPackage = prefs.getString("last_selected_app", null)
        val lastAppName = if (lastPackage != null) getAppName(lastPackage) else null
        val recentPackage = getRecentApp()
        val recentAppName = if (recentPackage != null) getAppName(recentPackage) else null

        // Build options dynamically
        val options = mutableListOf<String>()
        options.add("📱 Capture Entire Screen")

        if (recentAppName != null && recentPackage != packageName) {
            options.add("⏱️ Recent App: $recentAppName")
        }

        if (lastAppName != null) {
            options.add("🔖 Last Selected: $lastAppName")
        }

        options.add("🔍 Select Specific App")

        AlertDialog.Builder(this)
            .setTitle("📸 Choose Screen Capture Mode")
            .setItems(options.toTypedArray()) { dialog, which ->
                when (options[which]) {
                    options[0] -> {
                        // Entire screen
                        startCaptureService(null)
                    }
                    else -> {
                        // Check if it's recent app option
                        if (options[which].startsWith("⏱️") && recentPackage != null) {
                            startCaptureService(recentPackage)
                        }
                        // Check if it's last selected option
                        else if (options[which].startsWith("🔖") && lastPackage != null) {
                            startCaptureService(lastPackage)
                        }
                        // Otherwise it's the select specific app option
                        else {
                            showAppPicker()
                        }
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
                finish()
            }
            .setOnCancelListener {
                finish()
            }
            .show()
    }

    private fun getAppName(packageName: String): String {
        return try {
            val pm = packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }
    }

    private fun getRecentApp(): String? {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
                val time = System.currentTimeMillis()

                // Get usage stats for the last 5 minutes
                val stats = usm.queryUsageStats(
                    android.app.usage.UsageStatsManager.INTERVAL_BEST,
                    time - 300000,  // Last 5 minutes
                    time
                )

                if (stats != null && stats.isNotEmpty()) {
                    // Find the most recently used app (excluding this app)
                    val sortedStats = stats
                        .filter { it.packageName != packageName } // Exclude this app
                        .sortedByDescending { it.lastTimeUsed }

                    val recentApp = sortedStats.firstOrNull()
                    if (recentApp != null && (time - recentApp.lastTimeUsed) < 300000) {
                        // Check if the app is still installed and launchable
                        val pm = packageManager
                        if (pm.getLaunchIntentForPackage(recentApp.packageName) != null) {
                            return recentApp.packageName
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            android.util.Log.e("ScreenPermissionActivity", "Error getting recent app: ${e.message}")
            null
        }
    }

    private fun showAppPicker() {
        val pm = packageManager
        val allApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { app ->
                // Filter to only show launchable apps (excluding this app)
                app.packageName != packageName && pm.getLaunchIntentForPackage(app.packageName) != null
            }
            .sortedBy { app -> pm.getApplicationLabel(app).toString().lowercase() }

        // Create custom dialog with search
        val dialogView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 16)
        }

        // Add search box
        val searchBox = EditText(this).apply {
            hint = "🔍 Search apps..."
            setPadding(24, 24, 24, 24)
            textSize = 16f
            setBackgroundResource(android.R.drawable.edit_text)
        }
        dialogView.addView(searchBox)

        // Add spacing
        val spacer = android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                16
            )
        }
        dialogView.addView(spacer)

        // Create list view
        val listView = ListView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            dividerHeight = 1
        }
        dialogView.addView(listView)

        // Create adapter with app names
        val appNames = allApps.map { app -> pm.getApplicationLabel(app).toString() }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, appNames.toMutableList())
        listView.adapter = adapter

        // Create dialog
        val dialog = AlertDialog.Builder(this)
            .setTitle("📱 Select App to Capture")
            .setView(dialogView)
            .setNegativeButton("Cancel") { d, _ ->
                d.dismiss()
                finish()
            }
            .setMessage("Total apps: ${allApps.size}")
            .create()

        // Handle search with real-time filtering
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s.toString().lowercase().trim()
                if (query.isEmpty()) {
                    adapter.clear()
                    adapter.addAll(appNames)
                } else {
                    val filtered = allApps.filter { app ->
                        pm.getApplicationLabel(app).toString().lowercase().contains(query)
                    }
                    val filteredNames = filtered.map { app -> pm.getApplicationLabel(app).toString() }
                    adapter.clear()
                    adapter.addAll(filteredNames)
                }
                adapter.notifyDataSetChanged()
            }
        })

        // Handle list item click
        listView.setOnItemClickListener { _, _, position, _ ->
            val query = searchBox.text.toString().lowercase().trim()
            val filtered = if (query.isEmpty()) {
                allApps
            } else {
                allApps.filter { app ->
                    pm.getApplicationLabel(app).toString().lowercase().contains(query)
                }
            }

            if (position < filtered.size) {
                val selectedApp = filtered[position]
                val appName = pm.getApplicationLabel(selectedApp).toString()
                Toast.makeText(
                    this,
                    "📸 Capturing: $appName",
                    Toast.LENGTH_SHORT
                ).show()
                startCaptureService(selectedApp.packageName)
                dialog.dismiss()
            }
        }

        dialog.show()

        // Auto-focus search box
        searchBox.requestFocus()
    }

    private fun startCaptureService(targetPackage: String?) {
        // Save last selected app
        if (targetPackage != null) {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("last_selected_app", targetPackage)
                .apply()

            val appName = getAppName(targetPackage)
            Toast.makeText(
                this,
                "📸 Starting capture for: $appName\n💡 Make sure to open the app!",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                this,
                "📸 Starting entire screen capture",
                Toast.LENGTH_SHORT
            ).show()
        }

        val svc = Intent(this, CaptureService::class.java)
        svc.putExtra("resultCode", RESULT_OK)
        svc.putExtra("data", projectionData)
        if (targetPackage != null) {
            svc.putExtra("targetPackage", targetPackage)
        }
        startForegroundService(svc)
        finish()
    }
}
