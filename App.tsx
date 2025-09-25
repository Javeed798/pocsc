/**
 * Sample React Native App
 * https://github.com/facebook/react-native
 *
 * @format
 */

import React, {useCallback, useEffect, useMemo, useState} from 'react';
import {NativeModules, StatusBar, StyleSheet, Text, TouchableOpacity, useColorScheme, View, Alert, Image, PermissionsAndroid, Platform, ScrollView, NativeEventEmitter} from 'react-native';
import {SafeAreaProvider, useSafeAreaInsets} from 'react-native-safe-area-context';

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
  const {Wrapper} = NativeModules as any;
  const [overlayRunning, setOverlayRunning] = useState<boolean>(false);
  const [captureRunning, setCaptureRunning] = useState<boolean>(false);
  const [imagePath, setImagePath] = useState<string | null>(null);
  const [ocrText, setOcrText] = useState<string>("");

  const refreshStatus = useCallback(async () => {
    try {
      const [o, c] = await Promise.all([
        Wrapper.isOverlayRunning?.(),
        Wrapper.isCaptureRunning?.()
      ]);
      setOverlayRunning(!!o);
      setCaptureRunning(!!c);
    } catch {}
  }, [Wrapper]);

  const refreshImage = useCallback(async () => {
    try {
      const p = await Wrapper.getLatestCapturePath?.();
      if (p) setImagePath(p + `?t=${Date.now()}`);
      const t = await Wrapper.getLastExtractedText?.();
      if (typeof t === 'string') setOcrText(t);
    } catch {}
  }, [Wrapper]);

  useEffect(() => {
    // Android 13+ notifications permission for foreground service visibility
    (async () => {
      if (Platform.OS === 'android' && Platform.Version >= 33) {
        try {
          await PermissionsAndroid.request?.(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS as any);
        } catch {}
      }
    })();
    refreshStatus();
    refreshImage();
    const emitter = new NativeEventEmitter(Wrapper);
    const sub = emitter.addListener('CAPTURE_UPDATED', (_path: string) => {
      refreshImage();
    });
    return () => {
      sub.remove();
    };
  }, [refreshStatus, refreshImage]);

  const onToggleOverlay = useCallback(async () => {
    const granted = await Wrapper.hasOverlayPermission();
    if (!granted) {
      Alert.alert('Permission required', 'Allow display over other apps to show overlay', [
        {text: 'Cancel', style: 'cancel'},
        {text: 'Open Settings', onPress: () => Wrapper.requestOverlayPermission?.()}
      ]);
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
    <ScrollView style={[styles.container, {paddingTop: insets.top, paddingBottom: insets.bottom}]}>      
      <Text style={styles.title}>Capture Demo</Text>
      <TouchableOpacity style={[styles.roundButton, overlayRunning ? styles.stop : styles.start]} onPress={onToggleOverlay}>
        <Text style={styles.buttonText}>{overlayRunning ? 'Stop Overlay' : 'Start Overlay'}</Text>
      </TouchableOpacity>

      <View style={{height: 16}} />
      <TouchableOpacity style={[styles.roundButton, captureRunning ? styles.stop : styles.start]} onPress={onToggleCapture}>
        <Text style={styles.buttonText}>{captureRunning ? 'Stop Capture' : 'Start Capture'}</Text>
      </TouchableOpacity>
      <View style={{height: 12}} />
      <Text>Status: Overlay {overlayRunning ? 'ON' : 'OFF'} | Capture {captureRunning ? 'ON' : 'OFF'}</Text>
      <View style={{height: 16}} />
      {imagePath ? (
        <Image source={{uri: 'file://' + imagePath}} style={styles.preview} resizeMode="contain" />
      ) : (
        <Text>No image yet</Text>
      )}
      
      {!!ocrText && (
        <View style={{marginTop: 12}}>
          <Text style={{fontWeight: '600'}}>Extracted Text:</Text>
          <Text style={{fontSize: 14, color: '#333'}}>{ocrText}</Text>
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
  },
  roundButton: {
    backgroundColor: '#1e88e5',
    paddingVertical: 16,
    paddingHorizontal: 24,
    borderRadius: 28,
    alignSelf: 'flex-start',
  },
  start: { backgroundColor: '#1e88e5' },
  stop: { backgroundColor: '#d32f2f' },
  buttonText: {
    color: '#fff',
    fontWeight: '700',
  },
  preview: {
    width: '100%',
    height: 360,
    backgroundColor: '#eee',
    borderRadius: 12,
  },
});

export default App;
