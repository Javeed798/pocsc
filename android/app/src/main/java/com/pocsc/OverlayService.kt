package com.pocsc

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.core.content.ContextCompat.startForegroundService
import android.content.Context

class OverlayService : Service() {
    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
    }
    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var menuPopup: PopupWindow? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        try { addOverlayBubble() } catch (e: Exception) {
            Toast.makeText(this, "Failed to add overlay: ${e.message}", Toast.LENGTH_LONG).show()
        }
        isRunning = true
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("overlay_running", true).apply()
        } catch (_: Exception) {}
        Toast.makeText(this, "Overlay started", Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        removeOverlayBubble()
        isRunning = false
        try {
            getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
                .edit().putBoolean("overlay_running", false).apply()
        } catch (_: Exception) {}
        Toast.makeText(this, "Overlay stopped", Toast.LENGTH_SHORT).show()
    }

    private fun addOverlayBubble() {
        if (bubbleView != null) return

        // Create a container layout for the button
        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        container.gravity = Gravity.CENTER

        // Create the circular background
        val backgroundView = View(this)
        backgroundView.layoutParams = LinearLayout.LayoutParams(100, 100)

        // Create the text view
        val textView = TextView(this)
        textView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        textView.gravity = Gravity.CENTER
        textView.textSize = 12f
        textView.typeface = Typeface.DEFAULT_BOLD
        textView.setTextColor(android.graphics.Color.WHITE)
        textView.setShadowLayer(2f, 1f, 1f, android.graphics.Color.BLACK)

        // Add views to container
        container.addView(backgroundView)
        container.addView(textView)

        // Update button appearance based on capture state
        updateButtonAppearance(backgroundView, textView)

        // Tap is handled in DragTouchListener (toggles capture). No direct click action here.
        params = WindowManager.LayoutParams(
            100, // Fixed width for circular button
            100, // Fixed height for circular button
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params?.gravity = Gravity.TOP or Gravity.END
        params?.x = 24
        params?.y = 200
        container.setOnTouchListener(DragTouchListener())
        windowManager?.addView(container, params)
        bubbleView = container

        // Start periodic refresh to update button appearance
        startColorUpdateTimer()
    }

    private fun updateButtonAppearance(backgroundView: View, textView: TextView) {
        val sp = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
        val isCapRunning = try { sp.getBoolean("capture_running", false) } catch (_: Exception) { false }

        // Set color and text based on capture state: green for recording, red for stopped
        if (isCapRunning) {
            // Green circle for recording
            val drawable = android.graphics.drawable.GradientDrawable()
            drawable.shape = android.graphics.drawable.GradientDrawable.OVAL
            drawable.setColor(0xFF4CAF50.toInt()) // Green
            drawable.setStroke(4, 0xFF2E7D32.toInt()) // Dark green border
            backgroundView.background = drawable
            textView.text = "⏹"
            textView.textSize = 24f
            textView.contentDescription = "Recording - Tap to Stop"
        } else {
            // Red circle for stopped
            val drawable = android.graphics.drawable.GradientDrawable()
            drawable.shape = android.graphics.drawable.GradientDrawable.OVAL
            drawable.setColor(0xFFE53935.toInt()) // Red
            drawable.setStroke(4, 0xFFC62828.toInt()) // Dark red border
            backgroundView.background = drawable
            textView.text = "▶"
            textView.textSize = 24f
            textView.contentDescription = "Stopped - Tap to Start"
        }
    }

    private var colorUpdateHandler: android.os.Handler? = null
    private fun startColorUpdateTimer() {
        colorUpdateHandler = android.os.Handler(mainLooper)
        colorUpdateHandler?.post(object : Runnable {
            override fun run() {
                bubbleView?.let { container ->
                    if (container is LinearLayout && container.childCount >= 2) {
                        val backgroundView = container.getChildAt(0)
                        val textView = container.getChildAt(1) as? TextView
                        if (textView != null) {
                            updateButtonAppearance(backgroundView, textView)
                        }
                    }
                }
                colorUpdateHandler?.postDelayed(this, 500) // Update every 500ms
            }
        })
    }

    private fun removeOverlayBubble() {
        colorUpdateHandler?.removeCallbacksAndMessages(null)
        colorUpdateHandler = null
        bubbleView?.let { v ->
            try { windowManager?.removeView(v) } catch (_: Exception) {}
            bubbleView = null
        }
        menuPopup?.dismiss()
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    params?.let {
                        initialX = it.x
                        initialY = it.y
                    }
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    params?.let {
                        it.x = initialX + (initialTouchX - event.rawX).toInt() * -1
                        it.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager?.updateViewLayout(bubbleView, it)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    // Toggle capture on tap
                    if (Math.abs(event.rawX - initialTouchX) < 10 && Math.abs(event.rawY - initialTouchY) < 10) {
                        toggleCapture()
                    }
                    return true
                }
            }
            return false
        }
    }

    private fun toggleCapture() {
        val sp = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
        val runningNow = try { sp.getBoolean("capture_running", false) } catch (_: Exception) { false }

        if (runningNow) {
            // Stop capture
            stopService(Intent(this, CaptureService::class.java))
            Toast.makeText(this, "🛑 Capture stopped", Toast.LENGTH_SHORT).show()
        } else {
            // Start capture - open permission prompt
            val intent = Intent(this, ScreenPermissionActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            try {
                startActivity(intent)
                Toast.makeText(this, "📸 Select capture mode...", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "❌ Permission request failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        // Update button appearance immediately after a short delay
        bubbleView?.let { container ->
            if (container is LinearLayout && container.childCount >= 2) {
                android.os.Handler(mainLooper).postDelayed({
                    val backgroundView = container.getChildAt(0)
                    val textView = container.getChildAt(1) as? TextView
                    if (textView != null) {
                        updateButtonAppearance(backgroundView, textView)
                    }
                }, 300)
            }
        }
    }

}
