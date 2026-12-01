/**
 * Set balance / Add money (D105). Amount in whole forints, an optional note for money added, and
 * when it applies (now by default; date from the in-app calendar, time from the time picker).
 */
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { KeyboardAvoidingView, ScrollView, StyleSheet } from 'react-native';

import { openDatePicker, openTimePicker } from '@/components/dialogs';
import { Banner, Field } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { addBalanceEntry } from '@/db/balance';
import { db } from '@/db/client';
import { localMoment, parseForints } from '@/lib/balance';
import { formatClock } from '@/lib/calendar';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';

export default function BalanceEntryScreen() {
  const c = usePalette();
  const { kind: rawKind } = useLocalSearchParams<{ kind?: string }>();
  const kind = rawKind === 'add' ? 'add' : 'set';
  const now = new Date();
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [date, setDate] = useState(isoFromDate(now));
  const [time, setTime] = useState({ hour: now.getHours(), minute: now.getMinutes() });
  const [error, setError] = useState<string | null>(null);

  function save() {
    const value = parseForints(amount);
    if (value == null) return setError('Enter the amount in whole forints, for example 78000.');
    if (kind === 'add' && value <= 0) return setError('Enter the amount of money that came in.');
    const at = localMoment(date, formatClock(time.hour, time.minute));
    if (at > Date.now() + 60_000) return setError('The time can’t be in the future.');
    addBalanceEntry(db, { kind, amount: value, note: kind === 'add' ? note : null, at });
    router.back();
  }

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <Stack.Screen options={{ title: kind === 'add' ? 'Add money' : 'Set balance' }} />
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <Text style={{ color: c.muted }}>
          {kind === 'add'
            ? 'Salary, a transfer or a top-up. It raises your balance.'
            : 'The amount in your bank account right now. Expenses after this moment lower it.'}
        </Text>
        <Field
          label="Amount in Ft"
          value={amount}
          onChangeText={setAmount}
          keyboardType="number-pad"
          placeholder={kind === 'add' ? '150000' : '78000'}
        />
        {kind === 'add' && (
          <Field label="Note (optional)" value={note} onChangeText={setNote} placeholder="Salary" />
        )}
        <SettingsGroup title="When">
          <SettingsRow
            icon="calendar_month"
            title="Date"
            subtitle={formatLogDate(date)}
            onPress={() =>
              openDatePicker({ value: date, max: isoFromDate(new Date()), onPick: setDate })
            }
          />
          <SettingsRow
            icon="schedule"
            title="Time"
            subtitle={formatClock(time.hour, time.minute)}
            onPress={() =>
              openTimePicker({
                hour: time.hour,
                minute: time.minute,
                onPick: (hour, minute) => setTime({ hour, minute }),
              })
            }
          />
        </SettingsGroup>
        {error && <Banner tone="error">{error}</Banner>}
        <Button label="Save" onPress={save} style={styles.save} />
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 16, paddingBottom: 48 },
  save: { minHeight: 52 },
});
