/**
 * Small animations for "this was just saved" on Home (owner's request 2026-11-29, D89):
 * `Pop` gives a card a quick bounce whenever `trigger` changes (or slides it in when it's new), and
 * `Glow` starts with a highlight colour that fades away.
 */
import { useEffect, type ReactNode } from 'react';
import type { StyleProp, ViewStyle } from 'react-native';
import Animated, {
  FadeInDown,
  interpolateColor,
  useAnimatedStyle,
  useSharedValue,
  withDelay,
  withSequence,
  withSpring,
  withTiming,
} from 'react-native-reanimated';

/** Bounces when `trigger` changes to a non-null value; slides in on mount when `enter` is true. */
export function Pop({
  trigger,
  enter,
  onLayout,
  style,
  children,
}: {
  trigger: number | null;
  enter?: boolean;
  /** Called with the view's y offset inside its parent. */
  onLayout?: (y: number) => void;
  style?: StyleProp<ViewStyle>;
  children: ReactNode;
}) {
  const scale = useSharedValue(1);
  useEffect(() => {
    if (trigger == null) return;
    scale.value = withDelay(
      350,
      withSequence(withTiming(1.04, { duration: 180 }), withSpring(1, { damping: 9 })),
    );
  }, [trigger, scale]);
  const animated = useAnimatedStyle(() => ({ transform: [{ scale: scale.value }] }));
  return (
    <Animated.View
      entering={enter ? FadeInDown.duration(500).springify() : undefined}
      onLayout={onLayout ? (e) => onLayout(e.nativeEvent.layout.y) : undefined}
      style={[style, animated]}
    >
      {children}
    </Animated.View>
  );
}

/** Background that starts as `color` and fades to transparent over ~2.5 s after mounting. */
export function Glow({
  active,
  color,
  style,
  children,
}: {
  active: boolean;
  color: string;
  style?: StyleProp<ViewStyle>;
  children: ReactNode;
}) {
  const t = useSharedValue(active ? 1 : 0);
  useEffect(() => {
    if (!active) return;
    t.value = 1;
    t.value = withDelay(900, withTiming(0, { duration: 2200 }));
  }, [active, t]);
  const animated = useAnimatedStyle(() => ({
    backgroundColor: interpolateColor(t.value, [0, 1], ['rgba(0,0,0,0)', color]),
  }));
  return <Animated.View style={[style, animated]}>{children}</Animated.View>;
}
