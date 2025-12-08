# Screenshot Capture Feature Documentation

## Overview

This document describes the comprehensive screenshot capture system implemented in the Bank Statement Capture app. The system intelligently captures screenshots at dynamic intervals, compares them to avoid duplicate processing, and automatically triggers refreshes when needed.

---

## Core Features

### 1. Dynamic Screenshot Intervals

The app uses an intelligent interval system:

- **10 seconds (Normal Mode)**: Default interval when capturing new/different content
- **5 seconds (Retry Mode)**: Activated when the same content is detected consecutively
- **Auto-refresh trigger**: After 3 consecutive identical screenshots, the system triggers an automatic refresh

#### How It Works

```
First Capture (different content) → 10s interval
↓
Same content detected → Switch to 5s interval (Counter: 1)
↓
Same content again → Continue 5s interval (Counter: 2)
↓
Same content 3rd time → Trigger auto-refresh (Counter resets to 0)
↓
Different content detected → Reset to 10s interval (Counter: 0)
```

### 2. Screenshot Comparison Logic

Before processing each screenshot, the system compares it with the previous one using two methods:

#### Method 1: Perceptual Hash (dHash)
- Converts image to 9x8 grayscale
- Compares adjacent pixels horizontally
- Generates a 64-bit hash
- Uses Hamming distance to determine similarity (≤3 bits = same)

#### Method 2: OCR Text Comparison
- Extracts text from both screenshots
- Compares the extracted text directly
- If text matches, screenshots are considered identical

#### Comparison Result Actions

**Same Content Detected:**
- ❌ Screenshot is NOT saved
- ❌ UI is NOT updated
- ❌ Processing is NOT triggered
- ✅ Counter increments
- ✅ Interval switches to 5 seconds
- ✅ After 3rd time: Auto-refresh triggered

**Different Content Detected:**
- ✅ Screenshot IS saved
- ✅ UI IS updated in real-time
- ✅ Processing IS triggered
- ✅ Counter resets to 0
- ✅ Interval resets to 10 seconds
- ✅ Data sent to queue (if valid)

---

## Capture Modes

The app offers three flexible capture modes:

### Mode 1: Capture Entire Screen 📱

**Description**: Captures everything visible on the screen regardless of which app is active.

**Use Case**: 
- When you want to capture from multiple apps
- When you're switching between apps frequently
- Maximum flexibility

**Behavior**:
- Screenshots taken every 10 seconds (or 5s if same content)
- No app filtering applied
- Works immediately without app switching

**Example**:
```
User selects "Entire Screen" → Captures all apps → Processes all visible data
```

---

### Mode 2: Capture Specific App 🎯

**Description**: Only captures screenshots when a specific selected app is in the foreground.

**Use Case**:
- When you want to focus on a single app (e.g., PhonePe, GPay, Paytm)
- When you want to ensure no other app data is accidentally captured
- Privacy-focused capturing

**Behavior**:
- Screenshots only taken when target app is active
- If user switches to another app, capturing pauses
- Shows toast notification to open the target app if not active
- Includes search functionality to find apps quickly

**Validation Logic**:
```kotlin
fun shouldCaptureNow(): Boolean {
    if (targetPackage == null) return true // Entire screen mode
    
    val foregroundApp = getForegroundPackage()
    val shouldCapture = foregroundApp == targetPackage
    
    if (!shouldCapture) {
        showToast("Please open ${getAppName(targetPackage)} to start capture")
        return false
    }
    
    return true
}
```

**Example Flow**:
```
User selects "PhonePe" → Opens PhonePe → Starts capturing
↓
User switches to WhatsApp → Capturing pauses → Shows toast
↓
User returns to PhonePe → Capturing resumes
```

---

### Mode 3: Recent App ⏱️

**Description**: Quickly captures from the most recently used app (within last 5 minutes).

**Use Case**:
- Quick access to capture from the app you just used
- Convenient when you just closed the banking app
- Reduces selection time

**Behavior**:
- Detects the most recently used app (excluding this app)
- Auto-suggests the recent app in the selection dialog
- Functions like "Specific App" mode once selected

