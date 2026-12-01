/**
 * Main balance (D105): the current balance, how it was worked out, Add money / Set balance, and
 * the history of entries (tap one to delete it).
 */
import { router } from 'expo-router';
import { useMemo } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { showAlert } from '@/components/dialogs';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import { deleteBalanceEntry, listBalanceEntries } from '@/db/balance';
import { db } from '@/db/client';
import { isoFromDate } from '@/lib/dates';
import { formatLogDate } from '@/lib/format';
import { formatFt } from '@/lib/money';
import { useBalance, useBalanceVersion } from '@/hooks/useBalance';

const pad = (n: number) => String(n).padStart(2, '0');
function when(at: number): string {
  const d = new Date(at);
  return `${formatLogDate(isoFromDate(d))} at ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export default function BalanceScreen() {
  const c = usePalette();
  const summary = useBalance();
  const version = useBalanceVersion();
  const entries = useMemo(() => {
    void version;
    return listBalanceEntries(db);
  }, [version]);

  function confirmDelete(id: string, title: string) {
    showAlert('Delete this entry?', `${title}. The balance is worked out again without it.`, [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Delete', style: 'destructive', onPress: () => deleteBalanceEntry(db, id) },
    ]);
  }

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <View style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}>
        <Text style={[styles.overline, { color: c.muted }]}>Main balance</Text>
        {summary ? (
          <>
            <Text style={[styles.big, summary.balance < 0 && { color: c.error }]}>
              {formatFt(summary.balance)}
            </Text>
            <View style={styles.breakdown}>
              <Line
                label={`Set on ${when(summary.since.at)}`}
                value={formatFt(summary.since.amount)}
              />
              <Line label="Money added since" value={`+ ${formatFt(summary.added)}`} />
              <Line label="Spent since" value={`- ${formatFt(summary.spent)}`} />
            </View>
          </>
        ) : (
          <Text style={{ color: c.muted, textAlign: 'center' }}>
            Set your balance to the amount in your bank account now. Every expense after that lowers
            it, and money you add raises it.
          </Text>
        )}
      </View>

      <View style={styles.actions}>
        <Button
          label="Add money"
          kind={summary ? 'primary' : 'secondary'}
          disabled={!summary}
          onPress={() => router.push({ pathname: '/balance/entry', params: { kind: 'add' } })}
          style={styles.flex}
        />
        <Button
          label="Set balance"
          kind={summary ? 'secondary' : 'primary'}
          onPress={() => router.push({ pathname: '/balance/entry', params: { kind: 'set' } })}
          style={styles.flex}
        />
      </View>

      {entries.length > 0 && (
        <SettingsGroup title="History" footer="Tap an entry to delete it.">
          {entries.map((e) => {
            const title =
              e.kind === 'set'
                ? `Balance set to ${formatFt(e.amount)}`
                : `Added ${formatFt(e.amount)}${e.note ? `, ${e.note}` : ''}`;
            return (
              <SettingsRow
                key={e.id}
                icon={e.kind === 'set' ? 'account_balance' : 'add_card'}
                title={title}
                subtitle={when(e.at)}
                chevron={false}
                onPress={() => confirmDelete(e.id, title)}
              />
            );
          })}
        </SettingsGroup>
      )}
    </ScrollView>
  );
}

function Line({ label, value }: { label: string; value: string }) {
  const c = usePalette();
  return (
    <View style={styles.line}>
      <Text style={{ color: c.muted, flex: 1 }}>{label}</Text>
      <Text style={styles.lineValue}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 20 },
  card: { borderWidth: 1, borderRadius: 16, padding: 20, gap: 8, alignItems: 'stretch' },
  overline: { fontSize: 14, textAlign: 'center', fontFamily: FONT.medium },
  big: { fontSize: 36, fontFamily: FONT.bold, textAlign: 'center' },
  breakdown: { gap: 6, marginTop: 8, backgroundColor: 'transparent' },
  line: { flexDirection: 'row', gap: 12, backgroundColor: 'transparent' },
  lineValue: { fontFamily: FONT.semibold },
  actions: { flexDirection: 'row', gap: 10, backgroundColor: 'transparent' },
  flex: { flex: 1, minHeight: 52 },
});
