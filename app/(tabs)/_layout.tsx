import { SymbolView } from 'expo-symbols';
import { Tabs } from 'expo-router';
import { StyleSheet, View, type ColorValue } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { usePalette, type Palette } from '@/components/ui';

function TabIcon({
  name,
  color,
  focused,
  c,
}: {
  name: { ios: string; android: string; web: string };
  color: ColorValue;
  focused: boolean;
  c: Palette;
}) {
  return (
    <View style={[styles.pill, focused && { backgroundColor: c.primarySoft }]}>
      <SymbolView name={name as never} tintColor={color} size={21} />
    </View>
  );
}

export default function TabLayout() {
  const c = usePalette();
  // A fixed height replaces React Navigation's own room for the gesture bar, so add it back:
  // without it the labels sit on the gesture line at the very bottom (owner's report 2026-12-09).
  const { bottom } = useSafeAreaInsets();

  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: c.link,
        tabBarInactiveTintColor: c.muted,
        tabBarStyle: {
          backgroundColor: c.card,
          borderTopColor: c.border,
          borderTopWidth: StyleSheet.hairlineWidth,
          height: 64 + bottom,
          paddingTop: 6,
          paddingBottom: 8 + bottom,
        },
        tabBarLabelStyle: {
          fontSize: 11,
          fontWeight: '600',
          marginTop: 2,
        },
        headerShown: true,
        headerStyle: {
          backgroundColor: c.canvas,
        },
        headerShadowVisible: false,
        headerTintColor: c.text,
      }}
    >
      <Tabs.Screen
        name="index"
        options={{
          title: 'Home',
          headerShown: false,
          tabBarIcon: ({ color, focused }) => (
            <TabIcon
              name={{ ios: 'house', android: 'home', web: 'home' }}
              color={color}
              focused={focused}
              c={c}
            />
          ),
        }}
      />
      <Tabs.Screen
        name="log"
        options={{
          title: 'Daily Log',
          headerShown: false,
          tabBarIcon: ({ color, focused }) => (
            <TabIcon
              name={{ ios: 'list.bullet.rectangle', android: 'receipt_long', web: 'receipt_long' }}
              color={color}
              focused={focused}
              c={c}
            />
          ),
        }}
      />
      <Tabs.Screen
        name="items"
        options={{
          title: 'Items',
          headerShown: false,
          tabBarIcon: ({ color, focused }) => (
            <TabIcon
              name={{ ios: 'cart', android: 'shopping_cart', web: 'shopping_cart' }}
              color={color}
              focused={focused}
              c={c}
            />
          ),
        }}
      />
      <Tabs.Screen
        name="insights"
        options={{
          title: 'Insights',
          headerShown: false,
          tabBarIcon: ({ color, focused }) => (
            <TabIcon
              name={{ ios: 'chart.bar', android: 'bar_chart', web: 'bar_chart' }}
              color={color}
              focused={focused}
              c={c}
            />
          ),
        }}
      />
      <Tabs.Screen
        name="settings"
        options={{
          title: 'Settings',
          headerShown: false,
          tabBarIcon: ({ color, focused }) => (
            <TabIcon
              name={{ ios: 'gearshape', android: 'settings', web: 'settings' }}
              color={color}
              focused={focused}
              c={c}
            />
          ),
        }}
      />
    </Tabs>
  );
}

const styles = StyleSheet.create({
  pill: {
    width: 48,
    height: 28,
    borderRadius: 14,
    alignItems: 'center',
    justifyContent: 'center',
  },
});
