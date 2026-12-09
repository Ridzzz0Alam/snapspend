/**
 * Settings building blocks (D76): grouped rounded cards of rows, like Android's own Settings.
 * A row has a tinted icon, a title, an optional one-line summary, and a chevron when it opens a
 * page. Used by the Settings tab and its sub-pages.
 */
import { SymbolView, type SFSymbol } from 'expo-symbols';
import { Children, Fragment, isValidElement, type ReactNode } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Switch } from 'react-native';

import { Text, View } from './Themed';
import { cardSurface, usePalette } from './ui';

/** Android Material symbol names (see expo-symbols' symbols.json). */
export type IconName = string;

export function SettingsGroup({
  title,
  footer,
  plain,
  children,
}: {
  title?: string;
  footer?: ReactNode;
  /** Rows without icons: dividers start at the text edge instead of after the icon. */
  plain?: boolean;
  children: ReactNode;
}) {
  const c = usePalette();
  const rows = Children.toArray(children).filter(isValidElement);
  return (
    <View style={styles.group}>
      {title ? (
        <Text style={[styles.groupTitle, { color: c.muted }]} accessibilityRole="header">
          {title}
        </Text>
      ) : null}
      <View style={[styles.card, cardSurface(c)]}>
        {rows.map((row, i) => (
          <Fragment key={row.key ?? i}>
            {i > 0 && (
              <View
                style={[
                  styles.divider,
                  plain && styles.plainDivider,
                  { backgroundColor: c.border },
                ]}
              />
            )}
            {row}
          </Fragment>
        ))}
      </View>
      {footer ? (
        typeof footer === 'string' ? (
          <Text style={[styles.footer, { color: c.muted }]}>{footer}</Text>
        ) : (
          footer
        )
      ) : null}
    </View>
  );
}

export function SettingsRow({
  icon,
  title,
  subtitle,
  subtitleTone,
  onPress,
  chevron = !!onPress,
  busy,
  disabled,
  selected,
  switchValue,
  danger,
}: {
  icon?: IconName;
  title: string;
  subtitle?: string;
  subtitleTone?: 'muted' | 'warn' | 'ok';
  onPress?: () => void;
  /** Shows › (opens a page). Defaults to true when the row is tappable. */
  chevron?: boolean;
  busy?: boolean;
  disabled?: boolean;
  /** Radio-style choice rows: shows a check mark instead of a chevron. */
  selected?: boolean;
  /** On/off rows: shows a switch; tapping the row flips it (`onPress`). */
  switchValue?: boolean;
  danger?: boolean;
}) {
  const c = usePalette();
  const subColor = { muted: c.muted, warn: c.warn, ok: c.ok }[subtitleTone ?? 'muted'];
  const tint = danger
    ? c.error
    : subtitleTone === 'warn'
      ? c.warn
      : subtitleTone === 'ok'
        ? c.ok
        : c.onPrimarySoft;
  const iconBg = danger
    ? c.errorBg
    : subtitleTone === 'warn'
      ? c.warnBg
      : subtitleTone === 'ok'
        ? c.okBg
        : c.primarySoft;
  const radio = selected !== undefined;
  const toggle = switchValue !== undefined;
  return (
    <Pressable
      accessibilityRole={toggle ? 'switch' : radio ? 'radio' : 'button'}
      accessibilityState={{
        disabled: !!(disabled || busy),
        selected: radio ? selected : undefined,
        checked: toggle ? switchValue : undefined,
      }}
      accessibilityLabel={subtitle ? `${title}. ${subtitle}` : title}
      disabled={!onPress || disabled || busy}
      onPress={onPress}
      android_ripple={{ color: c.border }}
      style={({ pressed }) => [
        styles.row,
        pressed && { backgroundColor: c.field },
        disabled && styles.dim,
      ]}
    >
      {icon ? (
        <View style={[styles.iconWrap, { backgroundColor: iconBg }]}>
          <SymbolView
            name={{ android: icon, ios: icon as SFSymbol, web: icon } as never}
            tintColor={tint}
            size={18}
          />
        </View>
      ) : null}
      <View style={styles.text}>
        <Text style={[styles.title, danger && { color: c.error }]}>{title}</Text>
        {subtitle ? (
          <Text style={[styles.subtitle, { color: subColor }]} numberOfLines={2}>
            {subtitle}
          </Text>
        ) : null}
      </View>
      {busy ? (
        <ActivityIndicator />
      ) : toggle ? (
        <Switch
          value={switchValue}
          onValueChange={onPress}
          disabled={disabled}
          trackColor={{ true: c.primary, false: c.border }}
          thumbColor="#fff"
          importantForAccessibility="no"
        />
      ) : radio ? (
        <View style={{ opacity: selected ? 1 : 0, backgroundColor: 'transparent' }}>
          <SymbolView
            name={{ android: 'check', ios: 'checkmark', web: 'check' } as never}
            tintColor={c.primary}
            size={22}
          />
        </View>
      ) : chevron ? (
        <SymbolView
          name={{ android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never}
          tintColor={c.muted}
          size={22}
        />
      ) : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  group: { gap: 6, backgroundColor: 'transparent' },
  groupTitle: {
    fontSize: 11,
    fontWeight: '600',
    marginLeft: 14,
    letterSpacing: 0.6,
    textTransform: 'uppercase',
  },
  card: {
    borderRadius: 16,
    overflow: 'hidden',
  },
  divider: { height: StyleSheet.hairlineWidth, marginLeft: 60 },
  plainDivider: { marginLeft: 14 },
  footer: { fontSize: 12, lineHeight: 16, marginHorizontal: 14 },
  row: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 14,
    paddingVertical: 8,
    gap: 12,
  },
  dim: { opacity: 0.5 },
  iconWrap: {
    width: 34,
    height: 34,
    borderRadius: 17,
    alignItems: 'center',
    justifyContent: 'center',
  },
  text: { flex: 1, gap: 1, backgroundColor: 'transparent' },
  title: { fontSize: 15, fontWeight: '500' },
  subtitle: { fontSize: 12, lineHeight: 16 },
  check: { fontSize: 17, fontWeight: '700' },
});
