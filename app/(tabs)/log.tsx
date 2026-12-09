/**
 * Daily Log (SPEC §2.4): pick a range, see the §6 text in a monospace selectable block,
 * Copy / Share it, optionally with GRAND TOTAL.
 */
import * as Clipboard from 'expo-clipboard';
import { LinearGradient } from 'expo-linear-gradient';
import { useFocusEffect } from 'expo-router';
import { setStatusBarStyle } from 'expo-status-bar';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { Pressable, ScrollView, Share, StyleSheet, Switch } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { openDatePicker } from '@/components/dialogs';
import { HeroBackdrop } from '@/components/Graphics';

import { Text, View } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { MONO_FONT } from '@/constants/fonts';
import { db } from '@/db/client';
import { listByDateRange } from '@/db/repository';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { isoFromDate } from '@/lib/dates';
import { formatDailyLog } from '@/lib/format';
import { formatFt } from '@/lib/money';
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

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';

export default function DailyLogScreen() {
  const c = usePalette();
  const insets = useSafeAreaInsets();
  const today = isoFromDate(new Date());

  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );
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
    const list = listByDateRange(db, range.from, range.to);
    return {
      text: formatDailyLog(list, { grandTotal }),
      receiptCount: list.length,
      total: list.reduce((sum, r) => sum + receiptTotal(r), 0),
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
    <ScrollView contentContainerStyle={styles.container}>
      <LinearGradient
        colors={c.heroGradient}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[styles.hero, { paddingTop: insets.top + 12 }]}
      >
        <HeroBackdrop />
        <View style={[styles.heroTop, { backgroundColor: 'transparent' }]}>
          <View style={{ flex: 1, backgroundColor: 'transparent' }}>
            <Text style={styles.heroTitle}>Daily Log</Text>
            <Text style={styles.heroSub}>
              {formatRange(range)}, {receiptCount} expense{receiptCount === 1 ? '' : 's'}
            </Text>
          </View>
          <Text style={styles.heroTotal}>{formatFt(total)}</Text>
        </View>

        <ScrollView
          horizontal
          showsHorizontalScrollIndicator={false}
          contentContainerStyle={styles.chips}
        >
          {[...RANGE_PRESETS, { key: 'custom' as const, label: 'Custom' }].map((p) => {
            const selected = choice === p.key;
            const activeBg = c.themeId === 'wise' ? c.primary : WHITE;
            const activeFg = c.themeId === 'wise' ? c.onPrimary : c.primary;
            return (
              <Pressable
                key={p.key}
                accessibilityRole="button"
                accessibilityState={{ selected }}
                onPress={() => {
                  if (p.key === 'custom' && choice !== 'custom') setCustom(range);
                  setChoice(p.key);
                }}
                style={[styles.chip, { backgroundColor: selected ? activeBg : GLASS }]}
              >
                <Text
                  style={{ color: selected ? activeFg : WHITE, fontWeight: '600', fontSize: 13 }}
                >
                  {p.label}
                </Text>
              </Pressable>
            );
          })}
        </ScrollView>
      </LinearGradient>

      <View style={[styles.body, { backgroundColor: 'transparent' }]}>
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
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  container: { paddingBottom: 32 },
  hero: {
    paddingHorizontal: 14,
    paddingBottom: 14,
    borderBottomLeftRadius: 24,
    borderBottomRightRadius: 24,
    gap: 12,
    overflow: 'hidden',
  },
  heroTop: { flexDirection: 'row', alignItems: 'flex-end', gap: 10 },
  heroTitle: { color: WHITE, fontSize: 22, fontWeight: '700' },
  heroSub: { color: SOFT, fontSize: 12, marginTop: 2 },
  heroTotal: { color: WHITE, fontSize: 19, fontWeight: '700' },
  body: { padding: 12, gap: 10 },
  chips: { gap: 6, paddingVertical: 2 },
  chip: {
    minHeight: 34,
    paddingHorizontal: 13,
    borderRadius: 999,
    justifyContent: 'center',
  },
  row: { flexDirection: 'row', gap: 8 },
  flex: { flex: 1 },
  summaryCard: { borderRadius: 16, paddingHorizontal: 14, paddingVertical: 10 },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: 32,
  },
  switchLabel: { fontSize: 14, fontWeight: '500' },
  logBox: { borderRadius: 16, padding: 12, minHeight: 120 },
  log: { fontSize: 12.5, lineHeight: 19 },
});
