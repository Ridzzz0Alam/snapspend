/**
 * Manual "Add expense" (SPEC §2.3): card-only slips with no item list and non-receipt spending.
 * Saved as a receipt with zero items: `total_only` when a slip photo is attached, else `manual` (D56).
 * The switch at the top (D113) also adds a transfer (kind `transfer`, not counted as spending) or a
 * pass (an expense with valid-from and valid-until days). `?mode=transfer|pass` opens on that tab.
 */
import * as ImagePicker from 'expo-image-picker';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Image, KeyboardAvoidingView, ScrollView, StyleSheet } from 'react-native';

import { Banner, Segmented } from '@/components/form';
import { ReceiptForm } from '@/components/ReceiptForm';
import { Text, View } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { saveReceipt } from '@/hooks/saveReceipt';
import { isoFromDate } from '@/lib/dates';
import { useNormalizeOptions } from '@/hooks/useLists';
import { PASS_CATEGORY } from '@/lib/categories';
import {
  draftMode,
  emptyDraft,
  validateDraft,
  withMode,
  type DraftErrors,
  type ExpenseMode,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import type { CompressedPage } from '@/lib/scanQueue';
import { compressPage, deleteTempFiles } from '@/media/receiptImages';

const MODES: readonly ExpenseMode[] = ['expense', 'transfer', 'pass'];
const MODE_LABELS: Record<ExpenseMode, string> = {
  expense: 'Expense',
  transfer: 'Transfer',
  pass: 'Pass',
};
const MODE_HINTS: Record<ExpenseMode, string> = {
  expense:
    'For card-only slips without an item list, or spending without a receipt (top-ups, clothes, coffee machine).',
  transfer:
    'Money sent to someone: home, a friend, Skrill. It lowers your balance but stays out of the spending totals and the Daily Log.',
  pass: 'A bus, tram or train pass. The 23:30 notification reminds you the evening before it ends.',
};

export default function NewExpenseScreen() {
  const c = usePalette();
  const lists = useNormalizeOptions();
  const params = useLocalSearchParams<{ mode?: string }>();
  const [draft, setDraftState] = useState<ReceiptDraft>(() => {
    const blank = emptyDraft('manual', isoFromDate(new Date()));
    const start = params.mode === 'transfer' || params.mode === 'pass' ? params.mode : 'expense';
    return start === 'expense' ? blank : withMode(blank, start, PASS_CATEGORY);
  });
  const mode = draftMode(draft);
  // The pass category, if the owner still has it (D113).
  const passCategory = lists.categories?.includes(PASS_CATEGORY) ? PASS_CATEGORY : '';
  const [errors, setErrors] = useState<DraftErrors>({});
  const [photo, setPhoto] = useState<CompressedPage | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  const setDraft = (update: (d: ReceiptDraft) => ReceiptDraft) => setDraftState(update);

  async function pickPhoto() {
    setMessage(null);
    const res = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], quality: 1 });
    if (res.canceled || !res.assets[0]) return;
    setBusy(true);
    try {
      const page = await compressPage(res.assets[0].uri);
      if (photo) deleteTempFiles([photo.uri]);
      setPhoto(page);
    } catch {
      setMessage('This photo could not be opened.');
    } finally {
      setBusy(false);
    }
  }

  function removePhoto() {
    if (photo) deleteTempFiles([photo.uri]);
    setPhoto(null);
  }

  function onSave() {
    const kind = mode === 'transfer' ? 'transfer' : photo ? 'total_only' : 'manual';
    const result = validateDraft({ ...draft, kind }, lists);
    if (!result.ok) {
      setErrors(result.errors);
      setMessage(`Fix ${Object.keys(result.errors).length} highlighted field(s) first.`);
      return;
    }
    const saved = saveReceipt(result.input, photo ? [photo] : []);
    if (!saved.ok) {
      setMessage(saved.message);
      return;
    }
    if (photo) deleteTempFiles([photo.uri]);
    showToast(`${MODE_LABELS[mode]} saved`, 'ok');
    router.dismissAll();
    if (mode === 'transfer') {
      // Transfers aren't on Home's day list; show the month's transfers instead (D113).
      router.navigate({ pathname: '/transfers', params: { month: result.input.date.slice(0, 7) } });
      return;
    }
    // Land on Home with the new entry highlighted (D89).
    router.navigate({ pathname: '/', params: { saved: saved.id, date: result.input.date } });
  }

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <View style={[styles.card, cardSurface(c)]}>
          <Segmented
            options={MODES}
            labels={MODE_LABELS}
            value={mode}
            onChange={(m) => {
              setErrors({});
              setMessage(null);
              setDraftState((d) => withMode(d, m, passCategory));
            }}
          />
          <Text style={{ color: c.muted, fontSize: 13 }}>{MODE_HINTS[mode]}</Text>
          <ReceiptForm draft={draft} setDraft={setDraft} errors={errors} showItems={false} />
        </View>

        <Text style={[styles.label, { color: c.muted }]}>Photo (optional)</Text>
        {photo ? (
          <View style={[styles.photoRow, { backgroundColor: 'transparent' }]}>
            <Image
              source={{ uri: photo.uri }}
              style={styles.photo}
              accessibilityLabel="Slip photo"
            />
            <Button label="Remove photo" kind="secondary" onPress={removePhoto} />
          </View>
        ) : (
          <Button
            label={
              busy
                ? 'Preparing photo…'
                : mode === 'transfer'
                  ? 'Add a screenshot or slip'
                  : 'Add photo of the slip'
            }
            kind="secondary"
            onPress={pickPhoto}
            disabled={busy}
          />
        )}

        {message && <Banner tone="error">{message}</Banner>}
        <Button label="Save" onPress={onSave} disabled={busy} style={styles.save} />
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  container: { padding: 12, gap: 12, paddingBottom: 40 },
  card: { borderRadius: 18, padding: 14, gap: 12 },
  label: { fontSize: 13, fontWeight: '500', marginLeft: 2 },
  photoRow: { flexDirection: 'row', gap: 12, alignItems: 'center' },
  photo: { width: 90, height: 120, borderRadius: 12, backgroundColor: '#888' },
  save: { minHeight: 46, marginTop: 6 },
});
