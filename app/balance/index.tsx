/**
 * Main balance (D105): the current balance, how it was worked out, Add money / Set balance, and
 * the history of entries (tap one to delete it).
 */
import { LinearGradient } from 'expo-linear-gradient';
import { router } from 'expo-router';
import { useMemo } from 'react';
import { ScrollView, StyleSheet } from 'react-native';

import { HeroBackdrop } from '@/components/Graphics';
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
      <LinearGradient
        colors={c.heroGradient}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[styles.card, { overflow: 'hidden' }]}
      >
        <HeroBackdrop />
        <Text style={styles.overline}>Main balance</Text>
        {summary ? (
          <>
            <Text
              style={[styles.big, summary.balance < 0 && styles.negative]}
              adjustsFontSizeToFit
              numberOfLines={1}
            >
              {formatFt(summary.balance)}
            </Text>
            <View style={styles.breakdown}>
              <Line
                label={`Set on ${when(summary.since.at)}`}
                value={formatFt(summary.since.amount)}
              />
              <Line label="Money added since" value={`+ ${formatFt(summary.added)}`} />
              <Line label="Spent and sent since" value={`- ${formatFt(summary.spent)}`} />
            </View>
          </>
        ) : (
          <Text style={styles.emptyText}>
            Set your balance to the amount in your bank account now. Every expense after that lowers
            it, and so does every transfer; money you add raises it.
          </Text>
        )}
      </LinearGradient>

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
  return (
    <View style={styles.line}>
      <Text style={styles.lineLabel}>{label}</Text>
      <Text style={styles.lineValue}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { padding: 12, gap: 14, paddingBottom: 32 },
  card: { borderRadius: 18, padding: 16, gap: 6, alignItems: 'stretch' },
  overline: {
    fontSize: 13,
    textAlign: 'center',
    fontFamily: FONT.medium,
    color: 'rgba(255,255,255,0.8)',
  },
  big: { fontSize: 30, fontFamily: FONT.bold, textAlign: 'center', color: '#fff' },
  negative: { color: '#ffcdd2' },
  emptyText: { color: 'rgba(255,255,255,0.85)', textAlign: 'center', lineHeight: 19, fontSize: 13 },
  breakdown: {
    gap: 6,
    marginTop: 10,
    paddingTop: 10,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: 'rgba(255,255,255,0.22)',
    backgroundColor: 'transparent',
  },
  line: { flexDirection: 'row', gap: 10, backgroundColor: 'transparent' },
  lineLabel: { color: 'rgba(255,255,255,0.8)', flex: 1, fontSize: 12 },
  lineValue: { fontFamily: FONT.semibold, color: '#fff', fontSize: 13 },
  actions: { flexDirection: 'row', gap: 8, backgroundColor: 'transparent' },
  flex: { flex: 1, minHeight: 44 },
});
