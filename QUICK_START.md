# Quick Start Guide - Bank Statement Capture App

## 🚀 Quick Setup (5 minutes)

### 1. Install & Launch
```bash
# Install dependencies
npm install

# Run on Android
npm run android
```

### 2. Grant Permissions (Auto-prompted on first launch)

The app will automatically guide you through these permissions:

1. **Overlay Permission** ✅ - For floating control button
2. **Usage Stats Permission** ✅ - For app-specific capture
3. **Accessibility Permission** ✅ - For auto-refresh
4. **DND Permission** ⚠️ - Optional (can skip)
5. **Notifications** ✅ - Auto-granted on Android 13+

**Just tap "Grant" on each prompt and follow the on-screen instructions!**

---

## 📸 Start Capturing in 3 Steps

### Step 1: Start the App
- A floating button (red ▶) appears on your screen
- This button stays on top of all apps

### Step 2: Tap the Floating Button
- System asks for screen capture permission
- Tap "Start now"

### Step 3: Choose Capture Mode

**Option 1: 📱 Capture Entire Screen**
- Captures everything, all apps
- Best for: Quick setup, multiple apps

**Option 2: ⏱️ Recent App** (if available)
- Captures your most recently used app
- Best for: Quick access to app you just closed

**Option 3: 🔍 Select Specific App**
- Search and select an app (e.g., PhonePe, GPay, Paytm)
- Only captures when that app is open
- Best for: Focus on one app, privacy

---

## 🎯 How It Works

### Automatic Capture Flow

```
START → Captures every 10 seconds → Compares with previous
                    ↓
        Same content? → Switch to 5 seconds
                    ↓
        Same 3 times? → Auto-refresh (reset to 10s)
                    ↓
        New content? → Process & send to queue
```

### What You See

1. **Latest Screenshot** - Shows in real-time
2. **Extracted Text** - OCR results
3. **Processing Status** - Live updates
4. **Processed Data** - Account, bank, transactions

---

## 🎮 Controls

### Floating Button
- **Red ▶** = Stopped (tap to start)
- **Green ⏹** = Recording (tap to stop)
- **Drag** = Move button anywhere on screen

### App UI
- **Check Permissions** - Verify all permissions granted
- **Refresh Status** - Update service status
- View latest screenshot and data

---

## 💡 Pro Tips

### For App-Specific Capture (e.g., PhonePe)

1. Select "PhonePe" as specific app
2. **Keep PhonePe open** - Capture only works when app is active
3. If you switch apps, you'll see: "Please open PhonePe to start capture"
4. Navigate through PhonePe normally
5. App auto-refreshes after 3 identical screenshots

### For Best Results

✅ **DO:**
- Keep target app in foreground
- Let app auto-refresh when needed
- Check "Processing Status" for progress
- Grant all required permissions

❌ **DON'T:**
- Switch apps frequently (in app-specific mode)
- Close the capture app
- Disable permissions mid-capture
- Force stop the service

---

## 🔍 Search Feature

When selecting specific app:
1. Type app name in search box
2. Results filter in real-time
3. Tap app to select
4. Case-insensitive search

**Example:** Type "pho" → Shows PhonePe, Phone, Photos, etc.

---

## ⚡ Dynamic Intervals Explained

### 10 Second Mode (Normal)
- **When**: New content detected
- **Purpose**: Give app time to update
- **Status**: "Interval: 10s"

### 5 Second Mode (Retry)
- **When**: Same content detected
- **Purpose**: Check more frequently for updates
- **Status**: "Interval: 5s | Same Content: 1/3"

### Auto-Refresh Trigger
- **When**: 3 consecutive same screenshots
- **Action**: Swipes down to refresh (PhonePe)
- **Result**: Gets latest data
- **Reset**: Back to 10 second mode

---

## 🐛 Common Issues & Quick Fixes

### Issue: "Please open [App] to start capture"
**Fix**: Open the selected app - it's not in foreground

### Issue: Screenshots not updating
**Fix**: 
- Check capture is running (green button)
- Verify target app is open (app-specific mode)
- Grant usage stats permission

### Issue: Same content detected repeatedly
**Fix**: 
- Navigate to different screens in the app
- Wait for auto-refresh (after 3rd time)
- Manually refresh the app

### Issue: No OCR text showing
**Fix**:
- Wait a few seconds for OCR to complete
- Ensure screenshot has readable text
- Check image is visible in UI

### Issue: Permissions not working
**Fix**:
- Go to: Settings → Apps → pocsc → Permissions
- Manually enable all permissions
- Restart the app

---

## 📊 Monitor Capture Status

Check the app UI for:

### Service Status Card
```
Overlay: ✅ Running
Capture: 🔴 Recording
Interval: 10s
Same Content: 0/3
```

### Processing Status
```
📸 Screenshot captured! Processing data...
🔄 Extracting and formatting bank statement data...
📦 Preparing data for queue...
🚀 Sending formatted data to queue...
✅ Success! Data sent to queue!
```

---

## 🎯 Recommended Workflow

### For PhonePe Transactions

1. **Setup** (one-time)
   - Grant all permissions
   - Select "PhonePe" as specific app

2. **Start Capture**
   - Tap floating button
   - Confirm screen capture
   - Open PhonePe

3. **Navigate**
   - Go to transaction history
   - App captures every 10 seconds
   - Scroll through transactions

4. **Auto-Magic**
   - App auto-refreshes when needed
   - Processes transactions automatically
   - Sends to queue in background

5. **Stop**
   - Tap floating button when done
   - Check processed data in app

---

## 🔧 Advanced Usage

### Check Logs (Debugging)
```bash
# Android logs
adb logcat | grep "CaptureService\|App"
```

### Force Refresh
- Swipe down in the app manually
- App will capture new screenshot

### Change Target App
- Stop capture (tap green button)
- Start again (tap red button)
- Select new app

---

## 📱 Supported Apps

The capture system works with **any app**, but auto-refresh is optimized for:
- PhonePe ✅
- Google Pay (coming soon)
- Paytm (coming soon)
- Custom apps (configure in AccessibilityService)

---

## 🆘 Need Help?

### Check These Files
- `CAPTURE_FEATURE.md` - Detailed technical documentation
- App logs - For debugging issues
- Permission settings - Ensure all are granted

### Verify Setup
1. All permissions granted? ✅
2. Floating button visible? ✅
3. Green button (recording)? ✅
4. Target app open? ✅ (if app-specific)
5. Screenshots appearing in UI? ✅

---

## 🎉 You're Ready!

**Quick Recap:**
1. ✅ Launch app → Grant permissions
2. ✅ Tap red floating button → Select mode
3. ✅ Open target app (if app-specific)
4. ✅ Let it run → Auto-captures & processes
5. ✅ Tap green button to stop

**That's it! The app handles everything else automatically.**

---

**Happy Capturing! 📸✨**