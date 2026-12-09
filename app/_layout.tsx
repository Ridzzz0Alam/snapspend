import { useMigrations } from 'drizzle-orm/expo-sqlite/migrator';
import {
  GoogleSans_400Regular,
  GoogleSans_500Medium,
  GoogleSans_600SemiBold,
  GoogleSans_700Bold,
} from '@expo-google-fonts/google-sans';
import { GoogleSansCode_400Regular } from '@expo-google-fonts/google-sans-code';
import { useFonts } from 'expo-font';
import { DarkTheme, DefaultTheme, Stack, ThemeProvider } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { useEffect } from 'react';
import { GestureHandlerRootView } from 'react-native-gesture-handler';
import 'react-native-reanimated';

import { db } from '@/db/client';
import migrations from '@/db/migrations/migrations';
import { addNewDefaultCategories } from '@/db/lists';
import { applyRetention } from '@/media/photoRetention';
import { startDailyTotal } from '@/notifications/dailyTotal';
import { startSync } from '@/sync/syncService';
import { startWalletImport } from '@/wallet/walletService';

import { DialogHost } from '@/components/dialogs';
import { ErrorScreen } from '@/components/ErrorScreen';
import { NotificationPopup } from '@/components/NotificationPopup';
import { ToastHost } from '@/components/Toast';
import { usePalette } from '@/components/ui';
import { useColorScheme } from '@/components/useColorScheme';
import { FONT } from '@/constants/fonts';

/** Navigation headers and tab labels in Google Sans (D58). */
const fonts = {
  regular: { fontFamily: FONT.regular, fontWeight: 'normal' },
  medium: { fontFamily: FONT.medium, fontWeight: 'normal' },
  bold: { fontFamily: FONT.bold, fontWeight: 'normal' },
  heavy: { fontFamily: FONT.bold, fontWeight: 'normal' },
} as const;

/** Any screen that throws while rendering shows a themed error page with Try again (ErrorScreen). */
export { AppErrorBoundary as ErrorBoundary } from '@/components/ErrorScreen';

export const unstable_settings = {
  anchor: '(tabs)',
};

// Prevent the splash screen from auto-hiding before asset loading is complete.
SplashScreen.preventAutoHideAsync();

export default function RootLayout() {
  const [loaded, error] = useFonts({
    GoogleSans_400Regular,
    GoogleSans_500Medium,
    GoogleSans_600SemiBold,
    GoogleSans_700Bold,
    GoogleSansCode_400Regular,
  });
  // Brings the SQLite schema up to date before any screen reads from it.
  const migration = useMigrations(db, migrations);
  const ready = loaded && (migration.success || !!migration.error);

  // Expo Router uses Error Boundaries to catch errors in the navigation tree.
  useEffect(() => {
    if (error) throw error;
  }, [error]);

  useEffect(() => {
    if (ready) {
      SplashScreen.hideAsync();
    }
  }, [ready]);

  if (!ready) {
    return null;
  }

  if (migration.error) {
    return (
      <ErrorScreen
        title="Database update failed"
        message="Snap Spend could not update its database, so it can't open safely. Nothing was deleted. Restart the app; if this keeps happening, send this message to the developer."
        detail={migration.error.message}
      />
    );
  }

  return <RootLayoutNav />;
}

function RootLayoutNav() {
  const colorScheme = useColorScheme();
  const c = usePalette();
  const navTheme = {
    ...(colorScheme === 'dark' ? DarkTheme : DefaultTheme),
    fonts,
    colors: {
      ...(colorScheme === 'dark' ? DarkTheme.colors : DefaultTheme.colors),
      background: c.canvas,
      card: c.card,
      text: c.text,
      border: c.border,
      primary: c.primary,
    },
  };

  // Photo retention (D74): once per launch, after the database is up to date. Never throws.
  useEffect(() => {
    applyRetention();
  }, []);

  // Non-shop categories (D113): added once to a category list from before them. Never throws.
  useEffect(() => {
    try {
      addNewDefaultCategories(db);
    } catch {
      // The list stays as it is; the owner can add them in Settings.
    }
  }, []);

  // Two-phone sync (D84): starts syncing in the background if this phone is signed in.
  useEffect(() => {
    startSync();
  }, []);

  // Google Wallet payments (D78, D94): import what the notification listener queued.
  useEffect(() => {
    startWalletImport();
  }, []);

  // Daily total notification (D98): keep its alarm set; on Android 13+ ask once to notify.
  useEffect(() => {
    startDailyTotal();
  }, []);

  return (
    <GestureHandlerRootView style={{ flex: 1 }}>
      <ThemeProvider value={navTheme}>
        <Stack>
          <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
          <Stack.Screen name="review/[jobId]" options={{ title: 'Review receipt' }} />
          <Stack.Screen name="expense/new" options={{ title: 'Add expense' }} />
          <Stack.Screen name="item/[key]" options={{ title: 'Price history' }} />
          <Stack.Screen name="receipt/[id]" options={{ title: 'Expense' }} />
          <Stack.Screen name="settings/appearance" options={{ title: 'Appearance' }} />
          <Stack.Screen name="settings/categories" options={{ title: 'Categories' }} />
          <Stack.Screen name="settings/stores" options={{ title: 'Store names' }} />
          <Stack.Screen name="settings/llm" options={{ title: 'LLM API' }} />
          <Stack.Screen name="settings/photos" options={{ title: 'Receipt photos' }} />
          <Stack.Screen name="settings/backup" options={{ title: 'Backup & export' }} />
          <Stack.Screen name="settings/developer" options={{ title: 'Developer tools' }} />
          <Stack.Screen name="settings/sync" options={{ title: 'Sync' }} />
          <Stack.Screen name="settings/wallet" options={{ title: 'Google Wallet' }} />
          <Stack.Screen name="settings/dailyTotal" options={{ title: 'Daily total' }} />
          <Stack.Screen name="notifications" options={{ title: 'Notifications' }} />
          <Stack.Screen name="wallet-match/[id]" options={{ title: 'Match a saved expense' }} />
          <Stack.Screen name="balance/index" options={{ title: 'Main balance' }} />
          <Stack.Screen name="transfers" options={{ title: 'Transfers' }} />
          <Stack.Screen name="wallet-cloud/[id]" options={{ title: 'From Cloud' }} />
          <Stack.Screen name="balance/entry" options={{ title: 'Set balance' }} />
        </Stack>
        {/* In-app popups, calendar and time picker (D97). */}
        <DialogHost />
        {/* New notifications pop up once, on the main tabs (D111). */}
        <NotificationPopup />
        <ToastHost />
      </ThemeProvider>
    </GestureHandlerRootView>
  );
}
