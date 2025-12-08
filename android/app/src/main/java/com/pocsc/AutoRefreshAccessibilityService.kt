package com.pocsc

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import android.content.Context
import android.graphics.Rect

class AutoRefreshAccessibilityService : AccessibilityService() {
    private val TAG = "AutoRefreshService"
    private var lastEventPackageName: String? = null
    private var lastEventTimestampMs: Long = 0L
    
    companion object {
        @Volatile
        var instance: AutoRefreshAccessibilityService? = null
        
        @Volatile
        var isEnabled: Boolean = false
        
        fun performRefreshGesture(packageName: String) {
            Log.d("AutoRefreshService", "performRefreshGesture called for: $packageName")
            instance?.let { service ->
                if (isEnabled) {
                    Log.d("AutoRefreshService", "Service is enabled, triggering navigation refresh")
                    service.performNavigationRefresh(packageName)
                } else {
                    Log.w("AutoRefreshService", "Service not enabled")
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(service, "❌ Auto-refresh service not enabled", Toast.LENGTH_LONG).show()
                    }
                }
            } ?: run {
                Log.w("AutoRefreshService", "Service instance not available")
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isEnabled = true
        Log.d(TAG, "Accessibility service connected")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "Auto-refresh accessibility enabled", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Track the latest package from accessibility events for foreground detection assistance
        try {
            if (event?.packageName != null) {
                lastEventPackageName = event.packageName?.toString()
                lastEventTimestampMs = System.currentTimeMillis()
            }
        } catch (_: Exception) {}
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        isEnabled = false
        Log.d(TAG, "Accessibility service destroyed")
    }

    // COMMENTED OUT: Old pull-to-refresh gesture method
    /*
    private fun triggerRefresh(packageName: String) {
        try {
            // Get screen dimensions
            val displayMetrics = resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels
            
            // Compute a startY just below the status bar to ensure pull-to-refresh is recognized
            var statusBarHeightPx = 0
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) {
                statusBarHeightPx = resources.getDimensionPixelSize(resId)
            }
            val dp30 = (30f * resources.displayMetrics.density)
            val startX = screenWidth / 2f
            val startY = (statusBarHeightPx + dp30).coerceAtLeast(15f) // Start well below status bar
            val endY = (startY + screenHeight * 0.9f).coerceAtMost(screenHeight - 20f) // EXTREMELY hard pull - 90% of screen!

            Log.d(TAG, "Starting EXTREME pull-to-refresh: startY=$startY, endY=$endY, distance=${endY - startY}px (${((endY - startY) / screenHeight * 100).toInt()}% of screen)")

            // Three-part gesture: hold, then VERY HARD pull, then hold at bottom
            val gestureBuilder = GestureDescription.Builder()

            // Hold stroke (press down without moving for ~300ms - even longer hold)
            val holdPath = Path().apply { moveTo(startX, startY); lineTo(startX, startY) }
            val holdStroke = GestureDescription.StrokeDescription(holdPath, 0, 300, /*willContinue=*/true)
            gestureBuilder.addStroke(holdStroke)

            // Drag stroke (continue from the same pointer, EXTREMELY HARD and LONG pull for ~1200ms)
            val dragPath = Path().apply { moveTo(startX, startY); lineTo(startX, endY) }
            val dragStroke = holdStroke.continueStroke(dragPath, /*startTime=*/300, /*duration=*/1200, /*willContinue=*/true)
            gestureBuilder.addStroke(dragStroke)

            // Hold at bottom for a moment to ensure refresh is triggered
            val bottomHoldPath = Path().apply { moveTo(startX, endY); lineTo(startX, endY) }
            val bottomHoldStroke = dragStroke.continueStroke(bottomHoldPath, /*startTime=*/1200, /*duration=*/200, /*willContinue=*/false)
            gestureBuilder.addStroke(bottomHoldStroke)

            val gesture = gestureBuilder.build()

