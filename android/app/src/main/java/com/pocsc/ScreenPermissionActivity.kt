package com.pocsc

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.ArrayAdapter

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
        val options = arrayOf("Entire Screen", "Select Specific App")
        
        AlertDialog.Builder(this)
            .setTitle("Screen Capture Mode")
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> {
                        // Entire screen - no specific app
                        startCaptureService(null)
                    }
                    1 -> {
                        // Show app picker
                        showAppPicker()
                    }
                }
                dialog.dismiss()
            }
            .setOnCancelListener {
                finish()
            }
            .show()
    }
    
    private fun showAppPicker() {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { app ->
                // Filter to only show launchable apps
                pm.getLaunchIntentForPackage(app.packageName) != null
            }
            .sortedBy { app -> pm.getApplicationLabel(app).toString() }
        
        val appNames = apps.map { app -> pm.getApplicationLabel(app).toString() }.toTypedArray()
        
        AlertDialog.Builder(this)
            .setTitle("Select App to Capture")
            .setItems(appNames) { dialog, which ->
                val selectedApp = apps[which]
                startCaptureService(selectedApp.packageName)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
                finish()
            }
            .show()
    }
    
    private fun startCaptureService(targetPackage: String?) {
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


