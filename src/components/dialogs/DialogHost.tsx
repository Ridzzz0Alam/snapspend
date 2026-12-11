/**
 * Renders the in-app popups (D97): a centered card on a dimmed background for alerts, the
 * calendar and the time picker. Mounted once in `app/_layout.tsx`; opened through `./store`.
 */
import { SymbolView } from 'expo-symbols';
import { useMemo, useState } from 'react';
import { Modal, Pressable, StyleSheet, useWindowDimensions } from 'react-native';
import Animated, { FadeIn, ZoomIn } from 'react-native-reanimated';

import { Text, View } from '@/components/Themed';
import { usePalette, type Palette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import { isoFromDate } from '@/lib/dates';
import {
  addMonths,
  formatClock12,
  from12Hour,
  isSelectable,
  minuteChoices,
  MONTH_NAMES,
  monthAfter,
  monthBefore,
  monthGrid,
  monthTitle,
  to12Hour,
  WEEKDAY_INITIALS,
} from '@/lib/calendar';

import {
  closeDialog,
  useDialogRequest,
  type AlertButton,
  type DatePickerOptions,
  type DialogRequest,
  type TimePickerOptions,
} from './store';

export function DialogHost() {
  const request = useDialogRequest();
  const c = usePalette();
  if (!request) return null;

  const close = () => closeDialog(request.id);
  // Back button / tap outside.
  const dismiss = () => {
    if (request.kind === 'alert') {
      if (request.options.cancelable === false) return;
      close();
      const cancel = request.buttons.find((b) => b.style === 'cancel');
      if (cancel) cancel.onPress?.();
      else request.options.onDismiss?.();
      return;
    }
    close();
  };

  return (
    <Modal visible transparent animationType="none" statusBarTranslucent onRequestClose={dismiss}>
      <Animated.View entering={FadeIn.duration(150)} style={styles.backdrop}>
        <Pressable
          style={StyleSheet.absoluteFill}
          onPress={dismiss}
          accessibilityRole="button"
          accessibilityLabel="Close"
        />
        <Animated.View
          key={request.id}
          entering={ZoomIn.duration(170)}
          style={[styles.card, { backgroundColor: c.card, borderColor: c.border }]}
        >
          <Body request={request} close={close} c={c} />
        </Animated.View>
      </Animated.View>
    </Modal>
  );
}

function Body({ request, close, c }: { request: DialogRequest; close: () => void; c: Palette }) {
  switch (request.kind) {
    case 'alert':
      return (
        <AlertBody
          title={request.title}
          message={request.message}
          buttons={request.buttons}
          close={close}
          c={c}
        />
      );
    case 'date':
      return <CalendarBody key={request.id} options={request} close={close} c={c} />;
    case 'time':
      return <TimeBody key={request.id} options={request} close={close} c={c} />;
  }
}

// ---------------------------------------------------------------------------------------------
// Alert

function AlertBody({
  title,
  message,
  buttons,
  close,
  c,
}: {
  title: string;
  message?: string;
  buttons: AlertButton[];
  close: () => void;
  c: Palette;
}) {
  // Two short buttons sit side by side; more, or long labels, stack full width.
  const stacked = buttons.length > 2 || buttons.some((b) => b.text.length > 14);
  // Side by side the cancel button goes left; stacked, the main action goes on top.
  const quiet = (b: AlertButton) => b.style === 'cancel' || b.style === 'secondary';
  // Several equal options (pick one): quiet buttons with blue text instead of a stack of blue ones.
  const choices = buttons.filter((b) => !quiet(b) && b.style !== 'destructive').length > 1;
  const ordered = stacked
    ? [...buttons.filter((b) => !quiet(b)), ...buttons.filter(quiet)]
    : [...buttons.filter(quiet), ...buttons.filter((b) => !quiet(b))];
  return (
    <View style={styles.alert}>
      <Text style={styles.title} accessibilityRole="header">
        {title}
      </Text>
      {message ? <Text style={[styles.message, { color: c.muted }]}>{message}</Text> : null}
      <View style={[styles.actions, stacked && styles.actionsStacked]}>
        {ordered.map((b, i) => (
          <DialogButton
            key={`${b.text}-${i}`}
            label={b.text}
            tone={
              b.style === 'cancel' || b.style === 'secondary'
                ? 'plain'
                : b.style === 'destructive'
                  ? 'danger'
                  : choices
                    ? 'choice'
                    : 'primary'
            }
            grow={stacked}
            c={c}
            onPress={() => {
              close();
              b.onPress?.();
            }}
          />
        ))}
      </View>
    </View>
  );
}

function DialogButton({
  label,
  tone,
  onPress,
  grow,
  disabled,
  c,
}: {
  label: string;
  tone: 'primary' | 'danger' | 'plain' | 'choice';
  onPress: () => void;
  grow?: boolean;
  disabled?: boolean;
  c: Palette;
}) {
  const bg = tone === 'primary' ? c.primary : tone === 'danger' ? c.error : c.field;
  const fg = tone === 'plain' ? c.text : tone === 'choice' ? c.link : '#fff';
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled: !!disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: bg },
        grow && styles.buttonGrow,
        (pressed || disabled) && styles.pressed,
      ]}
    >
      <Text style={[styles.buttonText, { color: fg }]}>{label}</Text>
    </Pressable>
  );
}

