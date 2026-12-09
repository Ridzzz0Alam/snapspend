/**
 * Home's header (UI refresh, D107): a full-width colour band with the main balance in large
 * type, the shown month's expenses in a pill under it, and round buttons for the everyday
 * actions (Scan receipt, From gallery, Add expense, Add money). The bell in the top bar opens
 * the notification box (D109) and shows how many things are waiting there.
 */
import { router, useFocusEffect } from 'expo-router';
import { LinearGradient } from 'expo-linear-gradient';
import Storage from 'expo-sqlite/kv-store';
import { setStatusBarStyle } from 'expo-status-bar';
import { SymbolView } from 'expo-symbols';
import { useCallback, useMemo, useState } from 'react';
import { Pressable, StyleSheet, View } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { HeroBackdrop } from '@/components/Graphics';
import { ScalePressable } from '@/components/ScalePressable';
import { Text } from '@/components/Themed';
import { usePalette } from '@/components/ui';
import { useBalance } from '@/hooks/useBalance';
import { hapticTap } from '@/lib/haptics';
import { useNotifications } from '@/hooks/useNotifications';
import { monthLabel } from '@/lib/insights';
import { formatFt } from '@/lib/money';
import { useSyncState } from '@/sync/syncService';

const WHITE = '#fff';
const SOFT = 'rgba(255,255,255,0.78)';
const GLASS = 'rgba(255,255,255,0.18)';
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
  const sync = useSyncState();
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

  // Swipe right for previous month, swipe left for next month.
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
  const notices = useNotifications().length;

  // White status bar icons over the colour band while Home is showing.
  useFocusEffect(
    useCallback(() => {
      setStatusBarStyle('light');
      return () => setStatusBarStyle('auto');
    }, []),
  );

  const counts = `${count} expense${count === 1 ? '' : 's'} on ${dayCount} day${dayCount === 1 ? '' : 's'}`;
  const syncDot = !sync.signedIn ? null : sync.lastError ? '#FBBF24' : '#4ADE80';

  return (
    <LinearGradient
      colors={c.heroGradient}
      start={{ x: 0, y: 0 }}
      end={{ x: 1, y: 1 }}
      style={[styles.hero, { paddingTop: insets.top + 8 }]}
    >
      <HeroBackdrop />
      <View style={styles.topBar}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Search items"
          onPress={() => router.navigate('/items')}
          hitSlop={4}
          style={({ pressed }) => [styles.searchPill, pressed && styles.pressed]}
        >
          <SymbolView
            name={{ android: 'search', ios: 'magnifyingglass', web: 'search' } as never}
            tintColor={SOFT}
            size={16}
          />
          <Text style={styles.searchText}>Search items</Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={
            notices
              ? `${notices} notification${notices === 1 ? '' : 's'}. Open`
              : 'No notifications. Open'
          }
          onPress={() => router.push('/notifications')}
          hitSlop={4}
          style={({ pressed }) => [styles.syncBtn, pressed && styles.pressed]}
        >
          <SymbolView
            name={{ android: 'notifications', ios: 'bell', web: 'notifications' } as never}
            tintColor={WHITE}
            size={19}
          />
          {notices > 0 ? (
            <View style={styles.badge}>
              <Text style={styles.badgeText}>{notices > 9 ? '9+' : notices}</Text>
            </View>
          ) : null}
        </Pressable>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={
            !sync.signedIn
              ? 'Sync is off. Open sync settings'
              : sync.lastError
                ? 'Sync problem. Open sync settings'
                : 'Synced. Open sync settings'
          }
          onPress={() => router.push('/settings/sync')}
          hitSlop={4}
          style={({ pressed }) => [styles.syncBtn, pressed && styles.pressed]}
        >
          <SymbolView
            name={{ android: 'sync', ios: 'arrow.triangle.2.circlepath', web: 'sync' } as never}
            tintColor={WHITE}
            size={18}
          />
          {syncDot ? <View style={[styles.syncDot, { backgroundColor: syncDot }]} /> : null}
        </Pressable>
      </View>
      <View style={styles.balance}>
        <View style={styles.balanceLabelRow}>
          <Text style={styles.balanceLabel}>Main balance</Text>
          {summary ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={hidden ? 'Show balance' : 'Hide balance'}
              onPress={toggleHidden}
              hitSlop={10}
              style={({ pressed }) => [styles.eyeBtn, pressed && styles.pressed]}
            >
              <SymbolView
                name={
                  {
                    android: hidden ? 'visibility_off' : 'visibility',
                    ios: hidden ? 'eye.slash' : 'eye',
                    web: hidden ? 'visibility_off' : 'visibility',
                  } as never
                }
                tintColor={SOFT}
                size={16}
              />
            </Pressable>
          ) : null}
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={
            summary
              ? hidden
                ? 'Main balance hidden. Open'
                : `Main balance ${formatFt(summary.balance)}. Open`
              : 'Set your main balance'
          }
          onPress={() => router.push('/balance')}
          style={({ pressed }) => [pressed && styles.pressed]}
        >
          {summary ? (
            <Text
              style={[styles.balanceAmount, !hidden && summary.balance < 0 && styles.negative]}
              adjustsFontSizeToFit
              numberOfLines={1}
            >
              {hidden ? '•••••• Ft' : formatFt(summary.balance)}
            </Text>
          ) : (
            <Text style={styles.setBalance}>Set your balance</Text>
          )}
        </Pressable>
      </View>

      <GestureDetector gesture={swipeMonth}>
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
      </GestureDetector>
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
  const mainBg = c.themeId === 'wise' ? c.primary : WHITE;
  const mainFg = c.themeId === 'wise' ? c.onPrimary : c.primary;
  return (
    <View style={styles.action}>
      <ScalePressable
        accessibilityLabel={label}
        onPress={onPress}
        haptic
        scaleTo={0.92}
        style={styles.actionInner}
      >
        <View style={[styles.circle, { backgroundColor: main ? mainBg : GLASS }]}>
          <SymbolView
            name={{ android: icon, ios: 'circle', web: icon } as never}
            tintColor={main ? mainFg : WHITE}
            size={22}
          />
        </View>
        <Text style={styles.actionLabel} numberOfLines={1}>
          {label}
        </Text>
      </ScalePressable>
    </View>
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
    paddingHorizontal: 14,
    paddingBottom: 16,
    borderBottomLeftRadius: 24,
    borderBottomRightRadius: 24,
    gap: 8,
    overflow: 'hidden',
  },
  topBar: { flexDirection: 'row', alignItems: 'center', gap: 8, marginBottom: 2 },
  searchPill: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    height: 38,
    paddingHorizontal: 12,
    borderRadius: 999,
    backgroundColor: GLASS,
  },
  searchText: { color: SOFT, fontSize: 14 },
  syncBtn: {
    width: 38,
    height: 38,
    borderRadius: 19,
    backgroundColor: GLASS,
    alignItems: 'center',
    justifyContent: 'center',
  },
  syncDot: {
    position: 'absolute',
    top: 7,
    right: 7,
    width: 8,
    height: 8,
    borderRadius: 4,
    borderWidth: 1.5,
    borderColor: '#2F6FED',
  },
  badge: {
    position: 'absolute',
    top: 1,
    right: -1,
    minWidth: 18,
    height: 18,
    paddingHorizontal: 4,
    borderRadius: 9,
    backgroundColor: '#EF4444',
    borderWidth: 1.5,
    borderColor: WHITE,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { color: WHITE, fontSize: 10, fontWeight: '700', lineHeight: 13 },
  pressed: { opacity: 0.7 },
  dim: { opacity: 0.35 },
  balance: { alignItems: 'center', minHeight: 40, paddingTop: 2 },
  balanceLabelRow: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  eyeBtn: { padding: 2 },
  balanceLabel: { color: SOFT, fontSize: 13 },
  balanceAmount: { color: WHITE, fontSize: 34, fontWeight: '700', marginTop: 1 },
  negative: { color: '#ffcdd2' },
  setBalance: { color: WHITE, fontSize: 19, fontWeight: '600', marginTop: 4 },
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 4 },
  arrow: { width: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  pill: {
    flexShrink: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    minHeight: 40,
    paddingHorizontal: 14,
    borderRadius: 22,
    backgroundColor: GLASS,
  },
  pillTexts: { flexShrink: 1, alignItems: 'center', paddingVertical: 4 },
  pillLabel: { color: SOFT, fontSize: 12 },
  pillText: { color: WHITE, fontSize: 16, fontWeight: '700' },
  sub: { color: SOFT, fontSize: 12, textAlign: 'center' },
  backLink: { alignSelf: 'center' },
  backText: { color: WHITE, fontSize: 13, textDecorationLine: 'underline' },
  actions: { flexDirection: 'row', justifyContent: 'space-between', marginTop: 8 },
  action: { flex: 1, alignItems: 'center' },
  actionInner: { alignItems: 'center', gap: 5 },
  circle: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
  actionLabel: { color: WHITE, fontSize: 12 },
});
