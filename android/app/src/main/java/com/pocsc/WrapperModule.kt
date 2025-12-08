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
import android.app.AppOpsManager
import android.os.Process
import android.provider.Settings.Secure
import android.text.TextUtils
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityCompat
import android.app.Activity
import android.content.pm.PermissionInfo

class WrapperModule(private val ctx: ReactApplicationContext) : ReactContextBaseJavaModule(ctx) {
    override fun getName(): String = "Wrapper"
    
    private var wakeLock: WakeLock? = null

    @ReactMethod
    fun hasOverlayPermission(promise: Promise) {
        try {
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(ctx) else true
            android.util.Log.d("WrapperModule", "hasOverlayPermission called, result: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking overlay permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestOverlayPermission() {
        try {
            android.util.Log.d("WrapperModule", "requestOverlayPermission called")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) {
                android.util.Log.d("WrapperModule", "Opening overlay permission settings")
                // Show a helpful dialog before opening settings
                Toast.makeText(ctx, "📱 Please enable 'Display over other apps' permission for this app", Toast.LENGTH_LONG).show()
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } else {
                android.util.Log.d("WrapperModule", "Overlay permission already granted or not needed")
                Toast.makeText(ctx, "✅ Overlay permission already granted", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error requesting overlay permission: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to open overlay settings: ${e.message}", Toast.LENGTH_LONG).show()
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
        // Avoid re-prompting if capture is already running
        try {
            if (CaptureService.isRunning) {
                Toast.makeText(ctx, "Screen capture already running", Toast.LENGTH_SHORT).show()
                return
            }
            val sp = ctx.getSharedPreferences("pocsc_prefs", android.content.Context.MODE_PRIVATE)
            val running = sp.getBoolean("capture_running", false)
            if (running) {
                Toast.makeText(ctx, "Screen capture already running", Toast.LENGTH_SHORT).show()
                return
            }
        } catch (_: Exception) {}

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
    fun hasUsageStatsPermission(promise: Promise) {
        try {
            val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            }
            val granted = mode == AppOpsManager.MODE_ALLOWED
            android.util.Log.d("WrapperModule", "hasUsageStatsPermission: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking usage stats permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestUsageStatsPermission() {
        try {
            android.util.Log.d("WrapperModule", "Opening usage stats settings")
            // Show helpful guidance before opening settings
            Toast.makeText(ctx, "📊 Please enable 'Usage access' for this app in settings", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error opening usage stats settings: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to open usage stats settings: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun hasDndPermission(promise: Promise) {
        try {
            val notificationManager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                notificationManager.isNotificationPolicyAccessGranted
            } else {
                true
            }
            android.util.Log.d("WrapperModule", "hasDndPermission: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking DND permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestDndPermission() {
        try {
            android.util.Log.d("WrapperModule", "Opening DND settings")
            // Show helpful guidance before opening settings
            Toast.makeText(ctx, "🔕 Please enable 'Do Not Disturb access' for this app", Toast.LENGTH_LONG).show()
            // Use notification policy access settings as primary for widest compatibility
            val primary = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(primary)
            } catch (inner: Exception) {
                // Fallbacks
                val fallbackIntents = listOf(
                    Intent(Settings.ACTION_SOUND_SETTINGS),
                    Intent(Settings.ACTION_SETTINGS)
                )
                var launched = false
                for (i in fallbackIntents) {
                    try {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(i)
                        launched = true
                        break
                    } catch (_: Exception) {}
                }
                if (!launched) throw inner
            }
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error opening DND settings: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to open DND settings: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun hasAccessibilityPermission(promise: Promise) {
        try {
            val enabled = isAccessibilityServiceEnabled()
            android.util.Log.d("WrapperModule", "hasAccessibilityPermission: $enabled")
            promise.resolve(enabled)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking accessibility permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestAccessibilityPermission() {
        try {
            android.util.Log.d("WrapperModule", "Opening accessibility settings")
            // Show helpful guidance before opening settings
            Toast.makeText(ctx, "♿ Please enable 'Auto Refresh Service' in Accessibility settings", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error opening accessibility settings: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to open accessibility settings: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponentName = "${ctx.packageName}/${AutoRefreshAccessibilityService::class.java.canonicalName}"
        val enabledServicesSetting = Secure.getString(
            ctx.contentResolver,
            Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        
        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabledServicesSetting)
        
        while (colonSplitter.hasNext()) {
            val componentName = colonSplitter.next()
            if (componentName.equals(expectedComponentName, ignoreCase = true)) {
                return true
            }
        }
        return false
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
                        Toast.makeText(ctx, "DND permission not granted", Toast.LENGTH_SHORT).show()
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

    // New methods for in-app permission handling
    @ReactMethod
    fun hasNotificationPermission(promise: Promise) {
        try {
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true // Notification permission not required for older versions
            }
            android.util.Log.d("WrapperModule", "hasNotificationPermission: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking notification permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestNotificationPermission() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val activity = ctx.currentActivity
                if (activity != null) {
                    ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        1001
                    )
                    Toast.makeText(ctx, "🔔 Please allow notification permission", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, "❌ Cannot request permission: Activity not available", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(ctx, "✅ Notification permission not required for this Android version", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error requesting notification permission: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to request notification permission: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun hasCameraPermission(promise: Promise) {
        try {
            val granted = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            android.util.Log.d("WrapperModule", "hasCameraPermission: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking camera permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestCameraPermission() {
        try {
            val activity = ctx.currentActivity
            if (activity != null) {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(android.Manifest.permission.CAMERA),
                    1002
                )
                Toast.makeText(ctx, "📷 Please allow camera permission", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx, "❌ Cannot request permission: Activity not available", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error requesting camera permission: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to request camera permission: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @ReactMethod
    fun hasStoragePermission(promise: Promise) {
        try {
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // For Android 13+, check for media permissions
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            } else {
                // For older versions, check for external storage permission
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            }
            android.util.Log.d("WrapperModule", "hasStoragePermission: $granted")
            promise.resolve(granted)
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error checking storage permission: ${e.message}")
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun requestStoragePermission() {
        try {
            val activity = ctx.currentActivity
            if (activity != null) {
                val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    arrayOf(
                        android.Manifest.permission.READ_MEDIA_IMAGES,
                        android.Manifest.permission.READ_MEDIA_VIDEO
                    )
                } else {
                    arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                
                ActivityCompat.requestPermissions(activity, permissions, 1003)
                Toast.makeText(ctx, "📁 Please allow storage permission", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx, "❌ Cannot request permission: Activity not available", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            android.util.Log.e("WrapperModule", "Error requesting storage permission: ${e.message}")
            Toast.makeText(ctx, "❌ Failed to request storage permission: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // Auto-permission flow - no monitoring needed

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


