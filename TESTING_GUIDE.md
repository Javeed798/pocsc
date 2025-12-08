# Testing Guide - Bank Statement Capture App

## 📋 Test Plan Overview

This guide provides step-by-step testing procedures to verify all features of the screenshot capture system are working correctly.

---

## 🔧 Pre-Testing Setup

### 1. Device Requirements
- Android device (physical device recommended)
- Android 8.0 or higher
- Sufficient storage space
- Internet connection (for queue submission)

### 2. Install App
```bash
# Clean install
npm install
npm run android

# Or if app already installed
adb uninstall com.pocsc
npm run android
```

### 3. Prepare Test Apps
Install these apps for testing:
- PhonePe (for app-specific testing)
- GPay (alternative test app)
- Any banking app
- 2-3 other regular apps

### 4. Enable Developer Options
- Go to Settings → About Phone
- Tap "Build Number" 7 times
- Enable "Stay Awake" (optional, helps with testing)

### 5. Clear Previous State (if needed)
```bash
adb shell pm clear com.pocsc
```

---

## 🧪 Test Suite

### Test 1: Initial Launch & Permission Flow

#### Objective
Verify that the app launches successfully and guides users through all required permissions.

#### Steps
1. Launch app (fresh install)
2. Wait for automatic permission prompts

#### Expected Results
- ✅ App launches without crash
- ✅ Permission prompt appears within 2 seconds
- ✅ First prompt: "Overlay Permission"
- ✅ After granting: "Usage Access Permission"
- ✅ After granting: "Accessibility Permission"
- ✅ After granting: "Do Not Disturb" (can skip)
- ✅ Floating button appears after all required permissions

#### Verification Points
```
Status Card should show:
- Overlay: ✅ Running
- Capture: ⏸ Stopped
```

#### Pass/Fail Criteria
- [ ] All prompts appear in correct order
- [ ] Can skip DND permission without issues
- [ ] Floating button visible after permissions
- [ ] App doesn't crash during flow

---

### Test 2: Capture Mode Selection

#### Objective
Verify all three capture modes are available and functional.

#### Test 2a: Entire Screen Mode

**Steps:**
1. Tap the red floating button (▶)
2. Grant screen capture permission in system dialog
3. Select "📱 Capture Entire Screen"

**Expected Results:**
- ✅ System permission dialog appears
- ✅ Three mode options visible
- ✅ "Entire Screen" is first option
- ✅ Toast: "📸 Starting entire screen capture"
- ✅ Service starts (check notification)
- ✅ Button turns green (⏹)

**Verification:**
```
Status Card:
- Capture: 🔴 Recording
- Interval: 10s
- Same Content: 0/3
```

**Pass/Fail:**
- [ ] Mode selection dialog appears
- [ ] Service starts successfully
- [ ] Button changes to green
- [ ] Notification shows "Capturing entire screen"

---

#### Test 2b: Specific App Mode (with Search)

**Steps:**
1. Stop capture (tap green button)
2. Tap red button to start again
3. Grant permission
4. Select "🔍 Select Specific App"
5. Type "pho" in search box
6. Select "PhonePe"

**Expected Results:**
- ✅ Search dialog appears with search box
- ✅ Typing filters results in real-time
- ✅ "PhonePe" appears in filtered list
- ✅ Selecting shows: "📸 Capturing: PhonePe"
- ✅ Second toast: "💡 Make sure to open the app!"
- ✅ Service starts with target package

**Verification:**
```
Notification: "Capturing PhonePe (5-10s interval)"
```

**Pass/Fail:**
- [ ] Search filters correctly
- [ ] Case-insensitive search works
- [ ] App selection confirmed with toast
- [ ] Service starts with correct target

---

#### Test 2c: Recent App Mode

**Steps:**
1. Open PhonePe, use it for 10 seconds
2. Close PhonePe, return to capture app
3. Wait 2 seconds
4. Tap red button to start capture
5. Grant permission
6. Look for "⏱️ Recent App: PhonePe" option
7. Select it

**Expected Results:**
- ✅ Recent app option appears (if used within 5 minutes)
- ✅ Shows correct app name (PhonePe)
- ✅ Selecting starts capture for that app
- ✅ Same behavior as specific app mode

