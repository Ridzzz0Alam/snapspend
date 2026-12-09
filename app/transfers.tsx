/**
 * Transfers (D113): one month of money sent to someone, with the month's total and fees.
 * Transfers lower the main balance but aren't spending, so they're kept off Home's day list,
 * the Daily Log and Insights. Opened from Home's "Transfers" row, or after saving a transfer.
 */
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useMemo, useState } from 'react';
import { Pressable, ScrollView, StyleSheet } from 'react-native';
import { SymbolView } from 'expo-symbols';

import { EmptyStateGraphic } from '@/components/Graphics';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text, View } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listByDateRange } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import { shiftMonth } from '@/lib/homeDays';
import { monthLabel } from '@/lib/insights';
import { formatFt } from '@/lib/money';
import { summarizeTransfers, transferDetail } from '@/lib/transfers';

export default function TransfersScreen() {
  const c = usePalette();
  const version = useReceiptsVersion();
  const params = useLocalSearchParams<{ month?: string }>();
  const thisMonth = isoFromDate(new Date()).slice(0, 7);
  const [month, setMonth] = useState(
    params.month && /^\d{4}-\d{2}$/.test(params.month) ? params.month : thisMonth,
  );

  const list = useMemo(() => {
    void version;
    // Newest first, like the balance history.
    return listByDateRange(db, `${month}-01`, `${month}-31`, { transfers: 'only' }).reverse();
  }, [version, month]);
  const summary = summarizeTransfers(list);

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <Stack.Screen options={{ title: 'Transfers' }} />
      <View style={[styles.card, cardSurface(c)]}>
        <View style={[styles.monthRow, { backgroundColor: 'transparent' }]}>
          <Arrow dir="prev" onPress={() => setMonth((m) => shiftMonth(m, -1))} />
          <Text style={styles.month}>{monthLabel(month)}</Text>
          <Arrow
            dir="next"
            disabled={month >= thisMonth}
            onPress={() => setMonth((m) => shiftMonth(m, 1))}
          />
        </View>
        <Text style={[styles.total, { color: c.text }]}>{formatFt(summary.total)}</Text>
        <Text style={{ color: c.muted, textAlign: 'center', fontSize: 13 }}>
          {summary.count === 0
            ? 'No transfers this month'
            : `${summary.count} transfer${summary.count === 1 ? '' : 's'}` +
              (summary.fees > 0 ? `, ${formatFt(summary.fees)} in fees` : '')}
        </Text>
        <Text style={{ color: c.muted, textAlign: 'center', fontSize: 12 }}>
          Transfers lower your main balance but aren’t counted as spending.
        </Text>
      </View>

      <Button
        label="Add transfer"
        onPress={() => router.push({ pathname: '/expense/new', params: { mode: 'transfer' } })}
      />

      {list.length === 0 ? (
        <EmptyStateGraphic kind="receipts" title="No transfers in this month" />
      ) : (
        <SettingsGroup title="Transfers" footer="Tap a transfer to see or edit it.">
          {list.map((t) => (
            <SettingsRow
              key={t.id}
              icon="send_money"
              title={`${t.store}, ${formatFt(t.printedTotal)}`}
              subtitle={`${formatLogDate(t.date)}${t.time ? ` at ${t.time}` : ''}. ${transferDetail(t)}`}
              onPress={() => router.push({ pathname: '/receipt/[id]', params: { id: t.id } })}
            />
          ))}
        </SettingsGroup>
      )}
    </ScrollView>
  );
}

function Arrow({
  dir,
  onPress,
  disabled,
}: {
  dir: 'prev' | 'next';
  onPress: () => void;
  disabled?: boolean;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={dir === 'prev' ? 'Previous month' : 'Next month'}
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      hitSlop={8}
      style={[styles.arrow, disabled && { opacity: 0.3 }]}
    >
      <SymbolView
        name={
          {
            android: dir === 'prev' ? 'chevron_left' : 'chevron_right',
            ios: dir === 'prev' ? 'chevron.left' : 'chevron.right',
            web: dir === 'prev' ? 'chevron_left' : 'chevron_right',
          } as never
        }
        tintColor={c.text}
        size={26}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  container: { padding: 12, gap: 14, paddingBottom: 32 },
  card: { borderRadius: 18, padding: 16, gap: 4 },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  month: { fontSize: 15, fontFamily: FONT.semibold },
  total: { fontSize: 28, fontFamily: FONT.bold, textAlign: 'center', marginTop: 4 },
  arrow: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
});
