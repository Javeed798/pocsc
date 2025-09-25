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
        val imageView = ImageView(this)
        imageView.setImageDrawable(ContextCompat.getDrawable(this, R.mipmap.ic_launcher_round))
        try {
            imageView.background = ContextCompat.getDrawable(this, R.drawable.rn_edit_text_material)
        } catch (_: Exception) {
            // fallback background if resource not found
            imageView.setBackgroundColor(0x55000000)
        }
        // Tap is handled in DragTouchListener (opens menu). No direct click action here.
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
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
        imageView.setOnTouchListener(DragTouchListener())
        windowManager?.addView(imageView, params)
        bubbleView = imageView
    }

    private fun removeOverlayBubble() {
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
                    // Toggle menu on tap
                    if (Math.abs(event.rawX - initialTouchX) < 10 && Math.abs(event.rawY - initialTouchY) < 10) {
                        showMenu()
                    }
                    return true
                }
            }
            return false
        }
    }

    private fun showMenu() {
        val context = this
        val layout = LinearLayout(context)
        layout.orientation = LinearLayout.HORIZONTAL

        val sp = getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE)
        val isCapRunning = try { sp.getBoolean("capture_running", false) } catch (_: Exception) { false }
        val isOverlayRunning = true // we're inside the overlay; treat as running

        val overlayToggle = ImageView(context).apply {
            setImageDrawable(ContextCompat.getDrawable(context, if (isOverlayRunning) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play))
        }
        val captureToggle = ImageView(context).apply {
            setImageDrawable(ContextCompat.getDrawable(context, if (isCapRunning) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play))
        }
        val closeAll = ImageView(context).apply {
            setImageDrawable(ContextCompat.getDrawable(context, android.R.drawable.ic_menu_close_clear_cancel))
        }

        val padding = 16
        listOf(overlayToggle, captureToggle, closeAll).forEach { it.setPadding(padding, padding, padding, padding); layout.addView(it) }

        overlayToggle.setOnClickListener {
            // If overlay running -> stop; else -> start
            if (isOverlayRunning) {
                try { stopService(Intent(context, CaptureService::class.java)) } catch (_: Exception) {}
                stopSelf()
            } else {
                try { startService(Intent(context, OverlayService::class.java)) } catch (e: Exception) {
                    Toast.makeText(context, "Overlay start failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            menuPopup?.dismiss()
        }

        captureToggle.setOnClickListener {
            val runningNow = try { getSharedPreferences("pocsc_prefs", Context.MODE_PRIVATE).getBoolean("capture_running", false) } catch (_: Exception) { false }
            if (runningNow) {
                stopService(Intent(context, CaptureService::class.java))
                Toast.makeText(context, "Capture stopped", Toast.LENGTH_SHORT).show()
            } else {
                // Dismiss menu and open permission prompt with a slight delay to avoid overlay interference
                menuPopup?.dismiss()
                val intent = Intent(context, ScreenPermissionActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                try {
                    android.os.Handler(mainLooper).postDelayed({
                        try { startActivity(intent) } catch (e: Exception) {
                            Toast.makeText(context, "Permission request failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }, 100)
                } catch (e: Exception) {
                    Toast.makeText(context, "Permission request failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            if (runningNow) { menuPopup?.dismiss() }
        }

        closeAll.setOnClickListener {
            try { stopService(Intent(context, CaptureService::class.java)) } catch (_: Exception) {}
            stopSelf()
            menuPopup?.dismiss()
        }

        menuPopup?.dismiss()
        menuPopup = PopupWindow(layout, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, true)
        menuPopup?.showAtLocation(bubbleView, Gravity.TOP or Gravity.START, params?.x ?: 0, params?.y ?: 0)
    }
}


