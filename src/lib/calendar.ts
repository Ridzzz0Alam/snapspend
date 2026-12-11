/**
 * Pure helpers for the in-app calendar and time picker (D97). Months are `YYYY-MM`, days ISO
 * `YYYY-MM-DD` (D20). Weeks start on Monday, as in Hungary.
 */

const pad = (n: number) => String(n).padStart(2, '0');

export interface CalendarCell {
  /** ISO date of this cell. */
  iso: string;
  /** Day of the month (1–31). */
  day: number;
  /** False for the leading / trailing days of the neighbouring months. */
  inMonth: boolean;
}

/** Number of days in a `YYYY-MM` month. */
export function daysInMonth(month: string): number {
  const [y = 1970, m = 1] = month.split('-').map(Number);
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

/** `YYYY-MM` moved by `delta` months. */
export function addMonths(month: string, delta: number): string {
  const [y = 1970, m = 1] = month.split('-').map(Number);
  const index = y * 12 + (m - 1) + delta;
  return `${Math.floor(index / 12)}-${pad((index % 12) + 1)}`;
}

/**
 * The month as whole weeks (Monday first), padded with the neighbouring months' days. Always six
 * rows, so the calendar card keeps its height when stepping through months.
 */
export function monthGrid(month: string): CalendarCell[][] {
  const [y = 1970, m = 1] = month.split('-').map(Number);
  // 0 = Monday … 6 = Sunday.
  const firstWeekday = (new Date(Date.UTC(y, m - 1, 1)).getUTCDay() + 6) % 7;
  const weeks: CalendarCell[][] = [];
  for (let w = 0; w < 6; w++) {
    const week: CalendarCell[] = [];
    for (let d = 0; d < 7; d++) {
      const dt = new Date(Date.UTC(y, m - 1, 1 + w * 7 + d - firstWeekday));
      const cellMonth = `${dt.getUTCFullYear()}-${pad(dt.getUTCMonth() + 1)}`;
      week.push({
        iso: `${cellMonth}-${pad(dt.getUTCDate())}`,
        day: dt.getUTCDate(),
        inMonth: cellMonth === month,
      });
    }
    weeks.push(week);
  }
  return weeks;
}

/** One-letter weekday headings, Monday first. */
export const WEEKDAY_INITIALS = ['M', 'T', 'W', 'T', 'F', 'S', 'S'] as const;

export const MONTH_NAMES = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
] as const;

/** `2026-12` → `December 2026`. */
export function monthTitle(month: string): string {
  const [y = 1970, m = 1] = month.split('-').map(Number);
  return `${MONTH_NAMES[m - 1]} ${y}`;
}

/** Whether a day can be picked: on or before `max` and on or after `min` (ISO strings compare). */
export function isSelectable(iso: string, min?: string | null, max?: string | null): boolean {
  if (max && iso > max) return false;
  if (min && iso < min) return false;
  return true;
}

/** Whether a whole month lies after `max` (its first day is later). */
export function monthAfter(month: string, max?: string | null): boolean {
  return !!max && `${month}-01` > max;
}

/** Whether a whole month lies before `min` (its last day is earlier). */
export function monthBefore(month: string, min?: string | null): boolean {
  return !!min && `${month}-${pad(daysInMonth(month))}` < min;
}

/** `{ hour: 23, minute: 30 }` → `23:30`. */
export function formatClock(hour: number, minute: number): string {
  return `${pad(hour)}:${pad(minute)}`;
}

/** `{ hour: 15, minute: 5 }` → `3:05 PM`, `0:30` → `12:30 AM` (shown on screen, D116). */
export function formatClock12(hour: number, minute: number): string {
  const { hour12, pm } = to12Hour(hour);
  return `${hour12}:${pad(minute)} ${pm ? 'PM' : 'AM'}`;
}

/** 0–23 → 1–12 plus AM/PM. */
export function to12Hour(hour: number): { hour12: number; pm: boolean } {
  return { hour12: hour % 12 === 0 ? 12 : hour % 12, pm: hour >= 12 };
}

/** 1–12 plus AM/PM → 0–23. */
export function from12Hour(hour12: number, pm: boolean): number {
  return (hour12 % 12) + (pm ? 12 : 0);
}

/** A stored `HH:MM` as hour and minute, or null when empty or malformed. */
export function parseClock(value: string): { hour: number; minute: number } | null {
  const m = /^(\d{1,2})[:.](\d{2})$/.exec(value.trim());
  if (!m) return null;
  const hour = Number(m[1]);
  const minute = Number(m[2]);
  return hour <= 23 && minute <= 59 ? { hour, minute } : null;
}

/** Minutes offered by the time picker: every 5 minutes, plus the current one if it is off-grid. */
export function minuteChoices(current: number): number[] {
  const grid = Array.from({ length: 12 }, (_, i) => i * 5);
  return grid.includes(current) ? grid : [...grid, current].sort((a, b) => a - b);
}
