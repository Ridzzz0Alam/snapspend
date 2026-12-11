/**
 * Home's header in the Monex kit style (D115, replaces the D107 colour band): the top bar
 * ("Overview" with search, bell and sync), the month switcher, then a row of stat cards: the
 * shown month's expenses (blue gradient card, tap for the calendar), the main balance (tap to
 * open it; the eye hides it) and today's spending or the day count. Scan, gallery, Add expense
 * and Add money moved to the "+" in the tab bar. The bell opens the notification box (D109).
 */
import { router } from 'expo-router';
import { LinearGradient } from 'expo-linear-gradient';
import Storage from 'expo-sqlite/kv-store';
import { SymbolView } from 'expo-symbols';
import { useMemo, useState, type ReactNode } from 'react';
import { Pressable, ScrollView, StyleSheet, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';

import { ScalePressable } from '@/components/ScalePressable';
import { Text } from '@/components/Themed';
import { cardSurface, GhostButton, glowStyle, TopBar, usePalette } from '@/components/ui';
import { useBalance } from '@/hooks/useBalance';
import { useNotifications } from '@/hooks/useNotifications';
import { hapticTap } from '@/lib/haptics';
import { monthLabel } from '@/lib/insights';
import { otherTotalsText, type OtherTotal } from '@/lib/homeDays';
import { formatFt } from '@/lib/money';
import { useSyncState } from '@/sync/syncService';

const WHITE = '#fff';
const HIDE_BALANCE_KEY = 'home_hide_balance';

function readHideBalance(): boolean {
  try {
    return Storage.getItemSync(HIDE_BALANCE_KEY) === '1';
  } catch {
    return false;
  }
}

export function HomeHero({
  month,
  isThisMonth,
  atCurrent,
  monthTotal,
  monthOthers = [],
  todayTotal,
  count,
  dayCount,
  onPrev,
  onNext,
  onPickDate,
  onBackToThisMonth,
}: {
  month: string;
  isThisMonth: boolean;
  atCurrent: boolean;
  monthTotal: number;
  /** EUR / USD spent this month, shown apart from the HUF total (D117). */
  monthOthers?: readonly OtherTotal[];
  todayTotal: number;
  count: number;
  dayCount: number;
  onPrev: () => void;
  onNext: () => void;
  onPickDate: () => void;
  onBackToThisMonth: () => void;
}) {
  const c = usePalette();
  const summary = useBalance();
  const sync = useSyncState();
  const notices = useNotifications().length;
  const [hidden, setHidden] = useState(readHideBalance);

  function toggleHidden() {
    hapticTap();
    setHidden((prev) => {
      const next = !prev;
      try {
        Storage.setItemSync(HIDE_BALANCE_KEY, next ? '1' : '0');
      } catch {
        // ignore
      }
      return next;
    });
  }

  // Swipe right for previous month, swipe left for next month (on the month row).
  const swipeMonth = useMemo(
    () =>
      Gesture.Pan()
        .activeOffsetX([-24, 24])
        .failOffsetY([-18, 18])
        .runOnJS(true)
        .onEnd((e) => {
          if (e.translationX > 40) {
            hapticTap();
            onPrev();
          } else if (e.translationX < -40 && !atCurrent) {
            hapticTap();
            onNext();
          }
        }),
    [onPrev, onNext, atCurrent],
  );

  const others = otherTotalsText(monthOthers);
  const counts = `${count} expense${count === 1 ? '' : 's'} on ${dayCount} day${dayCount === 1 ? '' : 's'}${others ? `, also ${others}` : ''}`;
  const syncDot = !sync.signedIn ? null : sync.lastError ? c.warn : c.ok;

  return (
    <View>
      <TopBar
        title="Overview"
        right={
          <>
            <GhostButton
              icon="search"
              accessibilityLabel="Search items"
              onPress={() => router.navigate('/items')}
            />
            <GhostButton
              icon="notifications"
              accessibilityLabel={
                notices
                  ? `${notices} notification${notices === 1 ? '' : 's'}. Open`
                  : 'No notifications. Open'
              }
              badge={notices}
              onPress={() => router.push('/notifications')}
            />
            <GhostButton
              icon="sync"
              accessibilityLabel={
                !sync.signedIn
                  ? 'Sync is off. Open sync settings'
                  : sync.lastError
                    ? 'Sync problem. Open sync settings'
                    : 'Synced. Open sync settings'
              }
              dot={syncDot}
              onPress={() => router.push('/settings/sync')}
            />
          </>
        }
      />

      <GestureDetector gesture={swipeMonth}>
        <View style={styles.monthRow}>
          <GhostButton
            icon="chevron_left"
            accessibilityLabel="Previous month"
            onPress={onPrev}
            size={36}
          />
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`${monthLabel(month)}. Choose a date`}
            onPress={onPickDate}
            hitSlop={8}
            style={({ pressed }) => [styles.monthTitle, pressed && styles.pressed]}
          >
            <Text style={styles.monthText} numberOfLines={1}>
              {monthLabel(month)}
            </Text>
            <SymbolView
              name={{ android: 'calendar_month', ios: 'calendar', web: 'calendar_month' } as never}
              tintColor={c.muted}
              size={18}
            />
          </Pressable>
          <View
            style={atCurrent ? styles.dim : undefined}
            pointerEvents={atCurrent ? 'none' : 'auto'}
          >
            <GhostButton
              icon="chevron_right"
              accessibilityLabel="Next month"
              onPress={onNext}
              size={36}
            />
          </View>
        </View>
      </GestureDetector>

      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        contentContainerStyle={styles.stats}
      >
        <StatCard
          main
          icon="account_balance_wallet"
          label="Expenses"
          value={formatFt(monthTotal)}
          accessibilityLabel={`Expenses in ${monthLabel(month)}, ${formatFt(monthTotal)}. Choose a date`}
          onPress={onPickDate}
        />
        <StatCard
          icon="savings"
          label="Main balance"
          value={summary ? (hidden ? '•••••• Ft' : formatFt(summary.balance)) : 'Set it'}
          negative={!!summary && !hidden && summary.balance < 0}
          accessibilityLabel={
            summary
              ? hidden
                ? 'Main balance hidden. Open'
                : `Main balance ${formatFt(summary.balance)}. Open`
              : 'Set your main balance'
          }
          onPress={() => router.push('/balance')}
          corner={
            summary ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={hidden ? 'Show balance' : 'Hide balance'}
                onPress={toggleHidden}
                hitSlop={12}
              >
                <SymbolView
                  name={
                    {
                      android: hidden ? 'visibility_off' : 'visibility',
                      ios: hidden ? 'eye.slash' : 'eye',
                      web: hidden ? 'visibility_off' : 'visibility',
                    } as never
                  }
                  tintColor={c.muted}
                  size={20}
                />
              </Pressable>
            ) : null
          }
        />
        <StatCard
          icon={isThisMonth ? 'today' : 'event_note'}
          label={isThisMonth ? 'Today' : 'Days with expenses'}
          value={isThisMonth ? formatFt(todayTotal) : String(dayCount)}
          accessibilityLabel={
            isThisMonth ? `Today ${formatFt(todayTotal)}` : `${dayCount} days with expenses`
          }
        />
      </ScrollView>

      <View style={styles.subRow}>
        <Text style={[styles.sub, { color: c.muted }]}>{counts}</Text>
        {!isThisMonth && (
          <Pressable accessibilityRole="button" onPress={onBackToThisMonth} hitSlop={10}>
            <Text style={[styles.backText, { color: c.link }]}>Back to this month</Text>
          </Pressable>
        )}
      </View>
    </View>
  );
}

