/**
 * In-app popups (D97): one at a time, shown by `<DialogHost />` at the app root. The calls mirror
 * the Android ones they replace (`Alert.alert`, `DateTimePickerAndroid.open`), so screens stay
 * small and nothing native is needed.
 */
import { useSyncExternalStore } from 'react';

/** `secondary` looks like Cancel but is a real choice: it never runs on back / tap outside. */
export type AlertButtonStyle = 'default' | 'secondary' | 'cancel' | 'destructive';

export interface AlertButton {
  text: string;
  style?: AlertButtonStyle;
  onPress?: () => void;
}

export interface AlertOptions {
  /** Back button / tap outside closes it (runs the cancel button, if any). Default true. */
  cancelable?: boolean;
  /** Called when the dialog is closed without a button. */
  onDismiss?: () => void;
}

export interface DatePickerOptions {
  /** ISO `YYYY-MM-DD` to start on (selected). */
  value: string;
  /** Latest pickable day (ISO). */
  max?: string | null;
  /** Earliest pickable day (ISO). */
  min?: string | null;
  title?: string;
  /** Days to mark with a dot (e.g. days with spending), asked per shown month. */
  markedDays?: (month: string) => ReadonlySet<string>;
  onPick: (iso: string) => void;
}

export interface TimePickerOptions {
  hour: number;
  minute: number;
  title?: string;
  onPick: (hour: number, minute: number) => void;
}

export type DialogRequest =
  | {
      kind: 'alert';
      id: number;
      title: string;
      message?: string;
      buttons: AlertButton[];
      options: AlertOptions;
    }
  | ({ kind: 'date'; id: number } & DatePickerOptions)
  | ({ kind: 'time'; id: number } & TimePickerOptions);

let current: DialogRequest | null = null;
let nextId = 1;
const listeners = new Set<() => void>();

function set(next: DialogRequest | null) {
  current = next;
  listeners.forEach((l) => l());
}

/** Drop-in for `Alert.alert(title, message, buttons, options)`. Default button: OK. */
export function showAlert(
  title: string,
  message?: string,
  buttons?: AlertButton[],
  options: AlertOptions = {},
): void {
  set({
    kind: 'alert',
    id: nextId++,
    title,
    message,
    buttons: buttons?.length ? buttons : [{ text: 'OK' }],
    options,
  });
}

/** Opens the in-app calendar. `onPick` runs only when a day is chosen. */
export function openDatePicker(options: DatePickerOptions): void {
  set({ kind: 'date', id: nextId++, ...options });
}

/** Opens the in-app time picker. `onPick` runs only when Set is tapped. */
export function openTimePicker(options: TimePickerOptions): void {
  set({ kind: 'time', id: nextId++, ...options });
}

/** Closes the dialog with this id (a newer one opened from a button stays open). */
export function closeDialog(id: number): void {
  if (current?.id === id) set(null);
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function useDialogRequest(): DialogRequest | null {
  return useSyncExternalStore(subscribe, () => current);
}
