/**
 * Daily Log (SPEC §2.4, Monex kit style D115): TopBar, range preset chips, summary + GRAND TOTAL
 * card, exact §6 monospace selectable log card, and Copy / Share buttons.
 */
import * as Clipboard from 'expo-clipboard';
import { useEffect, useMemo, useState } from 'react';
import { Pressable, ScrollView, Share, StyleSheet, Switch } from 'react-native';

import { openDatePicker } from '@/components/dialogs';
import { Text, View } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { Button, cardSurface, TopBar, usePalette } from '@/components/ui';
import { MONO_FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listByDateRange } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatDailyLog } from '@/lib/format';
import { currencyOf, formatFt } from '@/lib/money';
import {
  defaultGrandTotal,
  formatRange,
  normalizeRange,
  presetRange,
  RANGE_PRESETS,
  type DateRange,
  type RangePreset,
} from '@/lib/ranges';
import { receiptTotal } from '@/lib/totals';

type Choice = RangePreset | 'custom';

export default function DailyLogScreen() {
  const c = usePalette();
  const today = isoFromDate(new Date());
  const [choice, setChoice] = useState<Choice>('thisWeek');
  const [custom, setCustom] = useState<DateRange>(() => presetRange('thisWeek', today));
  const range = choice === 'custom' ? normalizeRange(custom) : presetRange(choice, today);

  const [grandTotal, setGrandTotal] = useState(() => defaultGrandTotal(range));
  const [copied, setCopied] = useState(false);

  // Reset the GRAND TOTAL switch to the SPEC default whenever the range changes.
  const rangeKey = `${range.from}|${range.to}`;
  const [lastRangeKey, setLastRangeKey] = useState(rangeKey);
  if (rangeKey !== lastRangeKey) {
    setLastRangeKey(rangeKey);
    setGrandTotal(defaultGrandTotal(range));
    setCopied(false);
  }

  const changeKey = useReceiptsVersion();

  const { text, receiptCount, total } = useMemo(() => {
    void changeKey;
    // Every currency in the text; the total shown on screen is HUF only (D117).
    const list = listByDateRange(db, range.from, range.to, { currencies: 'all' });
    return {
      text: formatDailyLog(list, { grandTotal }),
      receiptCount: list.length,
      total: list
        .filter((r) => currencyOf(r) === 'HUF')
        .reduce((sum, r) => sum + receiptTotal(r), 0),
    };
  }, [range.from, range.to, grandTotal, changeKey]);

  useEffect(() => {
    if (!copied) return;
    const t = setTimeout(() => setCopied(false), 2000);
    return () => clearTimeout(t);
  }, [copied]);

  function pickDate(which: 'from' | 'to') {
    openDatePicker({
      value: custom[which],
      max: isoFromDate(new Date()),
      title: which === 'from' ? 'From' : 'To',
      onPick: (iso) => setCustom((r) => ({ ...r, [which]: iso })),
    });
  }

  async function copy() {
    await Clipboard.setStringAsync(text);
    setCopied(true);
    showToast('Copied daily log', 'ok');
  }

  async function share() {
    await Share.share({ message: text });
  }

  return (
    <View style={{ flex: 1 }}>
      <TopBar
        title="Daily Log"
        right={
          <Text style={[styles.topTotal, { color: c.link }]} numberOfLines={1}>
            {formatFt(total)}
          </Text>
        }
      />

      <ScrollView contentContainerStyle={styles.body}>
        <ScrollView
          horizontal
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={styles.chips}
        >
          {[...RANGE_PRESETS, { key: 'custom' as const, label: 'Custom' }].map((p) => {
            const selected = choice === p.key;
            return (
              <Pressable
                key={p.key}
                accessibilityRole="button"
                accessibilityState={{ selected }}
                onPress={() => {
                  if (p.key === 'custom' && choice !== 'custom') setCustom(range);
                  setChoice(p.key);
                }}
                style={[
                  styles.chip,
                  selected
                    ? { backgroundColor: c.primary }
                    : { backgroundColor: c.card, borderWidth: 1, borderColor: c.inputBorder },
                ]}
              >
                <Text
                  style={{
                    color: selected ? c.onPrimary : c.text,
                    fontWeight: '600',
                    fontSize: 13,
                  }}
                >
                  {p.label}
                </Text>
              </Pressable>
            );
          })}
        </ScrollView>

        {choice === 'custom' && (
          <View style={[styles.row, { backgroundColor: 'transparent' }]}>
            <Button
              label={`From ${formatRange({ from: custom.from, to: custom.from })}`}
              kind="secondary"
              onPress={() => pickDate('from')}
              style={styles.flex}
            />
            <Button
              label={`To ${formatRange({ from: custom.to, to: custom.to })}`}
              kind="secondary"
              onPress={() => pickDate('to')}
              style={styles.flex}
            />
          </View>
        )}

        <View style={[styles.summaryCard, cardSurface(c)]}>
          <View style={[styles.summaryTop, { backgroundColor: 'transparent' }]}>
            <View style={{ flex: 1, backgroundColor: 'transparent', gap: 2 }}>
              <Text style={styles.rangeText}>{formatRange(range)}</Text>
              <Text style={{ color: c.muted, fontSize: 13 }}>
                {receiptCount} expense{receiptCount === 1 ? '' : 's'}
              </Text>
            </View>
            <Text style={[styles.summaryTotal, { color: c.link }]}>{formatFt(total)}</Text>
          </View>
          <View style={[styles.divider, { backgroundColor: c.border }]} />
          <View style={[styles.switchRow, { backgroundColor: 'transparent' }]}>
            <Text style={styles.switchLabel}>Include GRAND TOTAL</Text>
            <Switch
              value={grandTotal}
              onValueChange={setGrandTotal}
              accessibilityLabel="Include GRAND TOTAL"
              trackColor={{ true: c.primary, false: c.border }}
              thumbColor="#fff"
            />
          </View>
        </View>

        <View style={[styles.logBox, cardSurface(c)]}>
          {text ? (
            <Text selectable style={[styles.log, { fontFamily: MONO_FONT }]}>
              {text}
            </Text>
          ) : (
            <Text style={{ color: c.muted }}>No expenses in this range.</Text>
          )}
        </View>

        <View style={[styles.row, { backgroundColor: 'transparent' }]}>
          <Button
            label={copied ? 'Copied' : 'Copy'}
            onPress={copy}
            disabled={!text}
            style={styles.flex}
          />
          <Button
            label="Share"
            kind="secondary"
            onPress={share}
            disabled={!text}
            style={styles.flex}
          />
        </View>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  topTotal: { fontSize: 15, fontWeight: '600' },
  body: { padding: 16, gap: 12, paddingBottom: 60 },
  chips: { gap: 8, paddingVertical: 2 },
  chip: {
    minHeight: 38,
    paddingHorizontal: 14,
    borderRadius: 12,
    justifyContent: 'center',
  },
  row: { flexDirection: 'row', gap: 10 },
  flex: { flex: 1 },
  summaryCard: { borderRadius: 20, padding: 16, gap: 10 },
  summaryTop: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  rangeText: { fontSize: 15, fontWeight: '600' },
  summaryTotal: { fontSize: 16, fontWeight: '700' },
  divider: { height: StyleSheet.hairlineWidth },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: 32,
  },
  switchLabel: { fontSize: 14, fontWeight: '500' },
  logBox: { borderRadius: 20, padding: 16, minHeight: 140 },
  log: { fontSize: 12.5, lineHeight: 19 },
});