            // Perform the gesture
            val result = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    super.onCompleted(gestureDescription)
                    Log.d(TAG, "✓ Pull-to-refresh gesture COMPLETED for $packageName")
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✓ Refresh gesture completed!", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    super.onCancelled(gestureDescription)
                    Log.w(TAG, "✗ Pull-to-refresh gesture CANCELLED")
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✗ Refresh gesture cancelled", Toast.LENGTH_SHORT).show()
                    }
                }
            }, null)
            
            if (!result) {
                Log.e(TAG, "✗ Failed to dispatch gesture")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoRefreshAccessibilityService, "✗ Failed to dispatch refresh gesture", Toast.LENGTH_SHORT).show()
                }
            } else {
                Log.d(TAG, "Gesture dispatched successfully")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error performing refresh gesture: ${e.message}")
            e.printStackTrace()
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    */

    // NEW METHOD: Navigation-based refresh (back and forward)
    private fun performNavigationRefresh(packageName: String) {
        try {
            Log.d(TAG, "🔄 Starting navigation refresh for $packageName")
            
            if (packageName == "com.phonepe.app") {
                performPhonePeRefresh()
            } else {
                // Generic refresh for other apps
                performGenericRefresh()
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error performing navigation refresh: ${e.message}")
            e.printStackTrace()
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun performPhonePeRefresh() {
        try {
            Log.d(TAG, "🔄 Starting PhonePe-specific refresh")
            
            // First, check if we're already in the right section
            if (isInPhonePeHistorySection()) {
                Log.d(TAG, "Already in PhonePe history section, performing simple refresh")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoRefreshAccessibilityService, "🔄 Already in history, refreshing...", Toast.LENGTH_SHORT).show()
                }
                // Just perform a simple back and forward
                performGlobalAction(GLOBAL_ACTION_BACK)
                Handler(Looper.getMainLooper()).postDelayed({
                    performGlobalAction(GLOBAL_ACTION_BACK) // Go back again to ensure we're at main screen
                    Handler(Looper.getMainLooper()).postDelayed({
                        findAndClickPhonePeHistory()
                    }, 1000)
                }, 1000)
                return
            }
            
            // Step 1: Go back to main screen
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "🔄 Going to PhonePe home...", Toast.LENGTH_SHORT).show()
            }
            
            // Press back button to go to main screen
            performGlobalAction(GLOBAL_ACTION_BACK)
            
            // Wait for navigation to complete
            Handler(Looper.getMainLooper()).postDelayed({
                // Step 2: Look for and click on "History" button in bottom nav
                Log.d(TAG, "Step 2: Looking for History button in bottom nav")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoRefreshAccessibilityService, "🔄 Looking for History...", Toast.LENGTH_SHORT).show()
                }
                
                findAndClickPhonePeHistory()
                
            }, 1500) // Wait 1.5 seconds for navigation
            
        } catch (e: Exception) {
            Log.e(TAG, "Error in PhonePe refresh: ${e.message}")
        }
    }
    
    private fun isInPhonePeHistorySection(): Boolean {
        try {
            val root = rootInActiveWindow
            if (root == null) return false
            
            // Look for indicators that we're in the history/transaction section
            val historyIndicators = listOf(
                "Transaction", "History", "Statement", "Debited", "Credited",
                "Balance", "Account", "Passbook", "View All"
            )
            
            for (indicator in historyIndicators) {
                val nodes = root.findAccessibilityNodeInfosByText(indicator)
                if (!nodes.isNullOrEmpty()) {
                    // Check if any of these nodes are visible and contain transaction-like content
                    for (node in nodes) {
                        val text = node.text?.toString()?.lowercase() ?: ""
                        val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
                        
                        if (text.contains("transaction") || text.contains("history") || 
                            text.contains("debit") || text.contains("credit") ||
                            contentDesc.contains("transaction") || contentDesc.contains("history")) {
                            Log.d(TAG, "Found history section indicator: $indicator")
                            return true
                        }
                    }
                }
            }
            
            return false
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if in history section: ${e.message}")
            return false
        }
    }
    
    private fun performGenericRefresh() {
        try {
            Log.d(TAG, "🔄 Starting generic refresh")
            
            // Step 1: Press back button
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "🔄 Going back...", Toast.LENGTH_SHORT).show()
            }
            
            performGlobalAction(GLOBAL_ACTION_BACK)
            
            // Wait and then try to find history button
            Handler(Looper.getMainLooper()).postDelayed({
                Log.d(TAG, "Step 2: Looking for history button")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoRefreshAccessibilityService, "🔄 Looking for History...", Toast.LENGTH_SHORT).show()
                }
                
                findAndClickHistoryButton()
                
            }, 1000)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error in generic refresh: ${e.message}")
        }
    }
    
    private fun findAndClickPhonePeHistory() {
        try {
            Log.d(TAG, "Looking for PhonePe History button in bottom navigation")
            
            val screenHeight = resources.displayMetrics.heightPixels
            val screenWidth = resources.displayMetrics.widthPixels
            Log.d(TAG, "Screen dimensions: ${screenWidth}x${screenHeight}")
            
            // First, let's get all nodes and analyze them
            val allNodes = rootInActiveWindow?.findAccessibilityNodeInfosByText("") ?: emptyList()
            Log.d(TAG, "Total nodes found: ${allNodes?.size ?: 0}")
            
            // Look for bottom navigation specifically
            val bottomNavNodes = mutableListOf<AccessibilityNodeInfo>()
            allNodes.forEach { node ->
                if (node.isClickable && node.isEnabled) {
                    val bounds = Rect()
                    node.getBoundsInScreen(bounds)
                    val text = node.text?.toString() ?: ""
                    val contentDesc = node.contentDescription?.toString() ?: ""
                    
                    // Check if it's in bottom navigation area (bottom 25% of screen)
                    val isBottomNav = bounds.bottom > screenHeight * 0.75
                    
                    if (isBottomNav && (text.isNotEmpty() || contentDesc.isNotEmpty())) {
                        Log.d(TAG, "Bottom nav node: '$text' / '$contentDesc' at $bounds")
                        bottomNavNodes.add(node)
                    }
                }
            }
            
            Log.d(TAG, "Found ${bottomNavNodes.size} bottom navigation nodes")
            
            // Look for History button in bottom nav
            for (node in bottomNavNodes) {
                val text = node.text?.toString()?.lowercase() ?: ""
                val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
                
                Log.d(TAG, "Checking bottom nav node: '$text' / '$contentDesc'")
                
                if (text.contains("history") || contentDesc.contains("history")) {
                    Log.d(TAG, "Found History button in bottom nav!")
                    val bounds = Rect()
                    node.getBoundsInScreen(bounds)
                    Log.d(TAG, "History button bounds: $bounds")
                    
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Clicked History button!", Toast.LENGTH_SHORT).show()
                    }
                    
                    // Wait a bit and then try to find transaction list
                    Handler(Looper.getMainLooper()).postDelayed({
                        findAndClickTransactionList()
                    }, 2000)
                    
                    return
                }
            }
            
            // If History not found in bottom nav, try other approaches
            Log.d(TAG, "History not found in bottom nav, trying other methods...")
            
            // Try to find by text "History" anywhere
            val historyNodes = rootInActiveWindow?.findAccessibilityNodeInfosByText("History")
            if (!historyNodes.isNullOrEmpty()) {
                Log.d(TAG, "Found ${historyNodes.size} nodes with 'History' text")
                for (node in historyNodes) {
                    if (node.isClickable && node.isEnabled) {
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        Log.d(TAG, "History node bounds: $bounds")
                        
                        node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Clicked History button!", Toast.LENGTH_SHORT).show()
                        }
                        
                        Handler(Looper.getMainLooper()).postDelayed({
                            findAndClickTransactionList()
                        }, 2000)
                        
                        return
                    }
                }
            }
            
            // Try to find any clickable element in bottom nav as fallback
            Log.d(TAG, "Trying to find any clickable element in bottom nav as fallback")
            for (node in bottomNavNodes) {
                val text = node.text?.toString()?.lowercase() ?: ""
                val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
                
                // Look for any transaction-related text in bottom nav
                if (text.contains("transaction") || text.contains("statement") || text.contains("account") ||
                    contentDesc.contains("transaction") || contentDesc.contains("statement") || contentDesc.contains("account")) {
                    
                    Log.d(TAG, "Found transaction-related button in bottom nav: '$text' / '$contentDesc'")
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Clicked transaction button!", Toast.LENGTH_SHORT).show()
                    }
                    
                    Handler(Looper.getMainLooper()).postDelayed({
                        findAndClickTransactionList()
                    }, 2000)
                    
                    return
                }
            }
            
            Log.w(TAG, "Could not find PhonePe History button")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "⚠️ Could not find History button", Toast.LENGTH_SHORT).show()
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error finding PhonePe History: ${e.message}")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun findAndClickTransactionList() {
        try {
            Log.d(TAG, "Looking for transaction list or history section")
            
            // Look for transaction-related elements
            val transactionTexts = listOf(
                "Transaction", "History", "Statement", "Debited", "Credited",
                "View All", "See All", "More", "Details"
            )
            
            for (text in transactionTexts) {
                val nodes = rootInActiveWindow?.findAccessibilityNodeInfosByText(text)
                if (!nodes.isNullOrEmpty()) {
                    for (node in nodes) {
                        if (node.isClickable && node.isEnabled) {
                            Log.d(TAG, "Found transaction element: $text")
                            node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                            
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Navigation refresh completed!", Toast.LENGTH_SHORT).show()
                            }
                            return
                        }
                    }
                }
            }
            
            Log.d(TAG, "Transaction list navigation completed")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Navigation refresh completed!", Toast.LENGTH_SHORT).show()
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error finding transaction list: ${e.message}")
        }
    }
    
    private fun findAndClickHistoryButton() {
        try {
            // Try to find common PhonePe history/transactions button texts
            val historyTexts = listOf(
                "History", "Transactions", "Statement", "Passbook", 
                "Transaction History", "Account Statement", "View All", "Debited", "Credited"
            )
            
            for (text in historyTexts) {
                val nodes = rootInActiveWindow?.findAccessibilityNodeInfosByText(text)
                if (!nodes.isNullOrEmpty()) {
                    Log.d(TAG, "Found history button: $text")
                    nodes[0].performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Navigation refresh completed!", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
            }
            
            // If no specific button found, try to find any clickable element that might be history
            val allNodes = rootInActiveWindow?.findAccessibilityNodeInfosByText("") ?: emptyList()
            allNodes.forEach { node ->
                if (node.isClickable && node.text?.contains("History", ignoreCase = true) == true) {
                    Log.d(TAG, "Found clickable history element: ${node.text}")
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@AutoRefreshAccessibilityService, "✅ Navigation refresh completed!", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
            }
            
            Log.w(TAG, "Could not find history button, navigation refresh may not work properly")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "⚠️ Could not find history button", Toast.LENGTH_SHORT).show()
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Error finding history button: ${e.message}")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@AutoRefreshAccessibilityService, "Error finding history button: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun getBestActivePackageName(): String? {
        // Prefer the current root window's package if available; fallback to last event
        return try {
            val root = rootInActiveWindow
            val pkg = root?.packageName?.toString()
            if (!pkg.isNullOrEmpty()) {
                pkg
            } else {
                lastEventPackageName
            }
        } catch (_: Exception) {
            lastEventPackageName
        }
    }
}

