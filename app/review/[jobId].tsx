/**
 * Review screen (SPEC §2.2 step 3): always shown before saving a scanned receipt.
 * Edit everything, then Save (one transaction), Retry with Gemini, or Discard.
 */
import { randomUUID } from 'expo-crypto';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import {
  ActivityIndicator,
  Image,
  KeyboardAvoidingView,
  ScrollView,
  StyleSheet,
} from 'react-native';

import { showAlert } from '@/components/dialogs';

import { Banner } from '@/components/form';
import { ReceiptForm } from '@/components/ReceiptForm';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { db } from '@/db/client';
import { walletCandidatesFor, type WalletExpense } from '@/db/wallet';
import { attachReceipt, saveReceipt, type SaveResult } from '@/hooks/saveReceipt';
import { useNormalizeOptions } from '@/hooks/useLists';
import { removeJob, retryJob, useScanJob } from '@/hooks/useScanQueue';
import { isoFromDate } from '@/lib/dates';
import { formatFt } from '@/lib/money';
import { normalizeReceipt, type NormalizeOptions } from '@/lib/normalize';
import {
  draftFromExtracted,
  emptyDraft,
  validateDraft,
  type DraftErrors,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import type { ScanJob } from '@/lib/scanQueue';
import { daysApart, describeWalletMatch } from '@/lib/wallet';

export default function ReviewScreen() {
  const { jobId } = useLocalSearchParams<{ jobId: string }>();
  const job = useScanJob(jobId);
  const c = usePalette();

  if (!job) {
    return (
      <View style={styles.center}>
        <Text>This receipt is no longer in the queue.</Text>
        <Button label="Back" onPress={() => router.back()} />
      </View>
    );
  }

  if (job.status !== 'ready' && job.status !== 'failed') {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" />
        <Text style={{ color: c.muted }}>Reading the receipt with Gemini…</Text>
      </View>
    );
  }

  // Re-mount the form whenever Gemini produces a new answer (after Retry).
  return <ReviewForm key={job.extracted?.rawJson ?? `failed-${job.id}`} job={job} />;
}

function initialDraft(job: ScanJob, options: NormalizeOptions): ReceiptDraft {
  if (job.extracted) {
    return draftFromExtracted(
      normalizeReceipt(job.extracted.receipt, options),
      job.extracted.rawJson,
      randomUUID,
    );
  }
  // Gemini's answer was unusable: start from a blank scanned receipt, keep its raw text.
  return {
    ...emptyDraft('scanned', isoFromDate(new Date())),
    rawGeminiJson: job.error?.rawText ?? null,
  };
}

