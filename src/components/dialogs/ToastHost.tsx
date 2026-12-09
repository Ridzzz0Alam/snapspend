/** Shows the current toast (D110) as a pill above the bottom of the screen. */
import { SymbolView } from 'expo-symbols';
import { StyleSheet, View } from 'react-native';
import Animated, { FadeInDown, FadeOut } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Text } from '@/components/Themed';

import { useToast } from './toast';

export function ToastHost() {
  const toast = useToast();
  const insets = useSafeAreaInsets();
  if (!toast) return null;
  return (
    <View pointerEvents="none" style={[styles.wrap, { bottom: insets.bottom + 96 }]}>
      <Animated.View
        key={toast.id}
        entering={FadeInDown.duration(180)}
        exiting={FadeOut.duration(200)}
        style={styles.pill}
        accessibilityLiveRegion="polite"
        accessibilityRole="alert"
      >
        <SymbolView
          name={
            { android: 'check_circle', ios: 'checkmark.circle.fill', web: 'check_circle' } as never
          }
          tintColor="#4ADE80"
          size={20}
        />
        <Text style={styles.text}>{toast.text}</Text>
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { position: 'absolute', left: 16, right: 16, alignItems: 'center' },
  pill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    maxWidth: '100%',
    paddingVertical: 12,
    paddingHorizontal: 18,
    borderRadius: 999,
    backgroundColor: 'rgba(17,24,39,0.94)',
    elevation: 6,
  },
  text: { color: '#fff', fontSize: 15, fontWeight: '600', flexShrink: 1 },
});
