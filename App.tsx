import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  NativeModules,
  StatusBar,
  StyleSheet,
  Text,
  TouchableOpacity,
  useColorScheme,
  View,
  Alert,
  Image,
  PermissionsAndroid,
  Platform,
  ScrollView,
  NativeEventEmitter,
  AppState,
} from 'react-native';

import { IBankStatementData } from './types/BankStatement';
import {
  createBankStatementRequest,
  formatBankStatement,
} from './service/BankstatementService';
import { postStatementData } from './service/QueueService';
import { PermissionDialog } from './components/PermissionDialog';

function App() {
  const isDarkMode = useColorScheme() === 'dark';

  return (
    <View style={styles.mainContainer}>
      <StatusBar barStyle={isDarkMode ? 'light-content' : 'dark-content'} />
      <AppContent />
    </View>
  );
}

function AppContent() {
  const { Wrapper } = NativeModules as any;

  // State variables
  const [overlayRunning, setOverlayRunning] = useState<boolean>(false);
  const [captureRunning, setCaptureRunning] = useState<boolean>(false);
  const [imagePath, setImagePath] = useState<string | null>(null);
  const [ocrText, setOcrText] = useState<string>('');
  const [isProcessing, setIsProcessing] = useState<boolean>(false);
  const [processedData, setProcessedData] = useState<IBankStatementData | null>(
    null,
  );
  const [processingStatus, setProcessingStatus] = useState<string>('');
  const [permissionsGranted, setPermissionsGranted] = useState<boolean>(false);
  const [hasUsageStatsPermission, setHasUsageStatsPermission] =
    useState<boolean>(false);
  const [hasAccessibilityPermission, setHasAccessibilityPermission] =
    useState<boolean>(false);
  const [isCapturing, setIsCapturing] = useState<boolean>(false);
  
  // Permission dialog states - auto-show dialogs
  const [showOverlayDialog, setShowOverlayDialog] = useState<boolean>(false);
  const [showUsageStatsDialog, setShowUsageStatsDialog] = useState<boolean>(false);
  const [showAccessibilityDialog, setShowAccessibilityDialog] = useState<boolean>(false);
  const [showDndDialog, setShowDndDialog] = useState<boolean>(false);
  const [showNotificationDialog, setShowNotificationDialog] = useState<boolean>(false);
  const [showStorageDialog, setShowStorageDialog] = useState<boolean>(false);
  const [showCameraDialog, setShowCameraDialog] = useState<boolean>(false);

  // Refs for tracking state without re-renders
  const lastProcessedHashRef = useRef<string>('');
  const lastScreenshotHashRef = useRef<string>('');
  const sameContentCounterRef = useRef<number>(0);
  const currentIntervalRef = useRef<number>(10000); // Start with 10 seconds
  const permissionCheckInProgressRef = useRef<boolean>(false);
  const hasRequestedPermissionsOnMount = useRef<boolean>(false);
  console.log('ocrText', ocrText);

  // Refresh status from native modules
  const refreshStatus = useCallback(async () => {
    try {
      const [overlay, capture, usageStats, accessibility] = await Promise.all([
        Wrapper.isOverlayRunning?.(),
        Wrapper.isCaptureRunning?.(),
        Wrapper.hasUsageStatsPermission?.(),
        Wrapper.hasAccessibilityPermission?.(),
      ]);
      setOverlayRunning(!!overlay);
      setCaptureRunning(!!capture);
      setHasUsageStatsPermission(!!usageStats);
      setHasAccessibilityPermission(!!accessibility);
    } catch (error) {
      console.error('[App] Error refreshing status:', error);
    }
  }, [Wrapper]);

  // Process bank statement data
  const processBankStatement = useCallback(
    async (textToProcess: string, imageHash: string) => {
      console.log('[App] ========== PROCESSING START ==========');
      console.log('[App] Processing Text Length:', textToProcess?.length || 0);
      console.log('[App] Image Hash:', imageHash);
      console.log('[App] Last Processed Hash:', lastProcessedHashRef.current);

      // Check if this is the same content we already processed
      if (imageHash === lastProcessedHashRef.current) {
        console.log('[App] SKIPPING: Already processed this screenshot hash');
        return;
      }

      if (!textToProcess || textToProcess.trim().length === 0) {
        console.log('[App] SKIPPING: No OCR text available');
        return;
      }

      if (isProcessing) {
        console.log('[App] SKIPPING: Already processing another screenshot');
        return;
      }

      setIsProcessing(true);
      setProcessingStatus('📸 Screenshot captured! Processing data...');

      // Mark this hash as processed
      lastProcessedHashRef.current = imageHash;

      try {
        // Generate unique file ID and name for this capture
        const fileId = `capture_${Date.now()}`;
        const fileName = `bank_statement_${
          new Date().toISOString().split('T')[0]
        }.txt`;

        console.log('[App] File ID:', fileId);
        console.log('[App] File Name:', fileName);

        // Format the OCR text into structured bank statement data
        setProcessingStatus(
          '🔄 Extracting and formatting bank statement data...',
        );
        const formattedData = await formatBankStatement(
          textToProcess,
          fileId,
          fileName,
        );

        console.log(
          '[App] Account Number:',
          formattedData.accountNumber || 'N/A',
        );
        console.log('[App] Bank/Branch:', formattedData.branch || 'N/A');
        console.log(
          '[App] Transaction Count:',
          formattedData.txnData?.length || 0,
        );

        setProcessedData(formattedData);

        // Send to queue if we have transactions
        if (!formattedData.txnData || formattedData.txnData.length === 0) {
          setProcessingStatus(
            'ℹ️ No transactions detected. Waiting for more data...',
          );
          console.log('[App] No transactions found');
        } else {
          setProcessingStatus('📦 Preparing data for queue...');
          const bankStatementRequest =
            createBankStatementRequest(formattedData);

          setProcessingStatus('🚀 Sending formatted data to queue...');
          await postStatementData(bankStatementRequest);

          setProcessingStatus('✅ Success! Data sent to queue!');
          console.log(
            '[App] Successfully sent to queue:',
            formattedData.txnData.length,
            'transactions',
          );
        }
      } catch (error) {
        console.error('[App] Processing error:', error);
        setProcessingStatus(
          `❌ Error: ${
            error instanceof Error ? error.message : 'Unknown error'
          }`,
        );
      } finally {
        setIsProcessing(false);
      }
    },
    [isProcessing],
  );

  // Create a hash for screenshot comparison
  const createScreenshotHash = useCallback(
    (path: string, text: string): string => {
      return `${path}_${text.length}_${text.substring(0, 100)}`;
    },
    [],
  );

  // Refresh image immediately when screenshot captured
  const refreshImage = useCallback(async () => {
    try {
      const path = await Wrapper.getLatestCapturePath?.();

      // ALWAYS update image immediately when path is available
      if (path) {
        const timestamp = Date.now();
        const newImagePath = `file://${path}?cache=${timestamp}&nocache=${Math.random()}`;
        setImagePath(newImagePath);
        console.log('[App] 📸 Image updated immediately:', newImagePath);

        // Force React to re-render by updating state
        setTimeout(() => {
          const refreshedPath = `file://${path}?cache=${Date.now()}`;
          setImagePath(refreshedPath);
        }, 100);
      }

      // Get OCR text separately (may take time, don't block image update)
      setTimeout(async () => {
        try {
          const text = await Wrapper.getLastExtractedText?.();

          if (path && text && text.trim().length > 0) {
            console.log('[App] ========== PROCESSING SCREENSHOT ==========');
            console.log('[App] Path:', path);
            console.log('[App] Text Length:', text.length);
            console.log(
              '[App] Current Interval:',
              currentIntervalRef.current / 1000,
              'seconds',
            );
            console.log(
              '[App] Same Content Counter:',
              sameContentCounterRef.current,
            );

            // Create hash for comparison
            const newHash = createScreenshotHash(path, text);
            const isSameContent = newHash === lastScreenshotHashRef.current;

            if (isSameContent) {
              // SAME CONTENT DETECTED
              console.log('[App] 🔄 SAME CONTENT DETECTED');
              sameContentCounterRef.current += 1;
              currentIntervalRef.current = 5000; // Switch to 5 seconds
              console.log(
                '[App] Same content count:',
                sameContentCounterRef.current,
              );

              if (sameContentCounterRef.current >= 3) {
                console.log('[App] 🔥 3RD TIME - TRIGGERING AUTO-REFRESH');
                sameContentCounterRef.current = 0; // Reset counter
              }

              // Don't update OCR text or process if same
              console.log('[App] Skipping OCR update and processing');
            } else {
              // DIFFERENT CONTENT DETECTED
              console.log('[App] ✨ DIFFERENT CONTENT DETECTED');
              sameContentCounterRef.current = 0; // Reset counter
              currentIntervalRef.current = 10000; // Reset to 10 seconds
              lastScreenshotHashRef.current = newHash;

              // Update OCR text
              setOcrText(text);

              // Process the new data
              await processBankStatement(text, newHash);
            }

            console.log('[App] ==========================================');
          }
        } catch (err) {
          console.error('[App] Error processing OCR:', err);
        }
      }, 200);
    } catch (error) {
      console.error('[App] Error in refreshImage:', error);
    }
  }, [Wrapper, createScreenshotHash, processBankStatement]);

  // Auto-show permission dialogs sequentially
  const requestAllPermissions = useCallback(async () => {
    if (permissionCheckInProgressRef.current) {
      console.log('[App] Permission check already in progress');
      return;
    }

    // Ensure Wrapper is ready before checking permissions
    if (!Wrapper || !Wrapper.hasOverlayPermission) {
      console.log('[App] Wrapper not ready, retrying in 500ms...');
      setTimeout(() => {
        permissionCheckInProgressRef.current = false;
        requestAllPermissions();
      }, 500);
      return;
    }

    permissionCheckInProgressRef.current = true;

    try {
      console.log('[App] Starting auto permission dialog flow...');

      // 1. Auto-show Notification Permission Dialog
      console.log('[App] Checking notification permission...');
      const hasNotification = await Wrapper.hasNotificationPermission?.();
      if (!hasNotification) {
        setShowNotificationDialog(true);
        return;
      }

      // 2. Auto-show Storage Permission Dialog
      console.log('[App] Checking storage permission...');
      const hasStorage = await Wrapper.hasStoragePermission?.();
      if (!hasStorage) {
        setShowStorageDialog(true);
        return;
      }

      // 3. Auto-show Overlay Permission Dialog
      console.log('[App] Checking overlay permission...');
      const hasOverlay = await Wrapper.hasOverlayPermission();
      if (!hasOverlay) {
        setShowOverlayDialog(true);
        return;
      }

      // 4. Auto-show Usage Stats Permission Dialog
      console.log('[App] Checking usage stats permission...');
      const hasUsageStats = await Wrapper.hasUsageStatsPermission?.();
      if (!hasUsageStats) {
        setShowUsageStatsDialog(true);
        return;
      }

      // 5. Auto-show Accessibility Permission Dialog
      console.log('[App] Checking accessibility permission...');
      const hasAccessibility = await Wrapper.hasAccessibilityPermission?.();
      if (!hasAccessibility) {
        setShowAccessibilityDialog(true);
        return;
      }

      // 6. Auto-show DND Permission Dialog (optional)
      console.log('[App] Checking DND permission...');
      const hasDnd = await Wrapper.hasDndPermission?.();
      if (!hasDnd) {
        setShowDndDialog(true);
        return;
      }

      // 7. Auto-show Camera Permission Dialog
      console.log('[App] Checking camera permission...');
      const hasCamera = await Wrapper.hasCameraPermission?.();
      if (!hasCamera) {
        setShowCameraDialog(true);
        return;
      }

      // All permissions granted
      console.log('[App] All permissions granted!');
      setPermissionsGranted(true);

      // Start overlay service
      if (!overlayRunning) {
        console.log('[App] Starting overlay service...');
        Wrapper.startOverlay?.();
        Wrapper.enableWakeLock?.();
        setTimeout(refreshStatus, 1000);
      }
    } catch (error) {
      console.error('[App] Permission flow error:', error);
    } finally {
      permissionCheckInProgressRef.current = false;
    }
  }, [Wrapper, overlayRunning, refreshStatus]);

  // Setup listeners and initialize
  useEffect(() => {
    console.log('[App] Initializing app...');

    refreshStatus();
    refreshImage();

    const emitter = new NativeEventEmitter(Wrapper);
    const captureSubscription = emitter.addListener(
      'CAPTURE_UPDATED',
      (path: string) => {
        console.log('[App] 📸 CAPTURE_UPDATED EVENT:', path);

        // Show capturing indicator
        setIsCapturing(true);

        // IMMEDIATE image update (no delay) - force new timestamp
        if (path) {
          const timestamp = Date.now();
          const newImagePath = `file://${path}?cache=${timestamp}`;
          console.log('[App] 🚀 INSTANT Image update:', newImagePath);
          setImagePath(newImagePath);
          // Force re-render by updating state twice if needed
          setTimeout(() => {
            setImagePath(`file://${path}?cache=${timestamp}`);
            setIsCapturing(false); // Hide indicator after image loaded
          }, 50);
        }

        // Then handle OCR and processing (slight delay for OCR to complete)
        setTimeout(refreshImage, 200);
      },
    );

    const appStateSubscription = AppState.addEventListener('change', state => {
      if (state === 'active') {
        console.log('[App] App became active, refreshing status...');
        refreshStatus();
        // Auto-continue permission flow when returning from settings
        if (!permissionsGranted) {
          setTimeout(() => {
            permissionCheckInProgressRef.current = false;
            requestAllPermissions();
          }, 500);
        }
      }
    });

    // Auto-permission flow - no manual intervention needed

    return () => {
      captureSubscription.remove();
      appStateSubscription.remove();
      try {
        Wrapper.disableWakeLock?.();
      } catch (error) {
        console.log('[App] Cleanup error:', error);
      }
    };
  }, [
    Wrapper,
    refreshStatus,
    refreshImage,
    permissionsGranted,
    requestAllPermissions,
  ]);

  // Auto-request permissions immediately on mount (runs only once)
  useEffect(() => {
    // Only run once on initial mount
    if (hasRequestedPermissionsOnMount.current) {
      return;
    }

    hasRequestedPermissionsOnMount.current = true;
    console.log('[App] Starting permission flow immediately on mount...');

    // Start permission flow immediately and also with a timer as backup
    console.log('[App] Triggering permission flow immediately...');
    requestAllPermissions();
    
    const timer = setTimeout(() => {
      console.log('[App] Backup permission flow trigger...');
      requestAllPermissions();
    }, 1000); // Backup trigger

    return () => clearTimeout(timer);
  }, [requestAllPermissions]);

  // Additional effect to ensure permissions are requested if not already done
  useEffect(() => {
    const checkAndRequestPermissions = () => {
      if (!permissionCheckInProgressRef.current && !permissionsGranted) {
        console.log('[App] Auto-requesting permissions...');
        requestAllPermissions();
      }
    };

    // Check after 2 seconds if permissions haven't been granted
    const timer = setTimeout(checkAndRequestPermissions, 2000);
    return () => clearTimeout(timer);
  }, [permissionsGranted, requestAllPermissions]);

  return (
    <ScrollView
      style={styles.container}
      contentContainerStyle={styles.contentContainer}
    >
      <Text style={styles.title}>📸 Bank Statement Capture</Text>

      <View style={styles.statusCard}>
        <Text style={styles.statusTitle}>Service Status</Text>
        <Text style={styles.statusText}>
          Overlay: {overlayRunning ? '✅ Running' : '⏸ Stopped'}
        </Text>
        <Text style={styles.statusText}>
          Capture: {captureRunning ? '🔴 Recording' : '⏸ Stopped'}
        </Text>
        <Text style={styles.statusText}>
          Interval: {currentIntervalRef.current / 1000}s
        </Text>
        <Text style={styles.statusText}>
          Same Content: {sameContentCounterRef.current}/3
        </Text>
      </View>

      <View style={styles.infoCard}>
        <Text style={styles.infoTitle}>ℹ️ How to Use</Text>
        <Text style={styles.infoText}>
          1. Grant all required permissions when prompted
        </Text>
        <Text style={styles.infoText}>
          2. Use the floating button to start screen capture
        </Text>
        <Text style={styles.infoText}>
          3. Choose capture mode (entire screen, specific app, or recent app)
        </Text>
        <Text style={styles.infoText}>
          4. Screenshots are captured every 10 seconds
        </Text>
        <Text style={styles.infoText}>
          5. If content is the same, interval switches to 5 seconds
        </Text>
        <Text style={styles.infoText}>
          6. After 3 same screenshots, auto-refresh is triggered
        </Text>
      </View>

      {!hasUsageStatsPermission && overlayRunning && (
        <View style={styles.warningCard}>
          <Text style={styles.warningTitle}>⚠️ Usage Access Missing</Text>
          <Text style={styles.warningText}>
            App-specific capture requires usage access permission. Please grant
            it when prompted.
          </Text>
        </View>
      )}

      {!hasAccessibilityPermission && overlayRunning && (
        <View style={styles.warningCard}>
          <Text style={styles.warningTitle}>⚠️ Accessibility Missing</Text>
          <Text style={styles.warningText}>
            Auto-refresh requires accessibility permission. Please grant it when
            prompted.
          </Text>
        </View>
      )}

      <View style={styles.screenshotSection}>
        <View style={styles.screenshotHeader}>
          <Text style={styles.sectionTitle}>Latest Screenshot</Text>
          {isCapturing && (
            <View style={styles.capturingBadge}>
              <Text style={styles.capturingText}>📸 Capturing...</Text>
            </View>
          )}
        </View>
        {imagePath ? (
          <Image
            key={imagePath}
            source={{
              uri: imagePath.startsWith('file://')
                ? imagePath
                : `file://${imagePath}`,
              cache: 'reload',
            }}
            style={styles.preview}
            resizeMode="contain"
            onLoad={() => {
              console.log('[App] ✅ Image loaded successfully:', imagePath);
              setIsCapturing(false);
            }}
            onError={error => {
              console.error('[App] ❌ Image load error:', error);
              setIsCapturing(false);
            }}
          />
        ) : (
          <View style={styles.placeholderContainer}>
            <Text style={styles.placeholderText}>
              {captureRunning
                ? '⏳ Waiting for first capture...'
                : '▶️ Start capture to see screenshots'}
            </Text>
          </View>
        )}
      </View>

      {ocrText && (
        <View style={styles.ocrSection}>
          <Text style={styles.sectionTitle}>
            Extracted Text ({ocrText.length} chars)
          </Text>
          <ScrollView style={styles.ocrScrollView} nestedScrollEnabled>
            <Text style={styles.ocrText}>{ocrText}</Text>
          </ScrollView>
        </View>
      )}

      {processingStatus && (
        <View style={styles.processingCard}>
          <Text style={styles.sectionTitle}>Processing Status</Text>
          <Text style={styles.processingText}>{processingStatus}</Text>
        </View>
      )}

      {processedData && (
        <View style={styles.successCard}>
          <Text style={styles.sectionTitle}>✅ Processed Data</Text>
          <Text style={styles.dataText}>
            Account: {processedData.accountNumber || 'N/A'}
          </Text>
          <Text style={styles.dataText}>
            Bank: {processedData.branch || 'N/A'}
          </Text>
          <Text style={styles.dataText}>
            Transactions: {processedData.txnData?.length || 0}
          </Text>
          <Text style={styles.dataText}>
            Date Range: {processedData.fromDate || 'N/A'} to{' '}
            {processedData.toDate || 'N/A'}
          </Text>
        </View>
      )}

      <View style={styles.buttonSection}>
        <TouchableOpacity
          style={[styles.button, styles.secondaryButton]}
          onPress={refreshStatus}
        >
          <Text style={styles.buttonText}>🔄 Refresh Status</Text>
        </TouchableOpacity>
      </View>

      <View style={styles.footerSection}>
        <Text style={styles.footerText}>
          💡 Use the floating button to control screen capture
        </Text>
        <Text style={styles.footerNote}>
          {captureRunning
            ? 'Tap floating button to stop capture'
            : 'Tap floating button to start capture'}
        </Text>
      </View>
      
      {/* Auto-permission dialogs with Allow/Deny buttons */}
      <PermissionDialog
        visible={showNotificationDialog}
        title="Notification Permission"
        message="Allow notifications to receive capture status updates and important alerts."
        allowText="Allow"
        denyText="Deny"
        icon="🔔"
        onAllow={() => {
          setShowNotificationDialog(false);
          console.log('[App] User granted notification permission');
          Wrapper.requestNotificationPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 1000);
        }}
        onDeny={() => {
          setShowNotificationDialog(false);
          console.log('[App] User denied notification permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showStorageDialog}
        title="Storage Permission"
        message="Allow access to storage to save captured screenshots and process bank statements."
        allowText="Allow"
        denyText="Deny"
        icon="📁"
        onAllow={() => {
          setShowStorageDialog(false);
          console.log('[App] User granted storage permission');
          Wrapper.requestStoragePermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 1000);
        }}
        onDeny={() => {
          setShowStorageDialog(false);
          console.log('[App] User denied storage permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showOverlayDialog}
        title="Overlay Permission Required"
        message="This app needs overlay permission to show a floating control button for easy access."
        allowText="Allow"
        denyText="Deny"
        icon="📱"
        onAllow={() => {
          setShowOverlayDialog(false);
          console.log('[App] User granted overlay permission');
          Wrapper.requestOverlayPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 2000);
        }}
        onDeny={() => {
          setShowOverlayDialog(false);
          console.log('[App] User denied overlay permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showUsageStatsDialog}
        title="Usage Access Permission"
        message="Required for app-specific screen capture to detect which app is in the foreground."
        allowText="Allow"
        denyText="Deny"
        icon="📊"
        onAllow={() => {
          setShowUsageStatsDialog(false);
          console.log('[App] User granted usage stats permission');
          Wrapper.requestUsageStatsPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 2000);
        }}
        onDeny={() => {
          setShowUsageStatsDialog(false);
          console.log('[App] User denied usage stats permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showAccessibilityDialog}
        title="Accessibility Permission"
        message="Required for automatic screen refresh in apps like PhonePe to get the latest data."
        allowText="Allow"
        denyText="Deny"
        icon="♿"
        onAllow={() => {
          setShowAccessibilityDialog(false);
          console.log('[App] User granted accessibility permission');
          Wrapper.requestAccessibilityPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 2000);
        }}
        onDeny={() => {
          setShowAccessibilityDialog(false);
          console.log('[App] User denied accessibility permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showDndDialog}
        title="Do Not Disturb"
        message="Enable Do Not Disturb to reduce interruptions during capture. You can skip this if you prefer."
        allowText="Allow"
        denyText="Skip"
        icon="🔕"
        onAllow={() => {
          setShowDndDialog(false);
          console.log('[App] User enabled DND permission');
          Wrapper.requestDndPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after enabling
          setTimeout(() => requestAllPermissions(), 2000);
        }}
        onDeny={() => {
          setShowDndDialog(false);
          console.log('[App] User skipped DND permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if skipped
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
      
      <PermissionDialog
        visible={showCameraDialog}
        title="Camera Permission"
        message="Allow camera access for advanced capture features and document scanning."
        allowText="Allow"
        denyText="Deny"
        icon="📷"
        onAllow={() => {
          setShowCameraDialog(false);
          console.log('[App] User granted camera permission');
          Wrapper.requestCameraPermission?.();
          permissionCheckInProgressRef.current = false;
          // Continue to next step after granting
          setTimeout(() => requestAllPermissions(), 1000);
        }}
        onDeny={() => {
          setShowCameraDialog(false);
          console.log('[App] User denied camera permission');
          permissionCheckInProgressRef.current = false;
          // Continue to next step even if denied
          setTimeout(() => requestAllPermissions(), 300);
        }}
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  mainContainer: {
    flex: 1,
    backgroundColor: '#f5f5f5',
  },
  container: {
    flex: 1,
    backgroundColor: '#f5f5f5',
  },
  contentContainer: {
    padding: 16,
    paddingBottom: 32,
  },
  title: {
    fontSize: 24,
    fontWeight: '700',
    color: '#1a1a1a',
    textAlign: 'center',
    marginBottom: 16,
  },
  statusCard: {
    backgroundColor: '#fff',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.1,
    shadowRadius: 4,
    elevation: 3,
  },
  statusTitle: {
    fontSize: 16,
    fontWeight: '600',
    color: '#333',
    marginBottom: 8,
  },
  statusText: {
    fontSize: 14,
    color: '#666',
    marginBottom: 4,
  },
  infoCard: {
    backgroundColor: '#e3f2fd',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
  },
  infoTitle: {
    fontSize: 16,
    fontWeight: '600',
    color: '#1565c0',
    marginBottom: 8,
  },
  infoText: {
    fontSize: 13,
    color: '#1976d2',
    marginBottom: 4,
    lineHeight: 18,
  },
  warningCard: {
    backgroundColor: '#fff3cd',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
    borderWidth: 1,
    borderColor: '#ffc107',
  },
  warningTitle: {
    fontSize: 15,
    fontWeight: '600',
    color: '#856404',
    marginBottom: 6,
  },
  warningText: {
    fontSize: 13,
    color: '#856404',
    lineHeight: 18,
  },
  screenshotSection: {
    backgroundColor: '#fff',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.1,
    shadowRadius: 4,
    elevation: 3,
  },
  screenshotHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: 12,
  },
  sectionTitle: {
    fontSize: 16,
    fontWeight: '600',
    color: '#333',
  },
  capturingBadge: {
    backgroundColor: '#4CAF50',
    paddingHorizontal: 12,
    paddingVertical: 4,
    borderRadius: 12,
  },
  capturingText: {
    fontSize: 12,
    fontWeight: '600',
    color: '#fff',
  },
  preview: {
    width: '100%',
    height: 400,
    backgroundColor: '#f0f0f0',
    borderRadius: 8,
  },
  placeholderContainer: {
    width: '100%',
    height: 400,
    backgroundColor: '#f0f0f0',
    borderRadius: 8,
    justifyContent: 'center',
    alignItems: 'center',
  },
  placeholderText: {
    fontSize: 16,
    color: '#999',
    textAlign: 'center',
    fontStyle: 'italic',
  },
  ocrSection: {
    backgroundColor: '#fff',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.1,
    shadowRadius: 4,
    elevation: 3,
  },
  ocrScrollView: {
    maxHeight: 200,
    backgroundColor: '#f9f9f9',
    borderRadius: 8,
    padding: 12,
  },
  ocrText: {
    fontSize: 12,
    color: '#333',
    lineHeight: 18,
  },
  processingCard: {
    backgroundColor: '#fff3e0',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
  },
  processingText: {
    fontSize: 14,
    color: '#e65100',
    lineHeight: 20,
  },
  successCard: {
    backgroundColor: '#e8f5e9',
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
  },
  dataText: {
    fontSize: 14,
    color: '#2e7d32',
    marginBottom: 4,
  },
  buttonSection: {
    marginTop: 8,
    marginBottom: 12,
  },
  button: {
    borderRadius: 8,
    padding: 14,
    marginBottom: 10,
    alignItems: 'center',
  },
  primaryButton: {
    backgroundColor: '#2196f3',
  },
  secondaryButton: {
    backgroundColor: '#757575',
  },
  buttonText: {
    fontSize: 16,
    fontWeight: '600',
    color: '#fff',
  },
  footerSection: {
    alignItems: 'center',
    marginTop: 8,
  },
  footerText: {
    fontSize: 14,
    color: '#666',
    textAlign: 'center',
    marginBottom: 4,
  },
  footerNote: {
    fontSize: 12,
    color: '#999',
    textAlign: 'center',
    fontStyle: 'italic',
  },
});

export default App;
