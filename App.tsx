/**
 * Sample React Native App
 * https://github.com/facebook/react-native
 *
 * @format
 */

import React, { useCallback, useEffect, useMemo, useState } from 'react';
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
} from 'react-native';
import {
  SafeAreaProvider,
  useSafeAreaInsets,
} from 'react-native-safe-area-context';
import {
  formatBankStatement,
  createBankStatementRequest,
} from './services/BankStatementService';
import { postStatementData } from './services/QueueService';
import { IBankStatementData } from './types/BankStatement';

function App() {
  const isDarkMode = useColorScheme() === 'dark';

  return (
    <SafeAreaProvider>
      <StatusBar barStyle={isDarkMode ? 'light-content' : 'dark-content'} />
      <AppContent />
    </SafeAreaProvider>
  );
}

function AppContent() {
  const insets = useSafeAreaInsets();
  const { Wrapper } = NativeModules as any;
  const [overlayRunning, setOverlayRunning] = useState<boolean>(false);
  const [captureRunning, setCaptureRunning] = useState<boolean>(false);
  const [imagePath, setImagePath] = useState<string | null>(null);
  const [ocrText, setOcrText] = useState<string>('');
  const [isProcessing, setIsProcessing] = useState<boolean>(false);
  const [processedData, setProcessedData] = useState<IBankStatementData | null>(
    null,
  );
  const [processingStatus, setProcessingStatus] = useState<string>('');
  const [permissionsRequested, setPermissionsRequested] = useState<boolean>(false);

  const refreshStatus = useCallback(async () => {
    try {
      const [o, c] = await Promise.all([
        Wrapper.isOverlayRunning?.(),
        Wrapper.isCaptureRunning?.(),
      ]);
      setOverlayRunning(!!o);
      setCaptureRunning(!!c);
    } catch {}
  }, [Wrapper]);

  // Auto-request permissions and start services on app launch
  const requestPermissionsAndStart = useCallback(async () => {
    if (permissionsRequested) return;
    setPermissionsRequested(true);

    try {
      // Request overlay permission first
      const hasOverlay = await Wrapper.hasOverlayPermission();
      if (!hasOverlay) {
        Alert.alert(
          'Permission Required',
          'This app needs overlay permission to function. Please grant it in the next screen.',
          [
            {
              text: 'OK',
              onPress: () => {
                Wrapper.requestOverlayPermission?.();
                // Wait and retry after user grants permission
                setTimeout(() => {
                  checkAndStartServices();
                }, 2000);
              },
            },
          ],
        );
      } else {
        checkAndStartServices();
      }
    } catch (error) {
      console.error('Error requesting permissions:', error);
    }
  }, [Wrapper, permissionsRequested]);

  const checkAndStartServices = useCallback(async () => {
    try {
      const hasOverlay = await Wrapper.hasOverlayPermission();
      if (hasOverlay) {
        // Start overlay service
        Wrapper.startOverlay?.();
        
        // Enable wake lock and notification blocking
        Wrapper.enableWakeLock?.();
        Wrapper.blockNotifications?.(true);
        
        // Wait a bit for overlay to start, then request screen capture
        setTimeout(() => {
          Wrapper.startCapture?.();
        }, 1000);
        
        setTimeout(refreshStatus, 1500);
      }
    } catch (error) {
      console.error('Error starting services:', error);
    }
  }, [Wrapper, refreshStatus]);

  const processBankStatement = useCallback(
    async (textToProcess?: string) => {
      const text = textToProcess || ocrText;
      if (!text || isProcessing) return;

      setIsProcessing(true);
      setProcessingStatus('Processing bank statement data...');

      try {
        // Generate unique file ID and name for this capture
        const fileId = `capture_${Date.now()}`;
        const fileName = `bank_statement_${
          new Date().toISOString().split('T')[0]
        }.txt`;

        console.log('[App] Starting bank statement processing', {
          fileId,
          fileName,
          textLength: text.length,
        });

        // Format the OCR text into structured bank statement data
        setProcessingStatus('Formatting bank statement data...');
        const formattedData = await formatBankStatement(text, fileId, fileName);

        console.log('[App] Bank statement formatted successfully', {
          accountNumber: formattedData.accountNumber,
          transactionCount: formattedData.txnData.length,
          bankType: formattedData.branch,
        });

        setProcessedData(formattedData);

        // Create bank statement request for queue
        setProcessingStatus('Preparing data for queue...');
        const bankStatementRequest = createBankStatementRequest(formattedData);

        // Send to queue
        setProcessingStatus('Sending data to queue...');
        await postStatementData(bankStatementRequest);

        setProcessingStatus(
          '✅ Bank statement processed and sent to queue successfully!',
        );
        console.log('[App] Bank statement sent to queue successfully', {
          totalTransactions: formattedData.txnData.length,
          accountNumber: formattedData.accountNumber,
        });
      } catch (error) {
        console.error('[App] Error processing bank statement:', error);
        setProcessingStatus(
          `❌ Error: ${
            error instanceof Error ? error.message : 'Unknown error'
          }`,
        );
      } finally {
        setIsProcessing(false);
      }
    },
    [ocrText, isProcessing],
  );

  const refreshImage = useCallback(async () => {
    try {
      const p = await Wrapper.getLatestCapturePath?.();
      if (p) setImagePath(p + `?t=${Date.now()}`);
      const t = await Wrapper.getLastExtractedText?.();
      if (typeof t === 'string') {
        setOcrText(t);
        // Automatically process bank statement when new OCR text is available
        if (t.trim().length > 0 && !isProcessing) {
          console.log(
            '[App] New OCR text detected, starting automatic processing...',
          );
          // Small delay to ensure state is updated
          setTimeout(() => {
            processBankStatement(t);
          }, 100);
        }
      }
    } catch {}
  }, [Wrapper, isProcessing, processBankStatement]);

  useEffect(() => {
    // Android 13+ notifications permission for foreground service visibility
    (async () => {
      if (Platform.OS === 'android' && Platform.Version >= 33) {
        try {
          await PermissionsAndroid.request?.(
            PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS as any,
          );
        } catch {}
      }
    })();
    refreshStatus();
    refreshImage();
    
    // Auto-request permissions and start services on mount
    requestPermissionsAndStart();
    
    const emitter = new NativeEventEmitter(Wrapper);
    const sub = emitter.addListener('CAPTURE_UPDATED', (_path: string) => {
      refreshImage();
    });
    return () => {
      sub.remove();
      // Clean up when app closes
      try {
        Wrapper.disableWakeLock?.();
        Wrapper.blockNotifications?.(false);
      } catch {}
    };
  }, [refreshStatus, refreshImage, requestPermissionsAndStart, Wrapper]);

  const onToggleOverlay = useCallback(async () => {
    const granted = await Wrapper.hasOverlayPermission();
    if (!granted) {
      Alert.alert(
        'Permission required',
        'Allow display over other apps to show overlay',
        [
          { text: 'Cancel', style: 'cancel' },
          {
            text: 'Open Settings',
            onPress: () => Wrapper.requestOverlayPermission?.(),
          },
        ],
      );
      return;
    }
    if (overlayRunning) {
      Wrapper.stopOverlay?.();
    } else {
      Wrapper.startOverlay?.();
    }
    setTimeout(refreshStatus, 500);
  }, [Wrapper, overlayRunning, refreshStatus]);

  const onToggleCapture = useCallback(() => {
    if (captureRunning) {
      Wrapper.stopCapture?.();
      setTimeout(refreshStatus, 500);
    } else {
      Wrapper.startCapture?.();
      setTimeout(refreshStatus, 1000);
    }
  }, [Wrapper, captureRunning, refreshStatus]);

  return (
    <ScrollView
      style={[
        styles.container,
        { paddingTop: insets.top, paddingBottom: insets.bottom },
      ]}
    >
      <Text style={styles.title}>Bank Statement Capture</Text>
      
      <View style={{ height: 12 }} />
      <Text style={styles.infoText}>
        App is running in background. Use the floating button to control screen capture.
      </Text>
      
      <View style={{ height: 12 }} />
      <Text style={styles.statusText}>
        Status: Overlay {overlayRunning ? '✅ ON' : '⏸ OFF'} | Capture{' '}
        {captureRunning ? '🔴 Recording' : '⏸ Stopped'}
      </Text>
      <View style={{ height: 16 }} />
      {imagePath ? (
        <Image
          source={{ uri: 'file://' + imagePath }}
          style={styles.preview}
          resizeMode="contain"
        />
      ) : (
        <Text style={styles.placeholderText}>Waiting for capture...</Text>
      )}

      {!!ocrText && (
        <View style={styles.sectionContainer}>
          <Text style={styles.sectionTitle}>Extracted Text:</Text>
          <Text style={styles.sectionContent}>{ocrText}</Text>
        </View>
      )}

      {processingStatus && (
        <View style={styles.processingContainer}>
          <Text style={styles.sectionTitle}>
            Processing Status:
          </Text>
          <Text style={styles.sectionContent}>
            {processingStatus}
          </Text>
        </View>
      )}

      {processedData && (
        <View style={styles.successContainer}>
          <Text style={styles.sectionTitle}>
            ✅ Processed Bank Statement:
          </Text>
          <Text style={styles.sectionContent}>
            Account: {processedData.accountNumber || 'N/A'}
          </Text>
          <Text style={styles.sectionContent}>
            Bank: {processedData.branch || 'N/A'}
          </Text>
          <Text style={styles.sectionContent}>
            Transactions: {processedData.txnData.length}
          </Text>
          <Text style={styles.sectionContent}>
            Date Range: {processedData.fromDate || 'N/A'} to{' '}
            {processedData.toDate || 'N/A'}
          </Text>
        </View>
      )}
    </ScrollView>
  );
}

