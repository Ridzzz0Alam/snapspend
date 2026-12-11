/**
 * Tabs in the Monex kit style (D115): a bottom bar with Home, Daily Log, a raised round "+" in
 * the middle, Insights and Settings. "+" opens the Add menu (Scan receipt, From gallery, Add
 * expense, Add money). Items is still a screen in this navigator (the search on Home opens it)
 * but has no tab of its own. The bar leaves room for the gesture bar (D112).
 */
import { SymbolView } from 'expo-symbols';
import { Tabs } from 'expo-router';
import { LinearGradient } from 'expo-linear-gradient';
import { useState, type ComponentProps } from 'react';
import { Pressable, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { AddSheet } from '@/components/AddSheet';
import { ScalePressable } from '@/components/ScalePressable';
import { Text } from '@/components/Themed';
import { glowStyle, usePalette } from '@/components/ui';

type TabBarProps = Parameters<NonNullable<ComponentProps<typeof Tabs>['tabBar']>>[0];

/** The four tabs in the bar; "+" sits between the second and third. */
const TABS: { name: string; title: string; icon: string }[] = [
  { name: 'index', title: 'Home', icon: 'home' },
  { name: 'log', title: 'Daily Log', icon: 'receipt_long' },
  { name: 'insights', title: 'Insights', icon: 'bar_chart' },
  { name: 'settings', title: 'Settings', icon: 'settings' },
];

function TabBar({ state, emitter, navigateToTab }: TabBarProps) {
  const c = usePalette();
  const { bottom } = useSafeAreaInsets();
  const [addOpen, setAddOpen] = useState(false);
  const focusedName = state.routes[state.index]?.name;

  function tab(t: (typeof TABS)[number]) {
    const route = state.routes.find((r) => r.name === t.name);
    if (!route) return null;
    const focused = focusedName === t.name;
    const onPress = () => {
      const event = emitter.emit({ type: 'tabPress', target: route.key, canPreventDefault: true });
      if (!focused && !event.defaultPrevented) navigateToTab(route.key);
    };
    const color = focused ? c.primary : c.faint;
    return (
      <Pressable
        key={t.name}
        accessibilityRole="tab"
        accessibilityLabel={t.title}
        accessibilityState={{ selected: focused }}
        onPress={onPress}
        style={({ pressed }) => [styles.tab, pressed && { opacity: 0.6 }]}
      >
        <SymbolView
          name={{ android: t.icon, ios: 'circle', web: t.icon } as never}
          tintColor={color}
          size={26}
        />
        <Text style={[styles.label, { color }]} numberOfLines={1}>
          {t.title}
        </Text>
      </Pressable>
    );
  }

  return (
    <View
      style={[
        styles.bar,
        {
          backgroundColor: c.navBg,
          borderTopColor: c.border,
          paddingBottom: 6 + bottom,
          shadowColor: c.shadow,
        },
      ]}
    >
      <View style={styles.row}>
        {TABS.slice(0, 2).map(tab)}
        <View style={styles.fabSlot}>
          <ScalePressable
            accessibilityLabel="Add. Scan receipt, from gallery, add expense or add money"
            onPress={() => setAddOpen(true)}
            haptic
            scaleTo={0.92}
            style={[styles.fab, glowStyle(c)]}
          >
            <LinearGradient
              colors={c.gradient}
              start={{ x: 1, y: 0 }}
              end={{ x: 0, y: 1 }}
              style={[StyleSheet.absoluteFill, styles.fabFill]}
            />
            <SymbolView
              name={{ android: 'add', ios: 'plus', web: 'add' } as never}
              tintColor="#fff"
              size={32}
            />
          </ScalePressable>
        </View>
        {TABS.slice(2).map(tab)}
      </View>
      <AddSheet visible={addOpen} onClose={() => setAddOpen(false)} />
    </View>
  );
}

export default function TabLayout() {
  return (
    <Tabs tabBar={(props) => <TabBar {...props} />} screenOptions={{ headerShown: false }}>
      <Tabs.Screen name="index" options={{ title: 'Home' }} />
      <Tabs.Screen name="log" options={{ title: 'Daily Log' }} />
      <Tabs.Screen name="items" options={{ title: 'Items' }} />
      <Tabs.Screen name="insights" options={{ title: 'Insights' }} />
      <Tabs.Screen name="settings" options={{ title: 'Settings' }} />
    </Tabs>
  );
}

const styles = StyleSheet.create({
  bar: {
    borderTopWidth: StyleSheet.hairlineWidth,
    paddingTop: 6,
    shadowOffset: { width: 0, height: -4 },
    shadowOpacity: 0.08,
    shadowRadius: 24,
    elevation: 12,
  },
  row: { flexDirection: 'row', alignItems: 'center', height: 56 },
  tab: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 2, minHeight: 48 },
  label: { fontSize: 11, lineHeight: 14, fontWeight: '500' },
  fabSlot: { width: 76, alignItems: 'center' },
  fab: {
    width: 64,
    height: 64,
    borderRadius: 32,
    marginTop: -26,
    alignItems: 'center',
    justifyContent: 'center',
  },
  fabFill: { borderRadius: 32 },
});
