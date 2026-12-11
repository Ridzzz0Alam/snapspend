/**
 * Editable receipt form (SPEC §2.2 Review): header fields, item rows, discounts/charges,
 * sanity-check banner and duplicate warning. Holds no state of its own; the screen owns the draft.
 */
import { randomUUID } from 'expo-crypto';
import { memo, useMemo, useState } from 'react';
import { SymbolView } from 'expo-symbols';
import { Pressable, StyleSheet } from 'react-native';

import { openTimePicker } from '@/components/dialogs';
import { db } from '@/db/client';
import { findDuplicates } from '@/db/repository';
import { useCategories, useStoreAliases } from '@/hooks/useLists';
import { formatClock, formatClock12, parseClock } from '@/lib/calendar';
import { PASS_CATEGORY } from '@/lib/categories';
import { parseDisplayDate } from '@/lib/dates';
import { CURRENCIES, formatFt, formatMoney, parseHuf, type Currency } from '@/lib/money';
import { applyStoreAlias } from '@/lib/normalize';
import {
  blankAdjustment,
  blankItem,
  categoryChoice,
  draftTotals,
  PASS_CHOICE,
  TRANSFER_CHOICE,
  withCategoryChoice,
  type AdjustmentDraft,
  type DraftErrors,
  type ItemDraft,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import type { AdjustmentType, ItemUnit } from '@/lib/types';

import { Banner, Field, Picker, Segmented } from './form';
import { Text, View } from './Themed';
import { Button, cardSurface, usePalette } from './ui';

const ADJ_TYPES: readonly AdjustmentType[] = ['discount', 'charge', 'points'];
const ADJ_LABELS: Record<AdjustmentType, string> = {
  discount: 'Discount',
  charge: 'Charge',
  points: 'Points',
};
const UNITS: readonly ItemUnit[] = ['pcs', 'kg'];

export function ReceiptForm({
  draft,
  setDraft,
  errors,
  showItems = true,
  excludeId,
}: {
  draft: ReceiptDraft;
  setDraft: (update: (d: ReceiptDraft) => ReceiptDraft) => void;
  errors: DraftErrors;
  showItems?: boolean;
  /** The receipt being edited (Receipt detail), so it isn't reported as its own duplicate. */
  excludeId?: string;
}) {
  const c = usePalette();
  const categories = useCategories();
  const aliases = useStoreAliases();
  const set =
    <K extends keyof ReceiptDraft>(k: K) =>
    (v: ReceiptDraft[K]) =>
      setDraft((d) => ({ ...d, [k]: v }));

  const updateItem = (key: string, patch: Partial<ItemDraft>) =>
    setDraft((d) => ({
      ...d,
      items: d.items.map((it) => (it.key === key ? { ...it, ...patch } : it)),
    }));
  const removeItem = (key: string) =>
    setDraft((d) => ({ ...d, items: d.items.filter((it) => it.key !== key) }));
  const updateAdj = (key: string, patch: Partial<AdjustmentDraft>) =>
    setDraft((d) => ({
      ...d,
      adjustments: d.adjustments.map((a) => (a.key === key ? { ...a, ...patch } : a)),
    }));
  const removeAdj = (key: string) =>
    setDraft((d) => ({ ...d, adjustments: d.adjustments.filter((a) => a.key !== key) }));

  const totals = draftTotals(draft);
  const hasItems = draft.items.length > 0;
  const transfer = draft.kind === 'transfer';
  const unitName = draft.currency === 'HUF' ? 'Ft' : draft.currency;

  // Duplicate guard (D19): only once store, date and total all parse.
  const duplicates = useMemo(() => {
    const date = parseDisplayDate(draft.date);
    const total = parseHuf(draft.printedTotal);
    // A transfer's form shows the amount sent, not the saved total, so it isn't checked (D113).
    if (draft.kind === 'transfer' || !draft.store.trim() || !date || total == null) return [];
    try {
      return findDuplicates(
        db,
        { store: applyStoreAlias(draft.store, aliases), date, printedTotal: total },
        { excludeId },
      );
    } catch {
      return [];
    }
  }, [draft.kind, draft.store, draft.date, draft.printedTotal, excludeId, aliases]);

  return (
    <View style={[styles.form, { backgroundColor: 'transparent' }]}>
      {duplicates.length > 0 && (
        <Banner tone="warn">
          {`This may be a duplicate. An expense from ${duplicates[0]!.store} on this date with the same total is already saved. You can still save.`}
        </Banner>
      )}

      {showItems && hasItems && (
        <Banner tone={totals.ok ? 'ok' : 'warn'}>
          {totals.ok
            ? `Items add up to the printed total (${formatMoney(totals.printed, draft.currency)}).`
            : `Items add up to ${formatMoney(totals.computed, draft.currency)}, receipt says ${formatMoney(
                totals.printed,
                draft.currency,
              )} (difference ${formatMoney(totals.diff, draft.currency)}). Check the rows below.`}
        </Banner>
      )}

      {draft.simple ? (
        <>
          <Field
            label={transfer ? 'Sent to' : draft.pass ? 'Pass name' : 'Item'}
            placeholder={
              transfer
                ? 'e.g. Mum, Skrill'
                : draft.pass
                  ? 'e.g. DKV monthly pass'
                  : 'e.g. Coffee, phone top-up, T-shirt'
            }
            value={draft.what}
            onChangeText={set('what')}
            error={errors.what}
            autoCapitalize="sentences"
          />
          <CategoryField
            value={categoryChoice(draft)}
            onChange={(choice) =>
              setDraft((d) =>
                withCategoryChoice(
                  d,
                  choice,
                  categories.includes(PASS_CATEGORY) ? PASS_CATEGORY : '',
                ),
              )
            }
            categories={[...categories, TRANSFER_CHOICE, PASS_CHOICE]}
            error={errors.category}
            required
          />
          {!transfer && !draft.pass && (
            <Field
              label="Store (optional)"
              placeholder="e.g. Tesco"
              value={draft.store}
              onChangeText={set('store')}
              error={errors.store}
              autoCapitalize="words"
            />
          )}
        </>
      ) : (
        <Field
          label={transfer ? 'Recipient' : draft.pass ? 'Pass name' : 'Store'}
          placeholder={
            transfer ? 'e.g. Mum, Skrill' : draft.pass ? 'e.g. DKV monthly pass' : undefined
          }
          value={draft.store}
          onChangeText={set('store')}
          error={errors.store}
          autoCapitalize="words"
        />
      )}
      <View style={[styles.row, { backgroundColor: 'transparent' }]}>
        <Field
          label={transfer ? 'Amount sent (Ft)' : 'Total paid'}
          value={draft.printedTotal}
          onChangeText={set('printedTotal')}
          error={errors.printedTotal}
          keyboardType="decimal-pad"
          style={styles.flex2}
        />
        {!transfer && <CurrencyField value={draft.currency} onChange={set('currency')} />}
      </View>
      <View style={[styles.row, { backgroundColor: 'transparent' }]}>
        <Field
          label="Date (DD/MM/YYYY)"
          value={draft.date}
          onChangeText={set('date')}
          error={errors.date}
          keyboardType="numbers-and-punctuation"
          style={styles.flex2}
        />
        <TimeField value={draft.time} onChange={set('time')} error={errors.time} />
      </View>
      <Field
        label="Card last 4 (optional)"
        value={draft.cardLast4}
        onChangeText={set('cardLast4')}
        error={errors.cardLast4}
        keyboardType="number-pad"
      />

      {showItems && (
        <>
          <Text style={styles.heading}>Items ({draft.items.length})</Text>
          {draft.items.map((it, i) => (
            <ItemRow
              key={it.key}
              item={it}
              index={i}
              errors={errors}
              onChange={updateItem}
              onRemove={removeItem}
              categories={categories}
              unitName={unitName}
            />
          ))}
          <Button
            label="+ Add item"
            kind="secondary"
            onPress={() => setDraft((d) => ({ ...d, items: [...d.items, blankItem(randomUUID)] }))}
          />

          <Text style={styles.heading}>Discounts, charges, points</Text>
          {draft.adjustments.length === 0 && (
            <Text style={{ color: c.muted }}>None on this receipt.</Text>
          )}
          {draft.adjustments.map((a) => (
            <View key={a.key} style={[styles.card, cardSurface(c)]}>
              <Segmented
                options={ADJ_TYPES}
                labels={ADJ_LABELS}
                value={a.type}
                onChange={(type) => updateAdj(a.key, { type })}
              />
              <View style={[styles.row, { backgroundColor: 'transparent' }]}>
                <Field
                  placeholder="Label (e.g. Clubcard)"
                  value={a.label}
                  onChangeText={(label) => updateAdj(a.key, { label })}
                  error={errors[`adjustments.${a.key}.label`]}
                  style={styles.flex2}
                  small
                />
                <Field
                  placeholder={unitName}
                  value={a.amount}
                  onChangeText={(amount) => updateAdj(a.key, { amount })}
                  error={errors[`adjustments.${a.key}.amount`]}
                  keyboardType="numeric"
                  style={styles.flex1}
                  small
                />
                <RemoveButton
                  label={`Remove ${a.label || 'adjustment'}`}
                  onPress={() => removeAdj(a.key)}
                />
              </View>
            </View>
          ))}
          <Button
            label="+ Add discount / charge"
            kind="secondary"
            onPress={() =>
              setDraft((d) => ({
                ...d,
                adjustments: [...d.adjustments, blankAdjustment(randomUUID)],
              }))
            }
          />
          <Text style={[styles.hint, { color: c.muted }]}>
            Points (e.g. SPAR Repont) are a way of paying, so they don’t reduce the item total.
          </Text>
        </>
      )}

      {transfer && (
        <>
          <Field
            label="Transfer fee (Ft, optional)"
            value={draft.fee}
            onChangeText={set('fee')}
            error={errors.fee}
            keyboardType="numeric"
          />
          <View style={[styles.row, { backgroundColor: 'transparent' }]}>
            <Field
              label="Amount received (optional)"
              value={draft.receivedAmount}
              onChangeText={set('receivedAmount')}
              error={errors.receivedAmount}
              keyboardType="decimal-pad"
              style={styles.flex2}
            />
            <Field
              label="Currency"
              value={draft.receivedCurrency}
              onChangeText={(v) => set('receivedCurrency')(v.toUpperCase().slice(0, 3))}
              error={errors.receivedCurrency}
              placeholder="BDT"
              autoCapitalize="characters"
              style={styles.flex1}
            />
          </View>
          <Text style={[styles.hint, { color: c.muted }]}>
            {(() => {
              const sent = parseHuf(draft.printedTotal) ?? 0;
              const fee = parseHuf(draft.fee) ?? 0;
              return fee > 0
                ? `${formatFt(sent + fee)} leaves your balance. Transfers aren't counted as spending.`
                : "Transfers lower your balance but aren't counted as spending.";
            })()}
          </Text>
        </>
      )}

      {draft.pass && !transfer && (
        <View style={[styles.row, { backgroundColor: 'transparent' }]}>
          <Field
            label="Valid from"
            value={draft.validFrom}
            onChangeText={set('validFrom')}
            error={errors.validFrom}
            placeholder="DD/MM/YYYY"
            keyboardType="numbers-and-punctuation"
            style={styles.flex1}
          />
          <Field
            label="Valid until"
            value={draft.validUntil}
            onChangeText={set('validUntil')}
            error={errors.validUntil}
            placeholder="DD/MM/YYYY"
            keyboardType="numbers-and-punctuation"
            style={styles.flex1}
          />
        </View>
      )}

      {!showItems && !transfer && !draft.simple && (
        <CategoryField value={draft.category} onChange={set('category')} categories={categories} />
      )}

      <Field label="Note (optional)" value={draft.note} onChangeText={set('note')} />
    </View>
  );
}

const ItemRow = memo(function ItemRow({
  item,
  index,
  errors,
  onChange,
  onRemove,
  categories,
  unitName,
}: {
  item: ItemDraft;
  index: number;
  errors: DraftErrors;
  onChange: (key: string, patch: Partial<ItemDraft>) => void;
  onRemove: (key: string) => void;
  categories: readonly string[];
  /** `Ft`, `EUR` or `USD` (D117). */
  unitName: string;
}) {
  const c = usePalette();
  const [picking, setPicking] = useState(false);
  const err = (f: string) => errors[`items.${item.key}.${f}`];
  return (
    <View style={[styles.card, cardSurface(c)]}>
      <View style={[styles.row, { backgroundColor: 'transparent' }]}>
        <Field
          placeholder={`Item ${index + 1} (English name)`}
          value={item.nameEn}
          onChangeText={(nameEn) => onChange(item.key, { nameEn })}
          error={err('nameEn')}
          style={styles.flex2}
          small
        />
        <RemoveButton
          label={`Remove ${item.nameEn || `item ${index + 1}`}`}
          onPress={() => onRemove(item.key)}
        />
      </View>
      {item.nameOriginal ? (
        <Text style={[styles.original, { color: c.muted }]} numberOfLines={2}>
          {item.nameOriginal}
          {item.sizeLabel ? `, ${item.sizeLabel}` : ''}
        </Text>
      ) : null}
      <View style={[styles.row, { backgroundColor: 'transparent' }]}>
        <Field
          label="Qty"
          value={item.quantity}
          onChangeText={(quantity) => onChange(item.key, { quantity })}
          error={err('quantity')}
          keyboardType="decimal-pad"
          style={styles.flex1}
          small
        />
        <View style={[styles.unit, { backgroundColor: 'transparent' }]}>
          <Text style={[styles.smallLabel, { color: c.muted }]}>Unit</Text>
          <Segmented
            options={UNITS}
            value={item.unit}
            onChange={(unit) => onChange(item.key, { unit })}
          />
        </View>
        <Field
          label={item.unit === 'kg' ? `${unitName}/kg` : `Unit ${unitName}`}
          value={item.unitPrice}
          onChangeText={(unitPrice) => onChange(item.key, { unitPrice })}
          error={err('unitPrice')}
          keyboardType="numeric"
          style={styles.flex1}
          small
        />
        <Field
          label={`Total ${unitName}`}
          value={item.lineTotal}
          onChangeText={(lineTotal) => onChange(item.key, { lineTotal })}
          error={err('lineTotal')}
          keyboardType="numeric"
          style={styles.flex1}
          small
        />
      </View>
      <Picker
        label="Category"
        value={item.category}
        options={categories}
        onChange={(category) => onChange(item.key, { category })}
        visible={picking}
        setVisible={setPicking}
      />
    </View>
  );
});

const NO_CATEGORY = '(none)';

function CategoryField({
  value,
  onChange,
  categories,
  error,
  required = false,
}: {
  value: string;
  onChange: (v: string) => void;
  categories: readonly string[];
  error?: string;
  /** The simple form (D116): a category must be picked, so there is no "(none)". */
  required?: boolean;
}) {
  const c = usePalette();
  const [picking, setPicking] = useState(false);
  return (
    <View style={[styles.form, { backgroundColor: 'transparent', gap: 4 }]}>
      <Text style={[styles.smallLabel, { color: c.muted }]}>
        {required ? 'Category' : 'Category (optional)'}
      </Text>
      <Picker
        label="Category"
        value={value || (required ? PICK_CATEGORY : NO_CATEGORY)}
        options={required ? categories : [NO_CATEGORY, ...categories]}
        onChange={(v) => onChange(v === NO_CATEGORY ? '' : v)}
        visible={picking}
        setVisible={setPicking}
      />
      {error ? <Text style={[styles.hint, { color: c.error }]}>{error}</Text> : null}
    </View>
  );
}

const PICK_CATEGORY = 'Pick a category';

/** HUF, EUR or USD (D117): what the amounts on this receipt are in. Nothing is converted. */
function CurrencyField({ value, onChange }: { value: Currency; onChange: (v: Currency) => void }) {
  const c = usePalette();
  const [picking, setPicking] = useState(false);
  return (
    <View style={[styles.flex1, { backgroundColor: 'transparent', gap: 6 }]}>
      <Text style={[styles.timeLabel, { color: c.muted }]}>Currency</Text>
      <Picker
        label="Currency"
        value={value}
        options={CURRENCIES}
        onChange={(v) => onChange(v as Currency)}
        visible={picking}
        setVisible={setPicking}
      />
    </View>
  );
}

/** Time as `3:05 PM`; tapping it opens the time picker (D116). Stored as `HH:MM`. */
function TimeField({
  value,
  onChange,
  error,
}: {
  value: string;
  onChange: (v: string) => void;
  error?: string;
}) {
  const c = usePalette();
  const clock = parseClock(value);
  const shown = clock ? formatClock12(clock.hour, clock.minute) : value.trim() || 'Set time';
  return (
    <View style={[styles.flex1, { backgroundColor: 'transparent', gap: 6 }]}>
      <Text style={[styles.timeLabel, { color: c.muted }]}>Time</Text>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Time: ${shown}. Change`}
        onPress={() => {
          const now = new Date();
          openTimePicker({
            hour: clock?.hour ?? now.getHours(),
            minute: clock?.minute ?? now.getMinutes(),
            onPick: (hour, minute) => onChange(formatClock(hour, minute)),
          });
        }}
        style={[
          styles.timeButton,
          { backgroundColor: c.card, borderColor: error ? c.error : c.inputBorder },
        ]}
      >
        <Text numberOfLines={1} style={[styles.flex1, !clock && { color: c.muted }]}>
          {shown}
        </Text>
      </Pressable>
      {error ? <Text style={[styles.hint, { color: c.error }]}>{error}</Text> : null}
    </View>
  );
}

function RemoveButton({ label, onPress }: { label: string; onPress: () => void }) {
  const c = usePalette();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      onPress={onPress}
      hitSlop={6}
      style={styles.remove}
    >
      <SymbolView
        name={{ android: 'close', ios: 'xmark', web: 'close' } as never}
        tintColor={c.error}
        size={22}
      />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  form: { gap: 12 },
  row: { flexDirection: 'row', gap: 8, alignItems: 'flex-start' },
  flex1: { flex: 1 },
  flex2: { flex: 2 },
  heading: { fontSize: 15, fontWeight: '700', marginTop: 6 },
  card: { borderRadius: 16, padding: 12, gap: 10 },
  original: { fontSize: 12 },
  unit: { gap: 4, width: 96 },
  smallLabel: { fontSize: 12, fontWeight: '500' },
  hint: { fontSize: 12 },
  remove: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
  timeLabel: { fontSize: 14, lineHeight: 20, marginLeft: 2 },
  timeButton: {
    minHeight: 48,
    borderWidth: 1,
    borderRadius: 14,
    paddingHorizontal: 12,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
  },
});