**Detection Logic**:
```kotlin
fun getRecentApp(): String? {
    val usageStats = queryUsageStats(last 5 minutes)
    val recentApp = usageStats
        .filter { it.packageName != thisApp }
        .sortedByDescending { it.lastTimeUsed }
        .firstOrNull()
    
    return if (recentApp within 5 minutes) recentApp else null
}
```

**Example**:
```
User closes PhonePe → Opens capture app → Sees "Recent App: PhonePe" → Taps it → Starts capturing
```

---

## Search Functionality

### App Search in Specific App Mode

When selecting a specific app to capture, users can search through all installed apps:

**Features**:
- 🔍 Real-time search as you type
- 📱 Shows only launchable apps
- 🔤 Case-insensitive matching
- ⚡ Instant filtering
- 📊 Shows total app count

**UI Elements**:
```
┌─────────────────────────────────────┐
│  📱 Select App to Capture           │
├─────────────────────────────────────┤
│  🔍 Search apps...                  │
│  ┌───────────────────────────────┐  │
│  │ pho                           │  │
│  └───────────────────────────────┘  │
│                                     │
│  PhonePe                            │
│  Phone                              │
│  Photo Gallery                      │
│                                     │
│  Total apps: 156                    │
│                                     │
│  [Cancel]                           │
└─────────────────────────────────────┘
```

**Implementation**:
```kotlin
searchBox.addTextChangedListener {
    val query = it.toString().lowercase().trim()
    val filtered = allApps.filter { app ->
        getAppLabel(app).lowercase().contains(query)
    }
    adapter.clear()
    adapter.addAll(filtered)
}
```

---

## Real-Time UI Updates

### Screenshot Display

**Immediate Update**:
- As soon as a new screenshot is captured, it appears in the UI
- No manual refresh needed
- Uses timestamp-based cache busting: `path?t=timestamp`

**Update Flow**:
```
CaptureService captures screenshot
↓
Saves to: /cache/latest_capture.png
↓
Broadcasts: CAPTURE_UPDATED event
↓
App.tsx receives event
↓
Calls: refreshImage()
↓
Gets: Latest path + OCR text
↓
Compares: Hash with previous
↓
If different: Updates UI immediately
If same: Skips update (no re-render)
```

### OCR Text Display

**Real-Time Extraction**:
- OCR runs immediately after screenshot capture
- Text extracted using ML Kit Text Recognition
- Displayed in scrollable text view
- Character count shown in title

### Processing Status

**Live Status Updates**:
```
📸 Screenshot captured! Processing data...
↓
🔄 Extracting and formatting bank statement data...
↓
📦 Preparing data for queue...
↓
🚀 Sending formatted data to queue...
↓
✅ Success! Data sent to queue!
```

### Processed Data Card

Shows structured information when processing completes:
- Account Number
- Bank/Branch Name
- Transaction Count
- Date Range

---

## Permissions Required

### 1. Overlay Permission (Required) 🎯

**Purpose**: Display floating control button

**Prompt**: "This app needs overlay permission to show a floating control button."

**Flow**:
```
App Launch → Check permission → If missing → Show alert → Open settings
```

---

### 2. Screen Capture Permission (Required) 📸

**Purpose**: Capture screenshots using MediaProjection API

**Prompt**: System dialog when starting capture

**Flow**:
```
Tap floating button → System prompt → User grants → Capture starts
```

---

### 3. Usage Stats Permission (Required for App-Specific) 📊

**Purpose**: Detect which app is in foreground

**Prompt**: "Required for app-specific screen capture to detect which app is in the foreground."

**Flow**:
```
Select specific app mode → Check permission → If missing → Show alert → Open settings
```

**Why Needed**:
- Determines if target app is active
- Enables app-specific filtering
- Prevents capturing wrong app data

---

### 4. Accessibility Permission (Required for Auto-Refresh) ♿

**Purpose**: Perform automatic gestures (swipe down to refresh)

**Prompt**: "Required for automatic screen refresh in apps like PhonePe."

