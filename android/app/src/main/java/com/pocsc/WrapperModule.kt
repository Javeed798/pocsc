package com.pocsc

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import android.widget.Toast
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.modules.core.DeviceEventManagerModule
import android.os.PowerManager
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager.WakeLock

class WrapperModule(private val ctx: ReactApplicationContext) : ReactContextBaseJavaModule(ctx) {
    override fun getName(): String = "Wrapper"
    
    private var wakeLock: WakeLock? = null

    @ReactMethod
    fun hasOverlayPermission(promise: Promise) {
        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(ctx) else true
        promise.resolve(granted)
    }

    @ReactMethod
    fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }
    }

    @ReactMethod
    fun startOverlay() {
        Toast.makeText(ctx, "Starting overlay...", Toast.LENGTH_SHORT).show()
        try {
            ctx.startService(Intent(ctx, OverlayService::class.java))
        } catch (e: Exception) {
            Toast.makeText(ctx, "Overlay start failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun stopOverlay() {
        try {
            ctx.stopService(Intent(ctx, OverlayService::class.java))
            Toast.makeText(ctx, "Overlay stop requested", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Overlay stop failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun isOverlayRunning(promise: Promise) {
        try {
            val sp = ctx.getSharedPreferences("pocsc_prefs", android.content.Context.MODE_PRIVATE)
            promise.resolve(sp.getBoolean("overlay_running", false) || OverlayService.isRunning)
        } catch (_: Exception) {
            promise.resolve(OverlayService.isRunning)
        }
    }

    @ReactMethod
    fun isCaptureRunning(promise: Promise) {
        try {
            val sp = ctx.getSharedPreferences("pocsc_prefs", android.content.Context.MODE_PRIVATE)
            promise.resolve(sp.getBoolean("capture_running", false) || CaptureService.isRunning)
        } catch (_: Exception) {
            promise.resolve(CaptureService.isRunning)
        }
    }

    @ReactMethod
    fun startCapture() {
        // Launch permission activity to obtain MediaProjection data
        val intent = Intent(ctx, ScreenPermissionActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    @ReactMethod
    fun stopCapture() {
        try { ctx.stopService(Intent(ctx, CaptureService::class.java)) } catch (_: Exception) {}
    }

    @ReactMethod
    fun getLatestCapturePath(promise: Promise) {
        promise.resolve(CaptureService.latestCapturePath)
    }

    @ReactMethod
    fun getLastExtractedText(promise: Promise) {
        try {
            val txt = ctx.getSharedPreferences("pocsc_prefs", android.content.Context.MODE_PRIVATE)
                .getString("last_text", "") ?: ""
            promise.resolve(txt)
        } catch (e: Exception) {
            promise.resolve("")
        }
    }

    @ReactMethod
    fun enableWakeLock() {
        try {
            if (wakeLock == null) {
                val powerManager = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK or PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "pocsc:ScreenCaptureWakeLock"
                )
                wakeLock?.acquire()
                Toast.makeText(ctx, "Wake lock enabled - device won't sleep", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(ctx, "Wake lock error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @ReactMethod
    fun disableWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
                wakeLock = null
                Toast.makeText(ctx, "Wake lock disabled", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(ctx, "Wake lock release error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @ReactMethod
    fun blockNotifications(block: Boolean) {
        try {
            val notificationManager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (block) {
                    // Set DND mode - this requires special permission
                    if (notificationManager.isNotificationPolicyAccessGranted) {
                        notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
                        Toast.makeText(ctx, "Notifications blocked", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, "Need DND permission to block notifications", Toast.LENGTH_LONG).show()
                        // Request DND permission
                        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(intent)
                    }
                } else {
                    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    Toast.makeText(ctx, "Notifications unblocked", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(ctx, "Notification block error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun initialize() {
        super.initialize()
        // Bridge Android broadcast to RN DeviceEvent on capture updates
        val filter = android.content.IntentFilter("com.pocsc.CAPTURE_UPDATED")
        ctx.registerReceiver(object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                val path = intent?.getStringExtra("path") ?: return
                try {
                    ctx.getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
                        .emit("CAPTURE_UPDATED", path)
                } catch (_: Exception) {}
            }
        }, filter)
    }
}