// ---------------------------------------------------------------------------------------------
// Calendar

function CalendarBody({
  options,
  close,
  c,
}: {
  options: DatePickerOptions;
  close: () => void;
  c: Palette;
}) {
  const { width } = useWindowDimensions();
  const today = isoFromDate(new Date());
  const [month, setMonth] = useState(options.value.slice(0, 7));
  // Tapping the title switches to a month grid with year arrows.
  const [choosingMonth, setChoosingMonth] = useState(false);
  const [year, setYear] = useState(Number(options.value.slice(0, 4)));
  const grid = useMemo(() => monthGrid(month), [month]);
  const { markedDays } = options;
  const marked = useMemo(() => markedDays?.(month) ?? new Set<string>(), [markedDays, month]);
  const cell = Math.min(44, Math.floor((Math.min(width, 420) - 48 - 32) / 7));
  const prevDisabled = monthBefore(addMonths(month, -1), options.min);
  const nextDisabled = monthAfter(addMonths(month, 1), options.max);

  function pick(iso: string) {
    close();
    options.onPick(iso);
  }

  const todayAllowed = isSelectable(today, options.min, options.max);

  return (
    <View style={styles.calendar}>
      {options.title ? (
        <Text style={[styles.overline, { color: c.muted }]}>{options.title}</Text>
      ) : null}
      <View style={styles.calHeader}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={choosingMonth ? 'Back to days' : `${monthTitle(month)}. Choose month`}
          onPress={() => {
            setYear(Number(month.slice(0, 4)));
            setChoosingMonth((v) => !v);
          }}
          style={({ pressed }) => [styles.calTitle, pressed && styles.pressed]}
        >
          <Text style={styles.calTitleText}>
            {choosingMonth ? String(year) : monthTitle(month)}
          </Text>
          <SymbolView
            name={
              {
                android: choosingMonth ? 'expand_less' : 'expand_more',
                ios: 'chevron.down',
                web: 'expand_more',
              } as never
            }
            tintColor={c.muted}
            size={22}
          />
        </Pressable>
        <View style={styles.calArrows}>
          <ArrowButton
            icon="chevron_left"
            label={choosingMonth ? 'Previous year' : 'Previous month'}
            disabled={choosingMonth ? monthBefore(`${year - 1}-12`, options.min) : prevDisabled}
            onPress={() =>
              choosingMonth ? setYear((y) => y - 1) : setMonth((m) => addMonths(m, -1))
            }
            c={c}
          />
          <ArrowButton
            icon="chevron_right"
            label={choosingMonth ? 'Next year' : 'Next month'}
            disabled={choosingMonth ? monthAfter(`${year + 1}-01`, options.max) : nextDisabled}
            onPress={() =>
              choosingMonth ? setYear((y) => y + 1) : setMonth((m) => addMonths(m, 1))
            }
            c={c}
          />
        </View>
      </View>

      {choosingMonth ? (
        <View style={styles.monthGrid}>
          {MONTH_NAMES.map((name, i) => {
            const m = `${year}-${String(i + 1).padStart(2, '0')}`;
            const disabled = monthAfter(m, options.max) || monthBefore(m, options.min);
            const selected = m === month;
            return (
              <Pressable
                key={m}
                accessibilityRole="button"
                accessibilityState={{ disabled, selected }}
                accessibilityLabel={`${name} ${year}`}
                disabled={disabled}
                onPress={() => {
                  setMonth(m);
                  setChoosingMonth(false);
                }}
                style={({ pressed }) => [
                  styles.monthCell,
                  selected && { backgroundColor: c.primary },
                  !selected &&
                    m === today.slice(0, 7) && { borderColor: c.primary, borderWidth: 1.5 },
                  (pressed || disabled) && styles.pressed,
                  disabled && styles.faint,
                ]}
              >
                <Text style={[styles.monthCellText, selected && styles.onPrimary]}>
                  {name.slice(0, 3)}
                </Text>
              </Pressable>
            );
          })}
        </View>
      ) : (
        <View style={styles.clear}>
          <View style={styles.week}>
            {WEEKDAY_INITIALS.map((d, i) => (
              <Text
                key={i}
                style={[styles.weekday, { width: cell, color: i >= 5 ? c.warn : c.muted }]}
              >
                {d}
              </Text>
            ))}
          </View>
          {grid.map((week, w) => (
            <View key={w} style={styles.week}>
              {week.map((d) => {
                const enabled = isSelectable(d.iso, options.min, options.max);
                const selected = d.iso === options.value;
                const isToday = d.iso === today;
                const dot = marked.has(d.iso);
                return (
                  <Pressable
                    key={d.iso}
                    accessibilityRole="button"
                    accessibilityState={{ disabled: !enabled, selected }}
                    accessibilityLabel={`${d.day} ${monthTitle(d.iso.slice(0, 7))}${
                      isToday ? ', today' : ''
                    }${dot ? ', has expenses' : ''}`}
                    disabled={!enabled}
                    onPress={() => pick(d.iso)}
                    style={({ pressed }) => [
                      styles.day,
                      { width: cell, height: cell, borderRadius: cell / 2 },
                      selected && { backgroundColor: c.primary },
                      !selected && isToday && { borderColor: c.primary, borderWidth: 1.5 },
                      pressed && !selected && { backgroundColor: c.field },
                    ]}
                  >
                    <Text
                      style={[
                        styles.dayText,
                        !d.inMonth && { color: c.muted },
                        isToday && !selected && { color: c.primary, fontFamily: FONT.bold },
                        selected && styles.onPrimary,
                        !enabled && styles.faint,
                      ]}
                    >
                      {d.day}
                    </Text>
                    {dot && (
                      <View
                        style={[
                          styles.dot,
                          { backgroundColor: selected ? '#fff' : c.primary },
                          !d.inMonth && styles.faint,
                        ]}
                      />
                    )}
                  </Pressable>
                );
              })}
            </View>
          ))}
        </View>
      )}

      <View style={[styles.actions, styles.calActions]}>
        <DialogButton
          label="Today"
          tone="plain"
          disabled={!todayAllowed}
          onPress={() => pick(today)}
          c={c}
        />
        <View style={styles.spacer} />
        <DialogButton label="Cancel" tone="plain" onPress={close} c={c} />
      </View>
    </View>
  );
}