function ReviewForm({ job }: { job: ScanJob }) {
  const c = usePalette();
  const lists = useNormalizeOptions();
  const [draft, setDraftState] = useState(() => initialDraft(job, lists));
  const [errors, setErrors] = useState<DraftErrors>({});
  const [saveError, setSaveError] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);

  const setDraft = (update: (d: ReceiptDraft) => ReceiptDraft) => {
    setDraftState(update);
    setDirty(true);
  };

  function onSave() {
    const result = validateDraft(draft, lists);
    if (!result.ok) {
      setErrors(result.errors);
      setSaveError(`Fix ${Object.keys(result.errors).length} highlighted field(s) first.`);
      return;
    }
    setErrors({});
    const input = result.input;

    const finish = (saved: SaveResult) => {
      if (!saved.ok) {
        setSaveError(saved.message);
        return;
      }
      removeJob(job.id); // also deletes the temporary compressed copies
      // Land on Home with the receipt highlighted (D89).
      router.dismissAll();
      router.navigate({ pathname: '/', params: { saved: saved.id, date: input.date } });
    };
    const separate = () => finish(saveReceipt(input, job.pages));
    const attachTo = (walletId: string) => finish(attachReceipt(walletId, input, job.pages));

    // "Attach receipt" on a Wallet expense: no question, that's what it was scanned for (D94).
    if (job.attachTo) return attachTo(job.attachTo);

    // A Google Wallet payment for this purchase may already be saved (D78): never merge without asking.
    // Wallet payments are in Ft, so a EUR / USD receipt is never offered as a match (D117).
    if (input.currency !== 'HUF') return separate();
    const { exact, near } = walletCandidatesFor(db, input);
    const line = (w: WalletExpense) => describeWalletMatch(w, formatFt);
    if (exact.length === 1) {
      const w = exact[0]!;
      showAlert(
        'Attach to the Google Wallet payment?',
        `${line(w)} was paid with Google Wallet. Attach this receipt to it so it isn't counted twice?`,
        [
          { text: 'Save as separate', style: 'secondary', onPress: separate },
          { text: 'Attach', onPress: () => attachTo(w.id) },
        ],
        { cancelable: true },
      );
      return;
    }
    if (exact.length > 1) {
      // The closest payments first (D97: the in-app dialog has room for more than Android's three).
      const closest = [...exact]
        .sort((a, b) => daysApart(a.date, input.date) - daysApart(b.date, input.date))
        .slice(0, 4);
      showAlert(
        'Which Google Wallet payment is this?',
        `${exact.length} payments of ${formatFt(input.printedTotal)} are waiting for a receipt. Attach this receipt to:`,
        [
          ...closest.map((w) => ({
            text: `${w.date.slice(5).split('-').reverse().join('/')}${w.time ? ` ${w.time}` : ''}, ${w.store}`,
            onPress: () => attachTo(w.id),
          })),
          { text: 'Save as separate', style: 'secondary' as const, onPress: separate },
        ],
        { cancelable: true },
      );
      return;
    }
    if (near.length) {
      const w = near[0]!;
      showAlert(
        'Possible match',
        `Google Wallet paid ${formatFt(w.total)} at ${w.store} that day; this receipt says ${formatFt(
          input.printedTotal,
        )}. Attach the receipt to that payment?`,
        [
          { text: 'Save as separate', style: 'secondary', onPress: separate },
          { text: 'Attach', onPress: () => attachTo(w.id) },
        ],
        { cancelable: true },
      );
      return;
    }
    separate();
  }

  function confirm(title: string, message: string, action: string, run: () => void) {
    if (!dirty) return run();
    showAlert(title, message, [
      { text: 'Cancel', style: 'cancel' },
      { text: action, style: 'destructive', onPress: run },
    ]);
  }

  const onRetry = () =>
    confirm('Read again?', 'Your edits on this screen will be replaced.', 'Read again', () =>
      retryJob(job.id),
    );
  const onDiscard = () =>
    confirm('Discard receipt?', 'Nothing will be saved.', 'Discard', () => {
      removeJob(job.id);
      router.back();
    });

  const receipt = job.extracted?.receipt;

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <Stack.Screen options={{ title: 'Review receipt' }} />
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        {job.attachTo && (
          <Banner tone="ok">Saving attaches this receipt to its Google Wallet payment.</Banner>
        )}
        {job.pages.length > 0 && (
          <ScrollView horizontal contentContainerStyle={styles.pages}>
            {job.pages.map((p, i) => (
              <Image
                key={p.uri}
                source={{ uri: p.uri }}
                style={styles.page}
                resizeMode="contain"
                accessibilityLabel={`Receipt page ${i + 1}`}
              />
            ))}
          </ScrollView>
        )}

        {job.error && (
          <Banner tone="error">
            <Text style={{ color: c.error, fontWeight: '600' }}>{job.error.message}</Text>
            {job.error.issues?.slice(0, 5).map((issue) => (
              <Text key={issue} style={{ color: c.error, fontSize: 12 }}>
                • {issue}
              </Text>
            ))}
          </Banner>
        )}

        {receipt?.notes.length ? (
          <Banner tone="warn">{`Notes from the AI. ${receipt.notes.join('. ')}`}</Banner>
        ) : null}

        <ReceiptForm draft={draft} setDraft={setDraft} errors={errors} />

        {saveError && <Banner tone="error">{saveError}</Banner>}

        <Button label="Save" onPress={onSave} style={styles.save} />
        <View style={[styles.row, { backgroundColor: 'transparent' }]}>
          <Button
            label="Retry with Gemini"
            kind="secondary"
            onPress={onRetry}
            style={styles.flex}
          />
          <Button label="Discard" kind="danger" onPress={onDiscard} style={styles.flex} />
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 16, padding: 24 },
  container: { padding: 16, gap: 12, paddingBottom: 48 },
  pages: { gap: 8 },
  page: { width: 220, height: 300, borderRadius: 6, backgroundColor: '#888' },
  save: { minHeight: 52, marginTop: 8 },
  row: { flexDirection: 'row', gap: 10 },
  flex: { flex: 1 },
});
