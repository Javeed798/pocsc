package com.pocsc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import android.app.Activity
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import android.graphics.Color
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import android.util.Log
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.os.PowerManager
import android.os.PowerManager.WakeLock

enum class CaptureMode {
    ENTIRE_SCREEN,
    APP_SPECIFIC
}

class CaptureService : Service() {
    private val TAG = "CaptureService"
    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var latestCapturePath: String? = null
            private set
    }
    private var mediaProjection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var worker: Handler? = null
    private var targetPackage: String? = null // null means capture entire screen
    private var lastSuccessfulCaptureTime: Long = 0L
    private var consecutiveFailedChecks: Int = 0
    private var lastAppSwitchTime: Long = 0L
    private var lastNoForegroundToastAtMs: Long = 0L
    private var wakeLock: WakeLock? = null
    private var consecutiveSameContentCount: Int = 0
    private var captureMode: CaptureMode = CaptureMode.ENTIRE_SCREEN
    private var lastToastAtMs: Long = 0L
    private var lastToastMsg: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val thread = HandlerThread("capture-worker").also { it.start() }
        worker = Handler(thread.looper)
        startForeground(101, buildNotification())

        // Ensure device does not sleep while capture service runs
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "pocsc:CaptureServiceWakeLock"
                )
                wakeLock?.acquire()
                showToast("Wake lock acquired")
            }
        } catch (_: Exception) {}
        isRunning = true
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("capture_running", true).apply()
        } catch (_: Exception) {}
        try {
            lastImageHash = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE).getLong("last_hash", 0L)
        } catch (_: Exception) { lastImageHash = 0L }
        showToast("Capture service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_OK) ?: Activity.RESULT_OK
        val data = intent?.getParcelableExtra<Intent>("data")
        val newTargetPackage = intent?.getStringExtra("targetPackage")

        // Reset tracking variables if target package changed
        if (newTargetPackage != targetPackage) {
            targetPackage = newTargetPackage
            captureMode = if (targetPackage != null) CaptureMode.APP_SPECIFIC else CaptureMode.ENTIRE_SCREEN
            consecutiveFailedChecks = 0
            lastSuccessfulCaptureTime = 0L
            lastAppSwitchTime = 0L
            Log.d(TAG, "Target package changed to: $targetPackage, capture mode: $captureMode")
        }

        if (targetPackage != null) {
            showToast("Capturing app: ${getAppName(targetPackage!!)}", isLong = true)
        } else {
            showToast("Capturing entire screen")
        }

        return try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            if (data != null) {
                mediaProjection = mpm.getMediaProjection(resultCode, data)
                setupCapture()
                START_STICKY
            } else {
                showToast("No projection data. Use bubble to grant permission.", isLong = true)
                START_NOT_STICKY
            }
        } catch (e: Exception) {
            showToast("Capture start error: ${e.message}", isLong = true)
            START_NOT_STICKY
        }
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

    private fun getForegroundPackage(): String? {
        try {
            // Tier 0: Use accessibility service if available for most accurate foreground info
            AutoRefreshAccessibilityService.instance?.let { svc ->
                if (AutoRefreshAccessibilityService.isEnabled) {
                    val pkg = svc.getBestActivePackageName()
                    if (!pkg.isNullOrEmpty()) {
                        Log.d(TAG, "Foreground from accessibility: $pkg")
                        return pkg
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val time = System.currentTimeMillis()

                // Method 1: Check usage stats for the most recently used app (within last 60 seconds)
                val stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_BEST,
                    time - 60000,  // Last 60 seconds
                    time
                )

                if (stats != null && stats.isNotEmpty()) {
                    // Find the app with the most recent timestamp
                    val sortedStats = stats.sortedByDescending { it.lastTimeUsed }
                    val recentApp = sortedStats.firstOrNull()
                    if (recentApp != null && (time - recentApp.lastTimeUsed) < 60000) {
                        Log.d(TAG, "Found foreground app from usage stats: ${recentApp.packageName} (last used ${time - recentApp.lastTimeUsed}ms ago)")
                        return recentApp.packageName
                    }
                }

                // Method 2: Check for MOVE_TO_FOREGROUND events in the last 30 seconds
                val usageEvents = usm.queryEvents(time - 30000, time)
                val event = UsageEvents.Event()
                var lastPackage: String? = null
                var lastEventTime = 0L

                while (usageEvents.hasNextEvent()) {
                    usageEvents.getNextEvent(event)
                    if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                        // Keep track of the most recent foreground event
                        if (event.timeStamp > lastEventTime) {
                            lastPackage = event.packageName
                            lastEventTime = event.timeStamp
                        }
                    }
                }

                // If we found a recent foreground event, use it
                if (lastPackage != null) {
                    Log.d(TAG, "Found foreground app from events: $lastPackage (${time - lastEventTime}ms ago)")
                    // Track app switch time for grace period logic
                    if (lastEventTime > lastAppSwitchTime) {
                        lastAppSwitchTime = lastEventTime
                    }
                    return lastPackage
                }

                // Method 3: Fallback to ActivityManager (deprecated but sometimes works)
                try {
                    val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                    val runningTasks = am.getRunningTasks(1)
                    if (runningTasks.isNotEmpty()) {
                        val topTask = runningTasks[0]
                        val packageName = topTask.topActivity?.packageName
                        Log.d(TAG, "Found foreground app from ActivityManager: $packageName")
                        return packageName
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "ActivityManager fallback failed: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting foreground package: ${e.message}")
        }
        return null
    }

    private fun shouldCaptureNow(): Boolean {
        if (targetPackage == null) {
            // Capture entire screen - always capture
            Log.d(TAG, "No target package set - capturing entire screen")
            return true
        }

        // Check if we have usage stats permission
        if (!hasUsageStatsPermission()) {
            Log.w(TAG, "Usage stats permission not granted - cannot detect foreground app")
            // Show toast to user (only once)
            if (consecutiveFailedChecks == 0) {
                showToast("Usage stats permission required for app-specific capture", isLong = true, minIntervalMs = 8000)
            }
            consecutiveFailedChecks++
            return false
        }

        // Check if target app is in foreground
        // Prefer accessibility service result if available to avoid false negatives when idle
        var foregroundApp = AutoRefreshAccessibilityService.instance?.getBestActivePackageName()
        if (foregroundApp.isNullOrEmpty()) {
            foregroundApp = getForegroundPackage()
        }
        val shouldCapture = foregroundApp == targetPackage
        val currentTime = System.currentTimeMillis()

        if (shouldCapture) {
            // Reset failed checks counter and update last successful capture time
            consecutiveFailedChecks = 0
            lastSuccessfulCaptureTime = currentTime
            Log.d(TAG, "✓ Target app IS in foreground - CAPTURING (Target: $targetPackage)")
            return true
        } else {
            consecutiveFailedChecks++
            // Small sticky window: allow capture for up to 10s after last time target was seen
            // This helps with minor detection hiccups
            val sinceLastOk = currentTime - lastSuccessfulCaptureTime
            val allowSticky = lastSuccessfulCaptureTime > 0 && sinceLastOk <= 10000
            Log.d(TAG, "✗ Target app NOT in foreground - ${if (allowSticky) "STICKY ALLOW" else "SKIP"} (Current: $foregroundApp, Target: $targetPackage, sinceLastOk=${sinceLastOk}ms)")
            return allowSticky
        }
    }

    private fun notifyIfTargetNotOpen(now: Long) {
        try {
            // Only show notification if capture service is actually running
            if (!isRunning) return
            if (targetPackage == null) return

            val fg = getForegroundPackage()
            if (fg != targetPackage) {
                if (now - lastNoForegroundToastAtMs >= 5000L) {
                    lastNoForegroundToastAtMs = now
                    val appName = try { getAppName(targetPackage!!) } catch (_: Exception) { targetPackage!! }
                    showToast("Please open $appName to start capture", minIntervalMs = 5000)
                }
            }
        } catch (_: Exception) {}
    }

    private fun hasUsageStatsPermission(): Boolean {
        return try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    packageName
                )
            }
            mode == android.app.AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            Log.e(TAG, "Error checking usage stats permission: ${e.message}")
            false
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
            showToast("Wake lock released")
        } catch (_: Exception) {}
        isRunning = false
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("capture_running", false).apply()
        } catch (_: Exception) {}
        showToast("Capture service stopped")
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "capture_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(channelId, "Screen Capture", NotificationManager.IMPORTANCE_LOW))
        }
        val text = if (targetPackage != null) {
            "Capturing ${getAppName(targetPackage!!)} (5-10s interval)"
        } else {
            "Capturing entire screen (5-10s interval)"
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Capture running")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .build()
    }

    private fun setupCapture() {
        val dm = resources.displayMetrics
        // Create reader and attach listener BEFORE creating virtual display for reliability
        imageReader = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2)
        try { imageReader?.setOnImageAvailableListener(onImageAvailableListener, worker) } catch (_: Exception) {}
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "capture",
            dm.widthPixels,
            dm.heightPixels,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            worker
        )
        // Start fallback polling to ensure we capture at least once every 10s even if listener misses
        startPollingFallback()
    }

    private var lastSavedAtMs: Long = 0L
    private var lastImageHash: Long = 0L
    private var lastExtractedText: String = ""
    private var currentInterval: Long = 10000L // Start with 10 seconds

    private val onImageAvailableListener = ImageReader.OnImageAvailableListener { reader ->
        try {
            val now = System.currentTimeMillis()

            // Check if enough time has passed based on current interval
            if (now - lastSavedAtMs < currentInterval) {
                reader.acquireLatestImage()?.close()
                return@OnImageAvailableListener
            }

            // Check if we should capture based on target app
            if (!shouldCaptureNow()) {
                notifyIfTargetNotOpen(now)
                reader.acquireLatestImage()?.close()
                return@OnImageAvailableListener
            }

            acquireLatestBitmap()?.let { bmp ->
                // IMMEDIATE TRIGGER: If this is the first capture and PhonePe is detected, navigate immediately
                if (lastImageHash == 0L && targetPackage == "com.phonepe.app") {
                    Log.d(TAG, "🔥 FIRST CAPTURE - PHONEPE DETECTED - TRIGGERING IMMEDIATE NAVIGATION!")
                    android.os.Handler(mainLooper).post {
                        Toast.makeText(this, "🔄 PHONEPE DETECTED - NAVIGATING TO HISTORY!", Toast.LENGTH_LONG).show()
                    }
                    AutoRefreshAccessibilityService.performRefreshGesture("com.phonepe.app")
                    bmp.recycle()
                    return@OnImageAvailableListener
                }

                // Compute hash and compare with previous BEFORE saving
                val hash = computeDHash(bmp)
                val textSame = isSameByText(bmp)
                val isContentSame = (lastImageHash != 0L && hammingDistance(hash, lastImageHash) <= 3) || textSame

                // Update last saved time regardless of whether we save or not
                lastSavedAtMs = now

                if (isContentSame) {
                    // SAME CONTENT DETECTED
                    bmp.recycle() // Don't save, just recycle
                    currentInterval = 5000L
                    consecutiveSameContentCount++

                    Log.d(TAG, "🔄 SAME CONTENT: Count = $consecutiveSameContentCount")
                    showToast("Same data detected ($consecutiveSameContentCount)", minIntervalMs = 3000)

                    // Check if this is the 3rd time (trigger auto-refresh)
                    if (consecutiveSameContentCount >= 3) {
                        Log.d(TAG, "🔥 3RD TIME SAME CONTENT - TRIGGERING AUTO-REFRESH!")
                        consecutiveSameContentCount = 0 // Reset counter immediately

                        showToast("Auto-refreshing to get latest data", isLong = true, minIntervalMs = 6000)

                        // Trigger auto-refresh for PhonePe
                        if (targetPackage == "com.phonepe.app") {
                            Log.d(TAG, "Triggering auto-refresh for PhonePe (app-specific mode)")
                            AutoRefreshAccessibilityService.performRefreshGesture("com.phonepe.app")
                        } else if (captureMode == CaptureMode.ENTIRE_SCREEN) {
                            val currentPackage = getForegroundPackage()
                            if (currentPackage == "com.phonepe.app") {
                                Log.d(TAG, "Triggering auto-refresh for PhonePe (entire screen mode)")
                                AutoRefreshAccessibilityService.performRefreshGesture("com.phonepe.app")
                            }
                        }
                    }
                } else {
                    // DIFFERENT CONTENT DETECTED
                    Log.d(TAG, "✨ DIFFERENT CONTENT DETECTED - Resetting counter and saving screenshot")
                    consecutiveSameContentCount = 0 // Reset counter to 0

                    // Save the screenshot
                    saveBitmapToCache(bmp)
                    bmp.recycle()

                    // Update hash to new content
                    lastImageHash = hash
                    currentInterval = 10000L

                    showToast("Screenshot captured")

                    extractTextAsync()
                    try {
                        getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                            .edit().putLong("last_hash", lastImageHash).apply()
                    } catch (_: Exception) {}
                }
            }
        } catch (e: Exception) {
            showToast("Capture error: ${e.message}", minIntervalMs = 4000)
        }
    }

    private fun startPollingFallback() {
        worker?.post(object : Runnable {
            override fun run() {
                try {
                    val now = System.currentTimeMillis()
                    val timeSinceLastSave = now - lastSavedAtMs

                    // Check if enough time has passed based on current interval
                    if (timeSinceLastSave >= currentInterval) {
                        Log.d(TAG, "Polling: Time to capture (${timeSinceLastSave}ms >= ${currentInterval}ms)")
                        // Check if we should capture based on target app
                        if (shouldCaptureNow()) {
                            acquireLatestBitmap()?.let { bmp ->
                                // Compute hash and compare with previous BEFORE saving
                                val hash = computeDHash(bmp)
                                val textSame = isSameByText(bmp)
                                val isContentSame = (lastImageHash != 0L && hammingDistance(hash, lastImageHash) <= 3) || textSame

                                // Update last saved time regardless of whether we save or not
                                lastSavedAtMs = now

                                if (isContentSame) {
                                    // SAME CONTENT DETECTED
                                    bmp.recycle() // Don't save, just recycle
                                    currentInterval = 5000L
                                    consecutiveSameContentCount++

                                    Log.d(TAG, "🔄 Polling: SAME CONTENT: Count = $consecutiveSameContentCount")
                                    showToast("Same data detected ($consecutiveSameContentCount)", minIntervalMs = 3000)

                                    // Check if this is the 3rd time or more
                                    if (consecutiveSameContentCount >= 3) {
                                        Log.d(TAG, "🔥 Polling: 3RD TIME SAME CONTENT - TRIGGERING AUTO-REFRESH!")
                                        consecutiveSameContentCount = 0 // Reset counter immediately

                                        showToast("Auto-refreshing to get latest data", isLong = true, minIntervalMs = 6000)

                                        // Trigger auto-refresh
                                        if (targetPackage == "com.phonepe.app") {
                                            Log.d(TAG, "Polling: Triggering auto-refresh for PhonePe (app-specific mode)")
                                            AutoRefreshAccessibilityService.performRefreshGesture("com.phonepe.app")
                                        } else if (captureMode == CaptureMode.ENTIRE_SCREEN) {
                                            val currentPackage = getForegroundPackage()
                                            if (currentPackage == "com.phonepe.app") {
                                                Log.d(TAG, "Polling: Triggering auto-refresh for PhonePe (entire screen mode)")
                                                AutoRefreshAccessibilityService.performRefreshGesture("com.phonepe.app")
                                            }
                                        }
                                    }
                                } else {
                                    // DIFFERENT CONTENT DETECTED
                                    Log.d(TAG, "✨ Polling: DIFFERENT CONTENT DETECTED - Resetting counter and saving screenshot")
                                    consecutiveSameContentCount = 0 // Reset counter to 0

                                    // Save the screenshot
                                    saveBitmapToCache(bmp)
                                    bmp.recycle()

                                    // Update hash to new content
                                    lastImageHash = hash
                                    currentInterval = 10000L

                                    showToast("Screenshot captured")

                                    extractTextAsync()
                                    try {
                                        getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                                            .edit().putLong("last_hash", lastImageHash).apply()
                                    } catch (_: Exception) {}
                                }
                            }
                        } else {
                            // Not allowed to capture now; notify user to open target app occasionally
                            notifyIfTargetNotOpen(now)
                        }
                    } else {
                        // Drain any stale frame to keep buffer fresh
                        imageReader?.acquireLatestImage()?.close()
                    }
                } catch (_: Exception) {}
                worker?.postDelayed(this, 1000)
            }
        })
    }

    private fun computePerceptualHash(source: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(source, 8, 8, true)
        val gray = IntArray(64)
        var sum = 0L
        var idx = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val c = scaled.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val luma = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                gray[idx++] = luma
                sum += luma
            }
        }
        scaled.recycle()
        val avg = (sum / 64).toInt()
        var hash = 0L
        for (i in 0 until 64) {
            hash = (hash shl 1) or if (gray[i] >= avg) 1L else 0L
        }
        return hash
    }

    private fun computeDHash(source: Bitmap): Long {
        // Difference hash: scale to 9x8 grayscale, compare adjacent pixels horizontally
        val scaled = Bitmap.createScaledBitmap(source, 9, 8, true)
        var hash = 0L
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val c1 = scaled.getPixel(x, y)
                val c2 = scaled.getPixel(x + 1, y)
                val l1 = (0.299 * Color.red(c1) + 0.587 * Color.green(c1) + 0.114 * Color.blue(c1)).toInt()
                val l2 = (0.299 * Color.red(c2) + 0.587 * Color.green(c2) + 0.114 * Color.blue(c2)).toInt()
                hash = (hash shl 1) or if (l1 > l2) 1L else 0L
            }
        }
        scaled.recycle()
        return hash
    }

    private fun hammingDistance(a: Long, b: Long): Int {
        var x = a xor b
        var count = 0
        while (x != 0L) {
            x = x and (x - 1)
            count++
        }
        return count
    }

    private fun getStatusBarHeight(): Int {
        var result = 0
        try {
            val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId > 0) {
                result = resources.getDimensionPixelSize(resourceId)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting status bar height: ${e.message}")
        }
        // Fallback to common status bar height if we couldn't get it
        if (result == 0) {
            result = (24 * resources.displayMetrics.density).toInt()
        }
        return result
    }

    private fun acquireLatestBitmap(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        image.use { img ->
            val plane = img.planes[0]
            val buffer: ByteBuffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val fullBmp = Bitmap.createBitmap(img.wid   th + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
            fullBmp.copyPixelsFromBuffer(buffer)
            val cleanBmp = Bitmap.createBitmap(fullBmp, 0, 0, img.width, img.height)

            // Crop out the status bar
            val statusBarHeight = getStatusBarHeight()
            if (statusBarHeight > 0 && statusBarHeight < cleanBmp.height) {
                val croppedBmp = Bitmap.createBitmap(
                    cleanBmp,
                    0,
                    statusBarHeight,
                    cleanBmp.width,
                    cleanBmp.height - statusBarHeight
                )
                cleanBmp.recycle()
                return croppedBmp
            }
            return cleanBmp
        }
    }

    // requestSingleCapture no longer needed with continuous listener

    private fun saveBitmapToCache(bitmap: Bitmap) {
        try {
            val file = java.io.File(cacheDir, "latest_capture.png")
            java.io.FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            latestCapturePath = file.absolutePath
            // Ensure toast runs on main thread
            showToast("Screenshot captured")
            try {
                val intent = Intent("com.pocsc.CAPTURE_UPDATED")
                intent.putExtra("path", latestCapturePath)
                sendBroadcast(intent)
            } catch (_: Exception) {}
        } catch (_: Exception) {
        }
    }

    private fun showToast(
        message: String,
        minIntervalMs: Long = 2000,
        isLong: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (message == lastToastMsg && (now - lastToastAtMs) < minIntervalMs) {
            return
        }
        lastToastMsg = message
        lastToastAtMs = now
        android.os.Handler(mainLooper).post {
            try {
                Toast.makeText(this, message, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }

    private fun extractTextAsync() {
        val path = latestCapturePath ?: return
        val file = java.io.File(path)
        if (!file.exists()) return
        try {
            val bitmap = android.graphics.BitmapFactory.decodeFile(path)
            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    lastExtractedText = result.text.trim()
                    Log.d(TAG, "OCR saved text: " + lastExtractedText)
                    try {
                        getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                            .edit().putString("last_text", lastExtractedText).apply()
                    } catch (_: Exception) {}
                }
                .addOnFailureListener { _ -> }
        } catch (_: Exception) {}
    }

    private fun isSameByText(bitmap: Bitmap): Boolean {
        // Synchronous-ish text compare using latch; fallback to lastExtractedText if OCR fails quickly
        var extracted = ""
        val latch = CountDownLatch(1)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    extracted = result.text.trim()
                    latch.countDown()
                }
                .addOnFailureListener { _ -> latch.countDown() }
        } catch (_: Exception) {
            return false
        }
        try { latch.await(600, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Exception) {}
        if (extracted.isEmpty()) return false
        val previous = try { getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE).getString("last_text", lastExtractedText) ?: lastExtractedText } catch (_: Exception) { lastExtractedText }
        val same = extracted == previous
        Log.d(TAG, "OCR compare: extracted=['" + extracted + "'] previous=['" + previous + "'] same=" + same)
        return same
    }
}