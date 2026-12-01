/**
 * Home's header (UI refresh, D107): a full-width colour band with the main balance in large
 * type, the shown month's expenses in a pill under it, and round buttons for the everyday
 * actions (Scan receipt, From gallery, Add expense, Add money).
 */
import { router, useFocusEffect } from 'expo-router';
import { LinearGradient } from 'expo-linear-gradient';
import { setStatusBarStyle } from 'expo-status-bar';
import { SymbolView } from 'expo-symbols';
import { useCallback } from 'react';
import { Pressable, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Text } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { useBalance } from '@/hooks/useBalance';
import { monthLabel } from '@/lib/insights';
import { formatFt } from '@/lib/money';

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';

/** The header's colours: blue into indigo, darker in dark mode so it doesn't glare at night. */
function heroColors(dark: boolean): [string, string] {
  return dark ? ['#1d3f9a', '#3b2a86'] : ['#2f6fed', '#5a45d6'];
}

export function HomeHero({
  month,
  isThisMonth,
  atCurrent,
  monthTotal,
  todayTotal,
  count,
  dayCount,
  onPrev,
  onNext,
  onPickDate,
  onBackToThisMonth,
  onScan,
  onGallery,
}: {
  month: string;
  isThisMonth: boolean;
  atCurrent: boolean;
  monthTotal: number;
  todayTotal: number;
  count: number;
  dayCount: number;
  onPrev: () => void;
  onNext: () => void;
  onPickDate: () => void;
  onBackToThisMonth: () => void;
  onScan: () => void;
  onGallery: () => void;
}) {
  const c = usePalette();
  const insets = useSafeAreaInsets();
  const summary = useBalance();

  // White status bar icons over the colour band while Home is showing.
  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );

  const counts = `${count} expense${count === 1 ? '' : 's'} on ${dayCount} day${dayCount === 1 ? '' : 's'}`;

  return (
    <LinearGradient
      colors={heroColors(c.dark)}
      start={{ x: 0, y: 0 }}
      end={{ x: 1, y: 1 }}
      style={[styles.hero, { paddingTop: insets.top + 20 }]}
    >
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={
          summary ? `Main balance ${formatFt(summary.balance)}. Open` : 'Set your main balance'
        }
        onPress={() => router.push('/balance')}
        style={({ pressed }) => [styles.balance, pressed && styles.pressed]}
      >
        <Text style={styles.balanceLabel}>Main balance</Text>
        {summary ? (
          <Text
            style={[styles.balanceAmount, summary.balance < 0 && styles.negative]}
            adjustsFontSizeToFit
            numberOfLines={1}
          >
            {formatFt(summary.balance)}
          </Text>
        ) : (
          <Text style={styles.setBalance}>Set your balance</Text>
        )}
      </Pressable>

      <View style={styles.monthRow}>
        <RoundArrow direction="left" label="Previous month" onPress={onPrev} />
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Expenses in ${monthLabel(month)}, ${formatFt(monthTotal)}. Choose a date`}
          onPress={onPickDate}
          style={({ pressed }) => [styles.pill, pressed && styles.pressed]}
        >
          <View style={styles.pillTexts}>
            <Text style={styles.pillLabel} numberOfLines={1}>
              Expenses in {monthLabel(month)}
            </Text>
            <Text style={styles.pillText} numberOfLines={1} adjustsFontSizeToFit>
              {formatFt(monthTotal)}
            </Text>
          </View>
          <SymbolView
            name={{ android: 'calendar_month', ios: 'calendar', web: 'calendar_month' } as never}
            tintColor={WHITE}
            size={18}
          />
        </Pressable>
        <RoundArrow direction="right" label="Next month" onPress={onNext} disabled={atCurrent} />
      </View>
      <Text style={styles.sub}>
        {isThisMonth ? `${counts}, today ${formatFt(todayTotal)}` : counts}
      </Text>
      {!isThisMonth && (
        <Pressable
          accessibilityRole="button"
          onPress={onBackToThisMonth}
          hitSlop={10}
          style={styles.backLink}
        >
          <Text style={styles.backText}>Back to this month</Text>
        </Pressable>
      )}

      <View style={styles.actions}>
        <Action icon="document_scanner" label="Scan receipt" onPress={onScan} main />
        <Action icon="photo_library" label="From gallery" onPress={onGallery} />
        <Action icon="edit_note" label="Add expense" onPress={() => router.push('/expense/new')} />
        <Action
          icon="savings"
          label="Add money"
          onPress={() => router.push({ pathname: '/balance/entry', params: { kind: 'add' } })}
        />
      </View>
    </LinearGradient>
  );
}

/** A round icon button with its label underneath. `main` (Scan receipt) is solid white. */
function Action({
  icon,
  label,
  onPress,
  main,
}: {
  icon: string;
  label: string;
  onPress: () => void;
  main?: boolean;
}) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      onPress={onPress}
      style={({ pressed }) => [styles.action, pressed && styles.pressed]}
    >
      <View style={[styles.circle, { backgroundColor: main ? WHITE : GLASS }]}>
        <SymbolView
          name={{ android: icon, ios: 'circle', web: icon } as never}
          tintColor={main ? c.primary : WHITE}
          size={28}
        />
      </View>
      <Text style={styles.actionLabel} numberOfLines={1}>
        {label}
      </Text>
    </Pressable>
  );
}

function RoundArrow({
  direction,
  label,
  onPress,
  disabled,
}: {
  direction: 'left' | 'right';
  label: string;
  onPress: () => void;
  disabled?: boolean;
}) {
  const android = direction === 'left' ? 'chevron_left' : 'chevron_right';
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      hitSlop={6}
      style={({ pressed }) => [styles.arrow, (pressed || disabled) && styles.dim]}
    >
      <SymbolView
        name={
          {
            android,
            ios: direction === 'left' ? 'chevron.left' : 'chevron.right',
            web: android,
          } as never
        }
        tintColor={WHITE}
        size={26}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  hero: {
    paddingHorizontal: 16,
    paddingBottom: 22,
    borderBottomLeftRadius: 28,
    borderBottomRightRadius: 28,
    gap: 10,
  },
  pressed: { opacity: 0.7 },
  dim: { opacity: 0.35 },
  balance: { alignItems: 'center', minHeight: 44, paddingTop: 8 },
  balanceLabel: { color: SOFT, fontSize: 15 },
  balanceAmount: { color: WHITE, fontSize: 44, fontWeight: '700', marginTop: 2 },
  negative: { color: '#ffcdd2' },
  setBalance: { color: WHITE, fontSize: 22, fontWeight: '600', marginTop: 6 },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 6 },
  arrow: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
  pill: {
    flexShrink: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    minHeight: 44,
    paddingHorizontal: 18,
    borderRadius: 26,
    backgroundColor: GLASS,
  },
  pillTexts: { flexShrink: 1, alignItems: 'center', paddingVertical: 6 },
  pillLabel: { color: SOFT, fontSize: 13 },
  pillText: { color: WHITE, fontSize: 18, fontWeight: '700' },
  sub: { color: SOFT, fontSize: 13, textAlign: 'center' },
  backLink: { alignSelf: 'center' },
  backText: { color: WHITE, fontSize: 14, textDecorationLine: 'underline' },
  actions: { flexDirection: 'row', justifyContent: 'space-between', marginTop: 12 },
  action: { flex: 1, alignItems: 'center', gap: 6 },
  circle: {
    width: 58,
    height: 58,
    borderRadius: 29,
    alignItems: 'center',
    justifyContent: 'center',
  },
  actionLabel: { color: WHITE, fontSize: 13 },
});