**Verification:**
```
Check if recent app correctly identified:
adb logcat | grep "Recent app"
```

**Pass/Fail:**
- [ ] Recent app detected correctly
- [ ] Option appears in dialog
- [ ] Selection starts capture properly

---

### Test 3: Screenshot Capture & Comparison

#### Objective
Verify screenshots are captured at correct intervals and comparison logic works.

#### Test 3a: First Capture (10s Interval)

**Setup:**
- Start capture in entire screen mode
- Open any app with changing content

**Steps:**
1. Wait 10 seconds
2. Observe capture

**Expected Results:**
- ✅ Toast: "Screenshot captured" at ~10s
- ✅ Screenshot appears in app UI
- ✅ OCR text extracted and displayed
- ✅ Processing status updates

**Verification:**
```
Check logs:
adb logcat | grep "DIFFERENT CONTENT DETECTED"

UI shows:
- Latest screenshot with content
- Extracted text in OCR section
- Processing status: "✅ Success!"
- Interval: 10s
- Same Content: 0/3
```

**Pass/Fail:**
- [ ] Screenshot captured at 10 seconds
- [ ] Image displays in UI
- [ ] OCR text extracted
- [ ] Processing completes

---

#### Test 3b: Same Content Detection (5s Interval)

**Setup:**
- Capture running
- Stay on same screen (no scrolling)

**Steps:**
1. After first capture, wait 10 seconds
2. Observe second capture
3. Wait 5 more seconds (not 10)
4. Observe third capture

**Expected Results:**
- ✅ Second capture at 10s: "Same data detected (1)"
- ✅ Interval switches to 5s
- ✅ Third capture at 5s: "Same data detected (2)"
- ✅ Fourth capture at 5s: "Same data detected (3)"
- ✅ No UI updates (image stays same)
- ✅ Counter increments: 0→1→2→3

**Verification:**
```
Logs should show:
"🔄 SAME CONTENT: Count = 1"
"🔄 SAME CONTENT: Count = 2"
"🔄 SAME CONTENT: Count = 3"

UI Status Card:
- Interval: 5s
- Same Content: 1/3 → 2/3 → 3/3
```

**Pass/Fail:**
- [ ] Interval switches to 5 seconds
- [ ] Counter increments correctly
- [ ] UI doesn't update for same content
- [ ] Toasts show correct count

---

#### Test 3c: Auto-Refresh Trigger

**Setup:**
- Capture running on PhonePe
- Same screen shown 3 times

**Steps:**
1. Let counter reach 3
2. Observe auto-refresh

**Expected Results (if PhonePe & accessibility granted):**
- ✅ Toast: "Auto-refreshing to get latest data"
- ✅ Screen swipes down automatically
- ✅ Counter resets to 0
- ✅ Interval resets to 10s
- ✅ New content captured

**Verification:**
```
Logs:
"🔥 3RD TIME - TRIGGERING AUTO-REFRESH"
"Triggering auto-refresh for PhonePe"

After refresh:
- Counter: 0/3
- Interval: 10s
```

**Pass/Fail:**
- [ ] Auto-refresh triggers on 3rd same content
- [ ] Counter resets to 0
- [ ] Interval resets to 10s
- [ ] New content captured after refresh

---

#### Test 3d: Different Content Detection

**Setup:**
- Capture running
- Currently on same screen (counter > 0)

**Steps:**
1. Scroll or navigate to different screen
2. Wait for next capture

**Expected Results:**
- ✅ Toast: "Screenshot captured"
- ✅ UI updates with new screenshot
- ✅ New OCR text displayed
- ✅ Counter resets to 0
- ✅ Interval resets to 10s
- ✅ Processing starts

**Verification:**
```
Logs:
"✨ DIFFERENT CONTENT DETECTED - Resetting counter"

UI:
- New screenshot visible
- Different OCR text
- Counter: 0/3
- Interval: 10s
- Processing status updating
```

**Pass/Fail:**
- [ ] Different content detected
- [ ] Counter resets to 0
- [ ] Interval resets to 10 seconds
- [ ] UI updates with new data
- [ ] Processing triggered

---

