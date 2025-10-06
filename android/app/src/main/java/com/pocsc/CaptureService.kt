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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val thread = HandlerThread("capture-worker").also { it.start() }
        worker = Handler(thread.looper)
        startForeground(101, buildNotification())
        isRunning = true
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("capture_running", true).apply()
        } catch (_: Exception) {}
        try {
            lastImageHash = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE).getLong("last_hash", 0L)
        } catch (_: Exception) { lastImageHash = 0L }
        Toast.makeText(this, "Capture service started", Toast.LENGTH_SHORT).show()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_OK) ?: Activity.RESULT_OK
        val data = intent?.getParcelableExtra<Intent>("data")
        targetPackage = intent?.getStringExtra("targetPackage")
        
        if (targetPackage != null) {
            Toast.makeText(this, "Capturing app: ${getAppName(targetPackage!!)}", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Capturing entire screen", Toast.LENGTH_SHORT).show()
        }
        
        return try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            if (data != null) {
                mediaProjection = mpm.getMediaProjection(resultCode, data)
                setupCapture()
                START_STICKY
            } else {
                Toast.makeText(this, "No projection data. Use bubble to grant permission.", Toast.LENGTH_LONG).show()
                START_NOT_STICKY
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Capture start error: ${e.message}", Toast.LENGTH_LONG).show()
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val time = System.currentTimeMillis()
                val usageEvents = usm.queryEvents(time - 1000, time)
                val event = UsageEvents.Event()
                var lastPackage: String? = null
                while (usageEvents.hasNextEvent()) {
                    usageEvents.getNextEvent(event)
                    if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                        lastPackage = event.packageName
                    }
                }
                return lastPackage
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting foreground package: ${e.message}")
        }
        return null
    }
    
    private fun shouldCaptureNow(): Boolean {
        if (targetPackage == null) {
            // Capture entire screen - always capture
            return true
        }
        
        // Check if target app is in foreground
        val foregroundApp = getForegroundPackage()
        val shouldCapture = foregroundApp == targetPackage
        
        if (!shouldCapture) {
            Log.d(TAG, "Target app not in foreground. Current: $foregroundApp, Target: $targetPackage")
        }
        
        return shouldCapture
    }

    override fun onDestroy() {
        super.onDestroy()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        isRunning = false
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("capture_running", false).apply()
        } catch (_: Exception) {}
        Toast.makeText(this, "Capture service stopped", Toast.LENGTH_SHORT).show()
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
                reader.acquireLatestImage()?.close()
                return@OnImageAvailableListener
            }
            
            acquireLatestBitmap()?.let { bmp ->
                val hash = computeDHash(bmp)
                val textSame = isSameByText(bmp)
                if (hammingDistance(hash, lastImageHash) <= 3 || textSame) {
                    android.os.Handler(mainLooper).post {
                        Toast.makeText(this, "Same data/image - waiting 5s", Toast.LENGTH_SHORT).show()
                    }
                    lastSavedAtMs = now
                    currentInterval = 5000L // 5 seconds for same screenshot
                    bmp.recycle()
                } else {
                    saveBitmapToCache(bmp)
                    bmp.recycle()
                    lastSavedAtMs = now
                    lastImageHash = hash
                    currentInterval = 10000L // 10 seconds for different screenshot
                    extractTextAsync()
                    try {
                        getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                            .edit().putLong("last_hash", lastImageHash).apply()
                    } catch (_: Exception) {}
                }
            }
        } catch (e: Exception) {
            android.os.Handler(mainLooper).post {
                Toast.makeText(this, "Capture error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startPollingFallback() {
        worker?.post(object : Runnable {
            override fun run() {
                try {
                    val now = System.currentTimeMillis()
                    
                    // Check if enough time has passed based on current interval
                    if (now - lastSavedAtMs >= currentInterval) {
                        // Check if we should capture based on target app
                        if (shouldCaptureNow()) {
                            acquireLatestBitmap()?.let { bmp ->
                                val hash = computeDHash(bmp)
                                val textSame = isSameByText(bmp)
                                if (hammingDistance(hash, lastImageHash) <= 3 || textSame) {
                                    android.os.Handler(mainLooper).post {
                                        Toast.makeText(this@CaptureService, "Same data/image - waiting 5s", Toast.LENGTH_SHORT).show()
                                    }
                                    lastSavedAtMs = now
                                    currentInterval = 5000L // 5 seconds for same screenshot
                                    bmp.recycle()
                                } else {
                                    saveBitmapToCache(bmp)
                                    bmp.recycle()
                                    lastSavedAtMs = now
                                    lastImageHash = hash
                                    currentInterval = 10000L // 10 seconds for different screenshot
                                    extractTextAsync()
                                    try {
                                        getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                                            .edit().putLong("last_hash", lastImageHash).apply()
                                    } catch (_: Exception) {}
                                }
                            }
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

    private fun acquireLatestBitmap(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        image.use { img ->
            val plane = img.planes[0]
            val buffer: ByteBuffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val bmp = Bitmap.createBitmap(img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buffer)
            return Bitmap.createBitmap(bmp, 0, 0, img.width, img.height)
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
            android.os.Handler(mainLooper).post {
                Toast.makeText(this, "Screenshot captured", Toast.LENGTH_SHORT).show()
                try {
                    val intent = Intent("com.pocsc.CAPTURE_UPDATED")
                    intent.putExtra("path", latestCapturePath)
                    sendBroadcast(intent)
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {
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