**Flow**:
```
3rd same content detected → Trigger refresh gesture → Swipes down → Gets new data
```

**Auto-Refresh Gesture**:
```kotlin
fun performRefreshGesture(packageName: String) {
    when (packageName) {
        "com.phonepe.app" -> {
            // Navigate to history page
            // Swipe down to refresh
        }
    }
}
```

---

### 5. Do Not Disturb Permission (Optional) 🔕

**Purpose**: Reduce interruptions during capture

**Prompt**: "Enable Do Not Disturb to reduce interruptions during capture."

**Flow**:
```
Permission flow → DND prompt → User can skip or grant
```

---

### 6. Notifications Permission (Android 13+) 🔔

**Purpose**: Show foreground service notification

**Auto-requested**: Yes (no alert shown)

---

## Usage Guide

### Step-by-Step Instructions

#### 1. Initial Setup

```
1. Open app
   ↓
2. Grant overlay permission (required)
   ↓
3. Grant usage stats permission (for app-specific capture)
   ↓
4. Grant accessibility permission (for auto-refresh)
   ↓
5. Optionally grant DND permission
   ↓
6. Overlay service starts automatically
   ↓
7. Floating button appears on screen
```

#### 2. Starting Capture

```
1. Tap the red floating button (▶)
   ↓
2. System asks for screen capture permission
   ↓
3. Grant permission
   ↓
4. Select capture mode:
   - 📱 Capture Entire Screen
   - ⏱️ Recent App: [App Name]
   - 🔖 Last Selected: [App Name]
   - 🔍 Select Specific App
   ↓
5. If specific app selected:
   - Search for app (optional)
   - Tap app name
   ↓
6. Capture starts (button turns green ⏹)
```

#### 3. Monitoring Capture

```
In App UI:
- View latest screenshot
- See extracted OCR text
- Monitor processing status
- Check processed data
- Track interval (10s or 5s)
- Watch same content counter (0-3)

Via Floating Button:
- Green = Recording
- Red = Stopped
- Tap to toggle
```

#### 4. Stopping Capture

```
1. Tap the green floating button (⏹)
   ↓
2. Capture stops immediately
   ↓
3. Button turns red (▶)
```

---

## Technical Implementation

### Key Components

#### 1. CaptureService (Kotlin)

**Responsibilities**:
- Manages MediaProjection
- Captures screenshots at intervals
- Compares screenshots (hash + OCR)
- Manages capture interval (10s/5s)
- Tracks same content counter
- Saves screenshots to cache
- Extracts OCR text
- Broadcasts updates to React Native

**Key Variables**:
```kotlin
private var lastImageHash: Long = 0L
private var consecutiveSameContentCount: Int = 0
private var currentInterval: Long = 10000L // 10 seconds
private var lastSavedAtMs: Long = 0L
private var targetPackage: String? = null
```

#### 2. App.tsx (React Native)

**Responsibilities**:
- Displays UI
- Listens for capture events
- Manages screenshot comparison on UI side
- Processes bank statement data
- Shows real-time updates
- Handles permission flows

**Key State**:
```typescript
const lastScreenshotHashRef = useRef<string>('');
const sameContentCounterRef = useRef<number>(0);
const currentIntervalRef = useRef<number>(10000);
```

#### 3. OverlayService (Kotlin)

**Responsibilities**:
- Creates floating button overlay
- Handles button interactions
- Updates button appearance
- Toggles capture on/off

#### 4. ScreenPermissionActivity (Kotlin)

**Responsibilities**:
- Shows capture mode selection dialog
- Provides app picker with search
- Detects recent app
- Starts CaptureService with selected mode

---

## Data Flow

### Complete Capture Flow