function ArrowButton({
  icon,
  label,
  disabled,
  onPress,
  c,
}: {
  icon: string;
  label: string;
  disabled: boolean;
  onPress: () => void;
  c: Palette;
}) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.arrow,
        pressed && { backgroundColor: c.field },
        disabled && styles.faint,
      ]}
    >
      <SymbolView
        name={{ android: icon, ios: 'chevron.right', web: icon } as never}
        tintColor={c.text}
        size={24}
      />
    </Pressable>
  );
}

// ---------------------------------------------------------------------------------------------
// Time

/** Hours as on a 12-hour clock (D116); AM / PM is picked below them. */
const HOURS_12 = [12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11];

function TimeBody({
  options,
  close,
  c,
}: {
  options: TimePickerOptions;
  close: () => void;
  c: Palette;
}) {
  const [hour, setHour] = useState(options.hour);
  const [minute, setMinute] = useState(options.minute);
  const minutes = useMemo(() => minuteChoices(options.minute), [options.minute]);
  return (
    <View style={styles.calendar}>
      {options.title ? (
        <Text style={[styles.overline, { color: c.muted }]}>{options.title}</Text>
      ) : null}
      <Text style={styles.clock} accessibilityLiveRegion="polite">
        {formatClock12(hour, minute)}
      </Text>
      <Text style={[styles.section, { color: c.muted }]}>Hour</Text>
      <View style={styles.chips}>
        {HOURS_12.map((h12) => (
          <Chip
            key={h12}
            label={String(h12)}
            selected={h12 === to12Hour(hour).hour12}
            onPress={() => setHour(from12Hour(h12, to12Hour(hour).pm))}
            accessibilityLabel={`${h12} o'clock`}
            c={c}
          />
        ))}
      </View>
      <View style={[styles.chips, { marginTop: 8 }]}>
        {(['AM', 'PM'] as const).map((half) => (
          <Chip
            key={half}
            label={half}
            selected={(half === 'PM') === to12Hour(hour).pm}
            onPress={() => setHour(from12Hour(to12Hour(hour).hour12, half === 'PM'))}
            accessibilityLabel={half}
            c={c}
          />
        ))}
      </View>
      <Text style={[styles.section, { color: c.muted }]}>Minute</Text>
      <View style={styles.chips}>
        {minutes.map((m) => (
          <Chip
            key={m}
            label={`:${String(m).padStart(2, '0')}`}
            selected={m === minute}
            onPress={() => setMinute(m)}
            accessibilityLabel={`${m} minutes`}
            c={c}
          />
        ))}
      </View>
      <View style={styles.actions}>
        <DialogButton label="Cancel" tone="plain" onPress={close} c={c} />
        <DialogButton
          label="Set"
          tone="primary"
          onPress={() => {
            close();
            options.onPick(hour, minute);
          }}
          c={c}
        />
      </View>
    </View>
  );
}

