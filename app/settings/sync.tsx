/**
 * Settings → Sync (D82, D84): sign in with Google, sync status, "Sync now", the signed-in phones
 * (sign another one out), and signing this phone out.
 */
import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { showAlert } from '@/components/dialogs';

import { Banner } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { useNow } from '@/hooks/useNow';
import { formatLastSynced, type SignedInDevice } from '@/lib/syncApi';
import {
  listDevices,
  revokeDevice,
  signIn,
  signOut,
  syncNow,
  useSyncState,
} from '@/sync/syncService';

const shortDate = (iso: string | null) => {
  if (!iso) return 'never';
  const d = new Date(iso);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${p(d.getDate())}/${p(d.getMonth() + 1)} ${p(d.getHours())}:${p(d.getMinutes())}`;
};

export default function SyncSettingsScreen() {
  const sync = useSyncState();
  const now = useNow();
  const [busy, setBusy] = useState<'signin' | 'signout' | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [devices, setDevices] = useState<SignedInDevice[] | null>(null);

  const refreshDevices = useCallback(() => {
    if (!sync.signedIn) return setDevices(null);
    listDevices()
      .then(setDevices)
      .catch(() => setDevices(null));
  }, [sync.signedIn]);

  useFocusEffect(refreshDevices);

  async function onSignIn() {
    setBusy('signin');
    setMessage(null);
    const error = await signIn();
    setBusy(null);
    if (error) setMessage(error);
  }

  function onSignOut() {
    showAlert(
      'Sign out this phone?',
      'It stops syncing. Everything already on this phone stays here; sign in again any time to catch up.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Sign out',
          style: 'destructive',
          onPress: async () => {
            setBusy('signout');
            await signOut();
            setBusy(null);
          },
        },
      ],
    );
  }

  function onRevoke(d: SignedInDevice) {
    showAlert(
      `Sign out ${d.device}?`,
      'That phone stops syncing until it signs in again. Its data stays on it.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Sign out',
          style: 'destructive',
          onPress: () => {
            revokeDevice(d.id)
              .then(refreshDevices)
              .catch((e: Error) => setMessage(e.message));
          },
        },
      ],
    );
  }

  if (!sync.signedIn) {
    return (
      <ScrollView contentContainerStyle={styles.container}>
        <SettingsGroup
          title="Sync between phones"
          footer="Sign in with the same Google account on both phones. Receipts, items, categories and store names then stay the same on both. Receipt photos stay on the phone that took them."
        >
          <SettingsRow
            icon="login"
            title="Sign in with Google"
            subtitle="Only the owner's account is allowed"
            chevron={false}
            busy={busy === 'signin'}
            onPress={onSignIn}
          />
        </SettingsGroup>
        {(message || sync.lastError) && <Banner tone="error">{message ?? sync.lastError}</Banner>}
      </ScrollView>
    );
  }

  const status = sync.running ? 'Syncing…' : formatLastSynced(sync.lastSyncedAt, now);

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <SettingsGroup title="Account">
        <SettingsRow
          icon="account_circle"
          title={sync.email ?? 'Signed in'}
          subtitle={sync.device ?? ''}
        />
      </SettingsGroup>

      <SettingsGroup
        title="Status"
        footer="Syncs on its own when the app opens, a few seconds after changes, and every 5 minutes while open."
      >
        <SettingsRow
          icon="sync"
          title="Sync now"
          subtitle={status}
          subtitleTone={sync.lastError ? 'warn' : 'muted'}
          chevron={false}
          busy={sync.running}
          onPress={() => void syncNow().then(refreshDevices)}
        />
      </SettingsGroup>

      {sync.lastError && <Banner tone="warn">{sync.lastError}</Banner>}
      {message && <Banner tone="error">{message}</Banner>}

      {devices && devices.length > 0 && (
        <SettingsGroup
          title="Signed-in phones"
          footer="Tap another phone to sign it out (for example a lost phone)."
        >
          {devices.map((d) => (
            <SettingsRow
              key={d.id}
              icon="smartphone"
              title={d.current ? `${d.device} (this phone)` : d.device}
              subtitle={`Signed in ${shortDate(d.createdAt)} · last sync ${shortDate(d.lastUsed)}`}
              chevron={false}
              onPress={d.current ? undefined : () => onRevoke(d)}
            />
          ))}
        </SettingsGroup>
      )}

      <SettingsGroup>
        <SettingsRow
          icon="logout"
          title="Sign out this phone"
          danger
          chevron={false}
          busy={busy === 'signout'}
          onPress={onSignOut}
        />
      </SettingsGroup>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 24 },
});
