/**
 * Settings → Notifications → Daily total (D98): switch the evening notification with the day's
 * total on or off, change its time (in-app time picker, D97), and send a test.
 */
import { useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { openTimePicker } from '@/components/dialogs';
import { Banner } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { formatClock } from '@/lib/calendar';
import { formatAmount } from '@/lib/money';
import { requestNotificationPermission } from '@/notifications/dailyTotal';

import {
  dailyTotalAvailable,
  exactAlarmsAllowed,
  getDailyTotalSettings,
  notificationsAllowed,
  openNotificationSettings,
  setDailyTotalSettings,
  showDailyTotalNow,
} from '../../modules/daily-total/src';

export default function DailyTotalSettingsScreen() {
  const [settings, setSettings] = useState(getDailyTotalSettings);
  const [allowed, setAllowed] = useState(notificationsAllowed);
  const [exact, setExact] = useState(exactAlarmsAllowed);
  const [message, setMessage] = useState<{ tone: 'ok' | 'error'; text: string } | null>(null);

  // Coming back from Android's notification settings: read the switches again.
  useFocusEffect(
    useCallback(() => {
      setSettings(getDailyTotalSettings());
      setAllowed(notificationsAllowed());
      setExact(exactAlarmsAllowed());
    }, []),
  );

  if (!dailyTotalAvailable) {
    return (
      <ScrollView contentContainerStyle={styles.container}>
        <Banner tone="error">This build of Snap Spend has no daily total notification.</Banner>
      </ScrollView>
    );
  }

  const time = formatClock(settings.hour, settings.minute);

  async function toggle() {
    const enabled = !settings.enabled;
    setSettings(setDailyTotalSettings(enabled, settings.hour, settings.minute));
    setMessage(null);
    if (enabled && !notificationsAllowed()) {
      await requestNotificationPermission().catch(() => false);
      setAllowed(notificationsAllowed());
    }
  }

  function changeTime() {
    openTimePicker({
      hour: settings.hour,
      minute: settings.minute,
      title: 'Daily total at',
      onPick: (hour, minute) => {
        setSettings(setDailyTotalSettings(settings.enabled, hour, minute));
        setMessage({
          tone: 'ok',
          text: `The daily total now comes at ${formatClock(hour, minute)}.`,
        });
      },
    });
  }

  function sendTest() {
    if (!notificationsAllowed()) {
      setMessage({
        tone: 'error',
        text: 'Notifications are off for Snap Spend. Switch them on first.',
      });
      return;
    }
    try {
      const r = showDailyTotalNow();
      setMessage({
        tone: 'ok',
        text: r
          ? `Sent: today's total is ${formatAmount(r.total)} Ft. Check the notification shade.`
          : 'Sent.',
      });
    } catch (e) {
      setMessage({ tone: 'error', text: `Could not send it: ${(e as Error).message}` });
    }
  }

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <SettingsGroup
        title="Daily total"
        footer="Every day at this time Snap Spend shows the day's total spending, also when it is 0 Ft. Tap it to open that day on Home. It works while the app is closed."
      >
        <SettingsRow
          icon={settings.enabled ? 'notifications_active' : 'notifications_off'}
          title="Daily total notification"
          subtitle={settings.enabled ? `On, every day at ${time}` : 'Off'}
          subtitleTone={settings.enabled ? 'ok' : 'muted'}
          switchValue={settings.enabled}
          onPress={toggle}
        />
        <SettingsRow
          icon="schedule"
          title="Time"
          subtitle={time}
          disabled={!settings.enabled}
          onPress={changeTime}
        />
        <SettingsRow
          icon="send"
          title="Send a test now"
          subtitle="Shows today's total straight away"
          chevron={false}
          onPress={sendTest}
        />
      </SettingsGroup>

      {settings.enabled && !allowed && (
        <SettingsGroup footer="Android is blocking Snap Spend's notifications, so the daily total can't appear.">
          <SettingsRow
            icon="notifications_off"
            title="Notifications are off"
            subtitle="Tap to switch them on"
            subtitleTone="warn"
            onPress={openNotificationSettings}
          />
        </SettingsGroup>
      )}

      {settings.enabled && allowed && !exact && (
        <Banner tone="warn">
          Android doesn&apos;t allow exact alarms for Snap Spend, so the notification may come a few
          minutes late.
        </Banner>
      )}

      {message && <Banner tone={message.tone}>{message.text}</Banner>}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 24 },
});