### Test 4: App-Specific Validation

#### Objective
Verify that app-specific capture only works when target app is active.

#### Test 4a: Correct App Active

**Setup:**
- Start capture for PhonePe
- PhonePe is open and active

**Steps:**
1. Observe captures occurring
2. Check interval timing

**Expected Results:**
- ✅ Screenshots captured every 10s (or 5s)
- ✅ No error toasts
- ✅ Processing works normally
- ✅ Counter increments/resets correctly

**Pass/Fail:**
- [ ] Captures work with target app active
- [ ] No interruptions
- [ ] Normal operation

---

#### Test 4b: Wrong App Active

**Setup:**
- Capture running for PhonePe
- Switch to WhatsApp or Chrome

**Steps:**
1. Switch to different app
2. Wait for capture interval
3. Observe behavior

**Expected Results:**
- ✅ Toast appears: "Please open PhonePe to start capture"
- ✅ No screenshot saved
- ✅ UI doesn't update
- ✅ Toast repeats every ~5 seconds
- ✅ Service still running (notification visible)

**Verification:**
```
Logs:
"✗ Target app NOT in foreground - SKIP"
"Current: com.whatsapp, Target: com.phonepe.app"
```

**Pass/Fail:**
- [ ] Toast notification appears
- [ ] Capture paused (no new screenshots)
- [ ] Clear instructions provided
- [ ] Service remains active

---

#### Test 4c: Return to Target App

**Setup:**
- Previously on wrong app (toasts appearing)

**Steps:**
1. Switch back to PhonePe
2. Wait for next capture interval
3. Observe behavior

**Expected Results:**
- ✅ Toasts stop appearing
- ✅ Captures resume automatically
- ✅ Screenshots taken normally
- ✅ Processing continues
- ✅ UI updates resume

**Verification:**
```
Logs:
"✓ Target app IS in foreground - CAPTURING"
```

**Pass/Fail:**
- [ ] Capture resumes automatically
- [ ] No manual intervention needed
- [ ] Seamless transition back
- [ ] Normal operation restored

---

### Test 5: Real-Time UI Updates

#### Objective
Verify UI updates automatically without manual refresh.

#### Test 5a: Screenshot Display