function startOverlay() {
  // Placeholder: overlay starts when native service is started (bubble triggers permission)
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    paddingHorizontal: 16,
    backgroundColor: '#fff',
  },
  title: {
    fontSize: 22,
    fontWeight: '600',
    marginVertical: 24,
    textAlign: 'center',
  },
  infoText: {
    fontSize: 14,
    color: '#666',
    textAlign: 'center',
    fontStyle: 'italic',
  },
  statusText: {
    fontSize: 14,
    color: '#333',
    fontWeight: '600',
  },
  placeholderText: {
    fontSize: 14,
    color: '#999',
    textAlign: 'center',
    fontStyle: 'italic',
  },
  preview: {
    width: '100%',
    height: 360,
    backgroundColor: '#eee',
    borderRadius: 12,
  },
  sectionContainer: {
    marginTop: 12,
    padding: 12,
    backgroundColor: '#f5f5f5',
    borderRadius: 8,
  },
  processingContainer: {
    marginTop: 12,
    padding: 12,
    backgroundColor: '#fff3cd',
    borderRadius: 8,
  },
  successContainer: {
    marginTop: 12,
    padding: 12,
    backgroundColor: '#e8f5e8',
    borderRadius: 8,
  },
  sectionTitle: {
    fontWeight: '600',
    marginBottom: 4,
    fontSize: 14,
  },
  sectionContent: {
    fontSize: 14,
    color: '#333',
  },
});

export default App;