/** Kit stat card (124x140 in the file): icon, label, then the amount. `main` is the blue one. */
function StatCard({
  icon,
  label,
  value,
  main,
  negative,
  onPress,
  accessibilityLabel,
  corner,
}: {
  icon: string;
  label: string;
  value: string;
  main?: boolean;
  negative?: boolean;
  onPress?: () => void;
  accessibilityLabel: string;
  corner?: ReactNode;
}) {
  const c = usePalette();
  const fg = main ? WHITE : c.text;
  return (
    <ScalePressable
      accessibilityLabel={accessibilityLabel}
      accessibilityRole={onPress ? 'button' : 'text'}
      onPress={onPress}
      disabled={!onPress}
      scaleTo={0.96}
      style={[styles.stat, main ? glowStyle(c) : cardSurface(c)]}
    >
      {main ? (
        <LinearGradient
          colors={c.gradient}
          start={{ x: 1, y: 0 }}
          end={{ x: 0, y: 1 }}
          style={[StyleSheet.absoluteFill, styles.statFill]}
        />
      ) : null}
      <View style={styles.statTop}>
        <SymbolView
          name={{ android: icon, ios: 'circle', web: icon } as never}
          tintColor={fg}
          size={24}
        />
        {corner}
      </View>
      <Text style={[styles.statLabel, { color: main ? WHITE : c.muted }]} numberOfLines={1}>
        {label}
      </Text>
      <Text
        style={[styles.statValue, { color: negative ? c.error : fg }]}
        numberOfLines={1}
        adjustsFontSizeToFit
      >
        {value}
      </Text>
    </ScalePressable>
  );
}

const styles = StyleSheet.create({
  pressed: { opacity: 0.7 },
  dim: { opacity: 0.35 },
  monthRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 24,
    paddingTop: 16,
  },
  monthTitle: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    paddingHorizontal: 8,
    minHeight: 44,
  },
  monthText: { fontSize: 16, lineHeight: 20, fontWeight: '600' },
  stats: { paddingHorizontal: 20, paddingTop: 14, paddingBottom: 18, gap: 12 },
  stat: {
    width: 144,
    height: 136,
    borderRadius: 20,
    padding: 18,
    justifyContent: 'space-between',
  },
  statFill: { borderRadius: 20 },
  statTop: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  statLabel: { fontSize: 14, lineHeight: 20, fontWeight: '600', marginTop: 8 },
  statValue: { fontSize: 18, lineHeight: 22, fontWeight: '600', marginTop: 'auto' },
  subRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 24,
    paddingBottom: 16,
    gap: 12,
  },
  sub: { fontSize: 13, flexShrink: 1 },
  backText: { fontSize: 13, fontWeight: '600' },
});