**Steps:**
1. Start capture
2. Wait for first screenshot
3. Observe UI (don't touch anything)

**Expected Results:**
- ✅ Screenshot appears automatically in app UI
- ✅ Image is clear and readable
- ✅ No manual refresh needed
- ✅ Updates happen within 1 second of capture

**Pass/Fail:**
- [ ] Automatic UI update
- [ ] Image displays correctly
- [ ] No lag or delay
- [ ] Timestamp updates

---

#### Test 5b: OCR Text Display

**Steps:**
1. Screenshot captured with text content
2. Observe OCR section

**Expected Results:**
- ✅ "Extracted Text" section appears
- ✅ Text displays within 2 seconds of capture
- ✅ Character count shown in title
- ✅ Text is scrollable if long
- ✅ Text matches screenshot content

**Pass/Fail:**
- [ ] OCR text extracted
- [ ] Text displays automatically
- [ ] Readable and formatted
- [ ] Scrolling works

---

#### Test 5c: Processing Status Updates

**Steps:**
1. Capture screenshot with bank statement data
2. Watch processing status section

**Expected Results:**
- ✅ Status updates in sequence:
  - "📸 Screenshot captured! Processing data..."
  - "🔄 Extracting and formatting..."
  - "📦 Preparing data for queue..."
  - "🚀 Sending formatted data..."
  - "✅ Success! Data sent to queue!"
- ✅ Each status visible for ~1-2 seconds
- ✅ Final status persists

**Pass/Fail:**
- [ ] Status updates appear
- [ ] Correct sequence
- [ ] Timely updates
- [ ] Clear messages

---

#### Test 5d: Processed Data Card

**Steps:**
1. After successful processing
2. Check processed data card

**Expected Results:**
- ✅ Green card appears
- ✅ Shows: Account number, Bank name, Transaction count, Date range
- ✅ Data matches screenshot content
- ✅ Formatting is correct

**Pass/Fail:**
- [ ] Card appears
- [ ] Data accurate
- [ ] Well formatted
- [ ] Readable

---

### Test 6: Search Functionality

#### Objective
Verify app search works correctly in specific app picker.

#### Test 6a: Real-Time Filtering

**Steps:**
1. Open app picker (Select Specific App)
2. Type "pay" in search box
3. Observe results

**Expected Results:**
- ✅ Results filter as you type
- ✅ Shows: PayTM, PhonePe, Google Pay, etc.
- ✅ Case-insensitive (PAY, pay, Pay all work)
- ✅ Instant filtering (no delay)

**Pass/Fail:**
- [ ] Filtering works
- [ ] Case-insensitive
- [ ] Real-time updates
- [ ] Relevant results

---

#### Test 6b: Clear Search

**Steps:**
1. Type "xyz123" (non-existent)
2. Observe results
3. Clear search
4. Observe results

**Expected Results:**
- ✅ Empty list with search term
- ✅ Clearing shows all apps again
- ✅ No crash or error
- ✅ App count updates

**Pass/Fail:**
- [ ] Handles empty results
- [ ] Clear works correctly
- [ ] No errors
- [ ] Count accurate

---

#### Test 6c: App Selection

**Steps:**
1. Search for "pho"
2. Tap "PhonePe"
3. Observe confirmation

**Expected Results:**
- ✅ Toast: "📸 Capturing: PhonePe"
- ✅ Dialog closes
- ✅ Service starts
- ✅ Correct app selected

**Pass/Fail:**
- [ ] Selection works
- [ ] Confirmation shown
- [ ] Service starts correctly
- [ ] Right app targeted

---

### Test 7: Edge Cases & Error Handling

#### Test 7a: Rapid App Switching

**Steps:**
1. Start app-specific capture for PhonePe
2. Rapidly switch between PhonePe and other apps
3. Observe behavior

**Expected Results:**
- ✅ Toasts appear/disappear appropriately
- ✅ No crashes
- ✅ Captures when PhonePe active
- ✅ Pauses when other app active
- ✅ Grace period handles quick switches

**Pass/Fail:**
- [ ] No crashes
- [ ] Toasts managed correctly
- [ ] Capture state correct
- [ ] Stable performance

---

#### Test 7b: Permission Revocation

**Steps:**
1. Start capture
2. Go to Settings → Apps → pocsc → Permissions
3. Revoke "Display over other apps"
4. Return to app

**Expected Results:**
- ✅ Floating button disappears
- ✅ Service continues (capture still works)
- ✅ App prompts to re-grant permission
- ✅ No crash

**Pass/Fail:**
- [ ] Graceful handling
- [ ] No crash
- [ ] Clear feedback
- [ ] Recovery possible

---

#### Test 7c: Low Storage

**Steps:**
1. Fill device storage to <100MB
2. Start capture
3. Observe behavior

**Expected Results:**
- ✅ Capture continues if possible
- ✅ Error toast if storage full
- ✅ No crash
- ✅ Service handles gracefully

**Pass/Fail:**
- [ ] Error handling works
- [ ] User notified
- [ ] No crash
- [ ] Recovers when space available

---

#### Test 7d: Service Interruption

**Steps:**
1. Start capture
2. Force close app from recent apps
3. Observe behavior

**Expected Results:**
- ✅ Floating button remains
- ✅ Capture continues in background
- ✅ Notification persists
- ✅ Reopen app shows current state

**Pass/Fail:**
- [ ] Background service survives
- [ ] State persists
- [ ] Can control via floating button
- [ ] UI syncs on reopen

---

### Test 8: Performance Testing

#### Test 8a: Battery Consumption

**Steps:**
1. Fully charge device
2. Start capture
3. Run for 1 hour
4. Check battery usage

**Expected Results:**
- ✅ Battery drain <5% per hour
- ✅ No excessive CPU usage
- ✅ Wake lock releases properly
- ✅ Normal device operation

**Check:**
```
Settings → Battery → Battery Usage → pocsc
Should show reasonable usage
```

**Pass/Fail:**
- [ ] Acceptable battery drain
- [ ] No overheating
- [ ] Wake lock managed
- [ ] Device usable

---

#### Test 8b: Memory Usage

**Steps:**
1. Start capture
2. Run for 30 minutes
3. Check memory usage

**Expected Results:**
- ✅ Memory stable (no leak)
- ✅ <100MB RAM usage
- ✅ No out-of-memory errors
- ✅ Bitmaps properly recycled

**Check:**
```
adb shell dumpsys meminfo com.pocsc
Look for steady or decreasing memory
```

**Pass/Fail:**
- [ ] Memory stable
- [ ] No memory leaks
- [ ] Reasonable usage
- [ ] No OOM errors

---

#### Test 8c: Long-Running Stability

**Steps:**
1. Start capture
2. Let run overnight (8+ hours)
3. Check in morning

**Expected Results:**
- ✅ Service still running
- ✅ Recent screenshots visible
- ✅ No crashes
- ✅ UI responsive
- ✅ Data still processing correctly

**Pass/Fail:**
- [ ] Service stable long-term
- [ ] No crashes
- [ ] Continues capturing
- [ ] Data still valid

---

### Test 9: Integration Testing

#### Test 9a: End-to-End Flow

**Complete User Journey:**
1. Install app
2. Grant all permissions
3. Open PhonePe
4. Start specific app capture (PhonePe)
5. Navigate through transactions
6. Let capture 5-10 screenshots
7. Verify data sent to queue
8. Stop capture

**Expected Results:**
- ✅ Smooth permission flow
- ✅ Captures work correctly
- ✅ Screenshots compared properly
- ✅ Auto-refresh triggered if needed
- ✅ Data extracted accurately
- ✅ Queue receives valid data
- ✅ UI updates throughout
- ✅ Stop works cleanly

**Pass/Fail:**
- [ ] Complete flow successful
- [ ] No errors encountered
- [ ] Data in queue
- [ ] Clean stop

---

## 📊 Test Results Template

### Test Session Information
- **Date**: _______________
- **Tester**: _______________
- **Device**: _______________
- **Android Version**: _______________
- **App Version**: _______________

### Summary Results

| Test Category | Tests Passed | Tests Failed | Notes |
|--------------|--------------|--------------|-------|
| Permission Flow | __ / 6 | | |
| Capture Modes | __ / 3 | | |
| Screenshot Comparison | __ / 4 | | |
| App-Specific Validation | __ / 3 | | |
| UI Updates | __ / 4 | | |
| Search Functionality | __ / 3 | | |
| Edge Cases | __ / 4 | | |
| Performance | __ / 3 | | |
| Integration | __ / 1 | | |
| **TOTAL** | **__ / 31** | | |

### Critical Issues Found
1. _______________________________________________
2. _______________________________________________
3. _______________________________________________

### Minor Issues Found
1. _______________________________________________
2. _______________________________________________
3. _______________________________________________

### Recommendations
1. _______________________________________________
2. _______________________________________________
3. _______________________________________________

---

## 🔍 Debugging During Testing

### Enable Verbose Logging
```bash
# Watch all logs
adb logcat | grep "CaptureService\|App\|OverlayService\|ScreenPermissionActivity"

# Just errors
adb logcat *:E

# Save to file
adb logcat > capture_test.log
```

### Check Service Status
```bash
adb shell dumpsys activity services | grep pocsc
```

### Check Permissions
```bash
adb shell dumpsys package com.pocsc | grep permission
```

### Clear and Restart
```bash
adb shell pm clear com.pocsc
adb shell am start -n com.pocsc/.MainActivity
```

---

## ✅ Sign-Off

### Tester Sign-Off
- [ ] All critical tests passed
- [ ] All major features working
- [ ] Performance acceptable
- [ ] Documentation accurate
- [ ] Ready for deployment

**Signature**: _________________ **Date**: _________________

### Developer Sign-Off
- [ ] All issues addressed
- [ ] Code reviewed
- [ ] Documentation updated
- [ ] Ready for release

**Signature**: _________________ **Date**: _________________

---

## 📝 Notes

(Use this space for additional observations, suggestions, or concerns)

---

**Testing Complete!** ✅

For issues found during testing, refer to:
- `QUICK_START.md` - Troubleshooting section
- `CAPTURE_FEATURE.md` - Technical details
- Logs - For debugging information