function Chip({
  label,
  selected,
  onPress,
  accessibilityLabel,
  c,
}: {
  label: string;
  selected: boolean;
  onPress: () => void;
  accessibilityLabel: string;
  c: Palette;
}) {
  return (
    <Pressable
      accessibilityRole="radio"
      accessibilityState={{ selected }}
      accessibilityLabel={accessibilityLabel}
      onPress={onPress}
      style={({ pressed }) => [
        styles.chip,
        { backgroundColor: selected ? c.primary : c.field },
        pressed && styles.pressed,
      ]}
    >
      <Text style={[styles.chipText, selected && styles.onPrimary]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.55)',
    justifyContent: 'center',
    alignItems: 'center',
    padding: 24,
  },
  card: {
    width: '100%',
    maxWidth: 420,
    borderRadius: 24,
    borderWidth: StyleSheet.hairlineWidth,
    elevation: 12,
    overflow: 'hidden',
  },
  alert: { padding: 24, gap: 12, backgroundColor: 'transparent' },
  title: { fontSize: 20, fontFamily: FONT.semibold },
  message: { fontSize: 15, lineHeight: 22 },
  actions: {
    flexDirection: 'row',
    justifyContent: 'flex-end',
    gap: 10,
    marginTop: 12,
    backgroundColor: 'transparent',
  },
  actionsStacked: { flexDirection: 'column', alignItems: 'stretch' },
  button: {
    minHeight: 46,
    minWidth: 88,
    paddingHorizontal: 20,
    borderRadius: 23,
    alignItems: 'center',
    justifyContent: 'center',
  },
  buttonGrow: { alignSelf: 'stretch' },
  buttonText: { fontSize: 15, fontFamily: FONT.semibold },
  pressed: { opacity: 0.6 },
  faint: { opacity: 0.3 },
  onPrimary: { color: '#fff', fontFamily: FONT.semibold },
  spacer: { flex: 1, backgroundColor: 'transparent' },
  clear: { backgroundColor: 'transparent' },

  calendar: { padding: 20, backgroundColor: 'transparent' },
  overline: { fontSize: 13, fontFamily: FONT.medium, marginBottom: 4 },
  calHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: 8,
    backgroundColor: 'transparent',
  },
  calTitle: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 2,
    minHeight: 44,
    paddingRight: 8,
    flex: 1,
  },
  calTitleText: { fontSize: 20, fontFamily: FONT.semibold },
  calArrows: { flexDirection: 'row', gap: 4, backgroundColor: 'transparent' },
  arrow: {
    width: 44,
    height: 44,
    borderRadius: 22,
    alignItems: 'center',
    justifyContent: 'center',
  },
  week: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    backgroundColor: 'transparent',
  },
  weekday: { textAlign: 'center', fontSize: 12, fontFamily: FONT.semibold, marginBottom: 4 },
  day: { alignItems: 'center', justifyContent: 'center' },
  dayText: { fontSize: 15 },
  dot: { position: 'absolute', bottom: 5, width: 4, height: 4, borderRadius: 2 },
  calActions: { marginTop: 8, justifyContent: 'flex-start' },
  monthGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'space-between',
    rowGap: 10,
    paddingVertical: 8,
    backgroundColor: 'transparent',
  },
  monthCell: {
    width: '31%',
    minHeight: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
  monthCellText: { fontSize: 15 },

  clock: { fontSize: 48, fontFamily: FONT.semibold, textAlign: 'center', marginVertical: 4 },
  section: { fontSize: 13, fontFamily: FONT.medium, marginTop: 12, marginBottom: 8 },
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 6,
    backgroundColor: 'transparent',
  },
  // Six per row: 24 hours and 12 minutes fill whole rows.
  chip: {
    flexBasis: '14%',
    flexGrow: 1,
    minHeight: 44,
    borderRadius: 12,
    alignItems: 'center',
    justifyContent: 'center',
  },
  chipText: { fontSize: 15 },
});