```
┌─────────────────────────────────────────────────────────┐
│  1. User taps floating button                           │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  2. ScreenPermissionActivity shows mode selection       │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  3. User selects mode (entire/specific/recent)          │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  4. CaptureService starts with selected mode            │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  5. Wait for current interval (10s or 5s)               │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  6. Check if should capture (app validation)            │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  7. Capture screenshot from virtual display             │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  8. Compute perceptual hash (dHash)                     │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  9. Extract OCR text (parallel)                         │
└────────────────────┬────────────────────────────────────┘
                     ↓
┌─────────────────────────────────────────────────────────┐
│  10. Compare with previous (hash + text)                │
└────────────┬────────────────────────────┬────────────────┘
             ↓                            ↓
    ┌────────────────┐          ┌────────────────┐
    │  SAME CONTENT  │          │ NEW CONTENT    │
    └───────┬────────┘          └────────┬───────┘
            ↓                            ↓
    ┌────────────────┐          ┌────────────────┐
    │ Don't save     │          │ Save screenshot│
    │ Don't update UI│          │ Update UI      │
    │ Increment      │          │ Reset counter  │
    │ counter        │          │ Reset to 10s   │
    │ Switch to 5s   │          │ Broadcast event│
    └───────┬────────┘          └────────┬───────┘
            ↓                            ↓
    ┌────────────────┐          ┌────────────────┐
    │ Counter >= 3?  │          │ Extract text   │
    └───────┬────────┘          │ Process data   │
            ↓ Yes               │ Send to queue  │
    ┌────────────────┐          └────────────────┘
    │ Auto-refresh   │
    │ Reset counter  │
    └────────────────┘
```

---

## Troubleshooting

### Issue: Screenshots not capturing

**Possible Causes**:
1. Screen capture permission not granted
2. Target app not in foreground (app-specific mode)
3. Usage stats permission missing (app-specific mode)

**Solutions**:
- Check permissions in app settings
- Ensure target app is open and active
- Grant usage stats permission
- Try "Entire Screen" mode first

---

### Issue: Same content detected repeatedly

**Possible Causes**:
1. Screen content not changing
2. App is idle
3. Auto-refresh not working

**Solutions**:
- Navigate in the app to different screens
- Check accessibility permission for auto-refresh
- Manually refresh the app content
- Counter will trigger auto-refresh after 3 times

---

### Issue: UI not updating with new screenshots

**Possible Causes**:
1. Screenshot comparison detecting as "same"
2. Event not reaching React Native
3. Path not updating

**Solutions**:
- Check logs for "DIFFERENT CONTENT DETECTED"
- Verify CAPTURE_UPDATED event is broadcast
- Force app refresh
- Check image path is updating with new timestamp

---

### Issue: App-specific capture not working

**Possible Causes**:
1. Usage stats permission not granted
2. Foreground app detection failing
3. Wrong app selected

**Solutions**:
- Grant usage stats permission in settings
- Try "Recent App" option
- Use "Entire Screen" mode as fallback
- Check logs for foreground app detection

---

## Performance Optimization

### Memory Management

- Bitmaps are recycled immediately after processing
- Only latest screenshot kept in cache
- Virtual display uses efficient pixel format (RGBA_8888)

### Battery Optimization

- Wake lock used minimally
- Screenshots only captured at intervals
- Pauses when app-specific target is not active
- Longer interval (5s vs 10s) reduces captures

### Network Optimization

- Data sent to queue only when transactions detected
- Duplicate data not sent (same content skipped)
- Efficient JSON formatting

---

## Future Enhancements

### Planned Features

1. **Configurable Intervals**: Allow users to set custom intervals
2. **Multiple App Capture**: Select multiple apps to capture
3. **Schedule Capture**: Set time windows for automatic capture
4. **Cloud Backup**: Auto-backup screenshots to cloud storage
5. **OCR Language Selection**: Support multiple languages
6. **Custom Auto-Refresh**: Define custom refresh gestures per app

---

## Conclusion

The screenshot capture system provides a robust, intelligent, and user-friendly way to capture and process bank statement data from any app. With dynamic intervals, smart comparison, app-specific filtering, and real-time UI updates, it ensures accurate data extraction while minimizing redundant processing and maximizing battery efficiency.

For issues or feature requests, please check the troubleshooting section or contact support.

---

**Last Updated**: 2024
**Version**: 1.0.0