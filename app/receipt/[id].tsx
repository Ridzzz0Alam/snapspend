/**
 * Receipt detail (SPEC §2.7): opens read-only (photo, items, totals) with one **Edit receipt**
 * button (owner's request 2026-11-29, D86); Edit switches to the form, where Save, Cancel and
 * Delete live. After saving it returns to the read-only view.
 * Delete is a soft delete (D44): the receipt disappears everywhere but stays in the database
 * for sync. Images are kept until the retention setting (Phase 8, D46) removes them.
 */
import { randomUUID } from 'expo-crypto';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useMemo, useState } from 'react';
import { Image, KeyboardAvoidingView, Pressable, ScrollView, StyleSheet } from 'react-native';

import { showAlert } from '@/components/dialogs';
import { showToast } from '@/components/Toast';
import { StoreAvatar } from '@/components/Graphics';

import { Banner, Segmented } from '@/components/form';
import { ReceiptForm } from '@/components/ReceiptForm';
import { Text, View } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { ImageViewer } from '@/components/ZoomableImage';

import { db } from '@/db/client';
import { useNormalizeOptions } from '@/hooks/useLists';
import { deleteReceipt, getReceipt, updateReceipt, type StoredReceipt } from '@/db/repository';
import { saveStoreAlias } from '@/db/lists';
import { setWalletNoReceipt } from '@/db/wallet';
import { formatLogDate } from '@/lib/format';
import { currencyOf, formatMoney } from '@/lib/money';
import { PASS_CATEGORY } from '@/lib/categories';
import {
  draftFromStored,
  draftMode,
  validateDraft,
  withMode,
  type DraftErrors,
  type ExpenseMode,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import { receiptTotal, sanityCheck } from '@/lib/totals';
import { transferDetail } from '@/lib/transfers';
import { importReceiptsFromGallery, scanReceipt } from '@/media/scanner';
import { useExpensePhotos } from '@/media/photoCache';
import { localPhotoUris } from '@/media/receiptPhotos';

export default function ReceiptDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  // Loaded once; the form keeps its own copy until saved.
  const [stored, setStored] = useState(() => (id ? getReceipt(db, id) : null));
  const [editing, setEditing] = useState(false);

  if (!stored) {
    return (
      <View style={styles.center}>
        <Stack.Screen options={{ title: 'Receipt' }} />
        <Text>This expense no longer exists.</Text>
        <Button label="Back" onPress={() => router.back()} />
      </View>
    );
  }
  if (!editing) {
    return (
      <ReceiptView
        stored={stored}
        onEdit={() => setEditing(true)}
        onChanged={() => setStored(getReceipt(db, stored.id))}
      />
    );
  }
  return (
    <DetailForm
      key={stored.updatedAt}
      stored={stored}
      onSaved={(fresh) => {
        setStored(fresh);
        setEditing(false);
      }}
      onCancel={() => setEditing(false)}
    />
  );
}

function ReceiptView({
  stored,
  onEdit,
  onChanged,
}: {
  stored: StoredReceipt;
  onEdit: () => void;
  /** Read the receipt again after a change made on this screen (No receipt). */
  onChanged: () => void;
}) {
  const c = usePalette();
  // Pages only on the sync server are loaded for viewing (D114).
  const images = useExpensePhotos(stored.id, stored.imagePaths, stored.photos);
  const [viewer, setViewer] = useState<number | null>(null);
  const total = receiptTotal(stored);
  // Amounts in the expense's own currency (D117).
  const money = (n: number) => formatMoney(n, currencyOf(stored));
  const check = stored.kind === 'scanned' ? sanityCheck(stored) : null;
  const method = stored.paymentMethod
    ? stored.paymentMethod.charAt(0).toUpperCase() + stored.paymentMethod.slice(1)
    : null;
  const payment = stored.cardLast4
    ? `${method ?? 'Card'} •••• ${stored.cardLast4}`
    : (method ?? '');
  // A Wallet payment without a receipt (D78, D94): still waiting, or marked "No receipt" (D100).
  const walletOnly = !!stored.walletKey && stored.kind === 'manual';
  const needsReceipt = walletOnly && !stored.walletNoReceipt;
  const markedNoReceipt = walletOnly && !!stored.walletNoReceipt;
  const [attachError, setAttachError] = useState<string | null>(null);

  async function attachScan() {
    setAttachError(null);
    try {
      if (await scanReceipt(stored.id)) router.navigate('/');
    } catch (e) {
      setAttachError(e instanceof Error ? e.message : String(e));
    }
  }

  async function attachGallery() {
    setAttachError(null);
    if (await importReceiptsFromGallery(stored.id)) router.navigate('/');
  }

  // Pick the receipt from the photos synced from both phones (D114).
  function fromCloud() {
    router.push({ pathname: '/wallet-cloud/[id]', params: { id: stored.id } });
  }

  // Pick the saved expense this payment belongs to, comparing receipt photos (D103).
  function matchSaved() {
    router.push({ pathname: '/wallet-match/[id]', params: { id: stored.id } });
  }

  // "Receipt available" on a payment marked No receipt (D100): clear the mark, then add it.
  function receiptAvailable() {
    const reopen = (then: () => void) => () => {
      if (markedNoReceipt) {
        setWalletNoReceipt(db, stored.id, false);
        onChanged();
      }
      then();
    };
    showAlert('Add the receipt', 'How would you like to add the receipt for this payment?', [
      { text: 'Scan receipt', onPress: reopen(attachScan) },
      // From Cloud and matching remove this payment, so the mark only clears if one is picked.
      { text: 'From Cloud', onPress: fromCloud },
      { text: 'From gallery', onPress: reopen(attachGallery) },
      { text: 'Match a saved expense', onPress: matchSaved },
      { text: 'Cancel', style: 'cancel' },
    ]);
  }

  return (
    <View style={{ flex: 1 }}>
      <Stack.Screen options={{ title: stored.kind === 'transfer' ? 'Transfer' : 'Expense' }} />
      <ScrollView contentContainerStyle={styles.container}>
        <View style={[styles.summary, cardSurface(c)]}>
          <StoreAvatar store={stored.store} size={46} />
          <Text style={styles.viewStore}>{stored.store}</Text>
          <Text style={{ color: c.muted }}>
            {formatLogDate(stored.date)}
            {stored.time ? ` at ${stored.time}` : ''}
            {stored.kind === 'transfer'
              ? ', transfer'
              : stored.kind !== 'scanned'
                ? `, ${stored.kind === 'manual' ? 'added by hand' : 'total only'}`
                : ''}
          </Text>
          <Text style={[styles.viewTotal, { color: c.link }]}>{money(total)}</Text>
          {stored.kind === 'transfer' ? (
            <Text style={{ color: c.muted, textAlign: 'center' }}>
              {transferDetail(stored)}. Not counted as spending.
            </Text>
          ) : null}
          {stored.validFrom && stored.validUntil ? (
            <Text style={{ color: c.muted, textAlign: 'center' }}>
              Valid {formatLogDate(stored.validFrom)} to {formatLogDate(stored.validUntil)}
            </Text>
          ) : null}
          {payment ? <Text style={{ color: c.muted }}>{payment}</Text> : null}
          {stored.category ? (
            <View style={[styles.pillBadge, { backgroundColor: c.field }]}>
              <Text style={{ color: c.text, fontSize: 12, fontWeight: '600' }}>
                {stored.category}
              </Text>
            </View>
          ) : null}
          {stored.walletKey ? (
            <View style={[styles.pillBadge, { backgroundColor: c.primarySoft }]}>
              <Text
                style={{
                  color: c.onPrimarySoft,
                  fontSize: 12,
                  fontWeight: '600',
                  textAlign: 'center',
                }}
              >
                Paid with Google Wallet
                {stored.walletDescriptor ? `  (${stored.walletDescriptor})` : ''}
              </Text>
            </View>
          ) : null}
        </View>

        {check && !check.ok && (
          <Banner tone="warn">
            Items add up to {money(check.computed)}, the receipt says {money(check.printed)}.
          </Banner>
        )}

        {stored.items.length > 0 && (
          <View style={[styles.section, cardSurface(c)]}>
            <Text style={[styles.sectionTitle, { color: c.muted }]}>
              {stored.items.length} item{stored.items.length === 1 ? '' : 's'}
            </Text>
            {stored.items.map((it) => (
              <View
                key={it.id}
                style={[styles.itemRow, { borderColor: c.border, backgroundColor: 'transparent' }]}
              >
                <View style={{ flex: 1, backgroundColor: 'transparent', gap: 2 }}>
                  <Text style={styles.itemName}>
                    {it.nameEn}
                    {it.sizeLabel ? ` ${it.sizeLabel}` : ''}
                  </Text>
                  <Text style={{ color: c.muted, fontSize: 13 }}>
                    {quantityText(it, money)}
                    {it.nameOriginal ? `, ${it.nameOriginal}` : ''}
                  </Text>
                  <Text style={{ color: c.muted, fontSize: 12 }}>{it.category}</Text>
                </View>
                <Text style={styles.itemTotal}>{money(it.lineTotal)}</Text>
              </View>
            ))}
            {stored.adjustments.map((a) => (
              <View
                key={a.id}
                style={[styles.itemRow, { borderColor: c.border, backgroundColor: 'transparent' }]}
              >
                <Text style={{ flex: 1 }}>
                  {a.label}
                  {a.type === 'points' ? ' (points)' : ''}
                </Text>
                <Text style={[styles.itemTotal, { color: a.type === 'discount' ? c.ok : c.text }]}>
                  {a.type === 'discount' ? '−' : a.type === 'charge' ? '+' : ''}
                  {money(a.amount)}
                </Text>
              </View>
            ))}
            <View style={[styles.totalRow, { backgroundColor: 'transparent' }]}>
              <Text style={styles.totalLabel}>TOTAL</Text>
              <Text style={styles.totalLabel}>{money(total)}</Text>
            </View>
          </View>
        )}

        {stored.note ? (
          <View style={[styles.section, cardSurface(c)]}>
            <Text style={[styles.sectionTitle, { color: c.muted }]}>Note</Text>
            <Text>{stored.note}</Text>
          </View>
        ) : null}

        {images.length > 0 && (
          <>
            <ScrollView horizontal contentContainerStyle={styles.pages}>
              {images.map((uri, i) => (
                <Pressable
                  key={uri}
                  accessibilityRole="imagebutton"
                  accessibilityLabel={`Receipt page ${i + 1}, open full screen`}
                  onPress={() => setViewer(i)}
                >
                  <Image source={{ uri }} style={styles.page} resizeMode="cover" />
                </Pressable>
              ))}
            </ScrollView>
            <Text style={[styles.hint, { color: c.muted }]}>Tap a page to zoom.</Text>
          </>
        )}

        {attachError ? <Text style={{ color: c.error }}>{attachError}</Text> : null}
        {walletOnly ? (
          // A Google Wallet payment without items (D100, owner's layout 2026-12-01): three buttons;
          // the filled one shows whether a receipt is expected.
          <View style={[styles.walletButtons, { backgroundColor: 'transparent' }]}>
            <Button
              label="Receipt available"
              kind={needsReceipt ? 'primary' : 'secondary'}
              onPress={receiptAvailable}
            />
            <Button
              label="Receipt not available"
              kind={markedNoReceipt ? 'primary' : 'secondary'}
              onPress={() => {
                // Save, go back to where the owner came from, and confirm with a toast (D110).
                if (!markedNoReceipt) setWalletNoReceipt(db, stored.id, true);
                if (router.canGoBack()) router.back();
                else router.navigate('/');
                showToast(
                  markedNoReceipt
                    ? 'Already saved as no receipt'
                    : 'Saved, no receipt for this payment',
                  'ok',
                );
              }}
            />
            <Button label="Edit expense" kind="secondary" onPress={onEdit} />
          </View>
        ) : (
          <Button label="Edit expense" kind="secondary" onPress={onEdit} style={styles.save} />
        )}
      </ScrollView>
      <ImageViewer uris={images} index={viewer} onClose={() => setViewer(null)} />
    </View>
  );
}

const EDIT_MODES: readonly ExpenseMode[] = ['expense', 'transfer', 'pass'];
const EDIT_MODE_LABELS: Record<ExpenseMode, string> = {
  expense: 'Expense',
  transfer: 'Transfer',
  pass: 'Pass',
};

/** "1 pcs", "2 × 159 Ft", "0.792 kg × 1,059 Ft/kg". */
function quantityText(it: StoredReceipt['items'][number], money: (n: number) => string): string {
  if (it.unit === 'kg') {
    return `${it.quantity.toFixed(3)} kg${it.unitPrice != null ? ` × ${money(it.unitPrice)}/kg` : ''}`;
  }
  if (it.quantity === 1) return '1 pcs';
  return `${it.quantity} × ${it.unitPrice != null ? money(it.unitPrice) : ''}`.trim();
}

function DetailForm({
  stored,
  onSaved,
  onCancel,
}: {
  stored: StoredReceipt;
  onSaved: (r: StoredReceipt) => void;
  onCancel: () => void;
}) {
  const c = usePalette();
  const lists = useNormalizeOptions();
  const images = useMemo(() => localPhotoUris(stored.imagePaths), [stored.imagePaths]);
  const [viewer, setViewer] = useState<number | null>(null);
  const [draft, setDraftState] = useState<ReceiptDraft>(() => draftFromStored(stored, randomUUID));
  const [errors, setErrors] = useState<DraftErrors>({});
  const [message, setMessage] = useState<{ tone: 'ok' | 'error'; text: string } | null>(null);
  const [dirty, setDirty] = useState(false);

  const setDraft = (update: (d: ReceiptDraft) => ReceiptDraft) => {
    setDraftState(update);
    setDirty(true);
    setMessage(null);
  };

  // An entry without items can change type (D113), e.g. a big payment that was really a transfer.
  const canChangeType = stored.items.length === 0 && stored.kind !== 'scanned';
  const mode = draftMode(draft);
  // Back from a transfer, an entry is total-only if it has a photo, else added by hand (D56).
  const expenseKind =
    stored.kind === 'transfer' ? (images.length ? 'total_only' : 'manual') : stored.kind;

  function save() {
    const result = validateDraft(
      { ...draft, kind: mode === 'transfer' ? 'transfer' : expenseKind },
      lists,
    );
    if (!result.ok) {
      setErrors(result.errors);
      setMessage({
        tone: 'error',
        text: `Fix ${Object.keys(result.errors).length} highlighted field(s) first.`,
      });
      return;
    }
    setErrors({});
    try {
      // Keep the saved photos; the form doesn't edit them.
      const ok = updateReceipt(db, stored.id, {
        ...result.input,
        imagePaths: images.length ? images : null,
      });
      // Renaming a Wallet expense's store teaches the card descriptor that name (D78, D94).
      const newStore = result.input.store.trim();
      if (ok && stored.walletDescriptor && newStore && newStore !== stored.store) {
        saveStoreAlias(db, { raw: stored.walletDescriptor, canonical: newStore });
      }
      const fresh = ok ? getReceipt(db, stored.id) : null;
      if (!fresh) {
        setMessage({
          tone: 'error',
          text: 'This receipt was deleted meanwhile; nothing was saved.',
        });
        return;
      }
      setDirty(false);
      onSaved(fresh); // re-mounts the form with the saved values
    } catch (e) {
      setMessage({
        tone: 'error',
        text: `Could not save.${e instanceof Error ? `\n(${e.message})` : ''}`,
      });
    }
  }

  function cancel() {
    if (!dirty) return onCancel();
    showAlert('Discard changes?', 'Your edits to this expense will be lost.', [
      { text: 'Keep editing', style: 'cancel' },
      { text: 'Discard', style: 'destructive', onPress: onCancel },
    ]);
  }

  function confirmDelete() {
    showAlert(
      'Delete expense?',
      `${stored.store}, ${formatLogDate(stored.date)}, ${formatMoney(receiptTotal(stored), currencyOf(stored))}. It will disappear from every list and total.`,
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete',
          style: 'destructive',
          onPress: () => {
            deleteReceipt(db, stored.id);
            router.back();
          },
        },
      ],
    );
  }

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <Stack.Screen
        options={{ title: stored.kind === 'transfer' ? 'Edit transfer' : 'Edit expense' }}
      />
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        {images.length > 0 ? (
          <ScrollView horizontal contentContainerStyle={styles.pages}>
            {images.map((uri, i) => (
              <Pressable
                key={uri}
                accessibilityRole="imagebutton"
                accessibilityLabel={`Receipt page ${i + 1}, open full screen`}
                onPress={() => setViewer(i)}
              >
                <Image source={{ uri }} style={styles.page} resizeMode="cover" />
              </Pressable>
            ))}
          </ScrollView>
        ) : (
          <Text style={{ color: c.muted }}>No photo for this receipt.</Text>
        )}
        {images.length > 0 && (
          <Text style={[styles.hint, { color: c.muted }]}>Tap a page to zoom.</Text>
        )}

        {/* The simple form picks Transfer and Pass in its category list (D116). */}
        {canChangeType && !draft.simple && (
          <Segmented
            options={EDIT_MODES}
            labels={EDIT_MODE_LABELS}
            value={mode}
            onChange={(m) => {
              setErrors({});
              setDraft((d) =>
                withMode(d, m, lists.categories?.includes(PASS_CATEGORY) ? PASS_CATEGORY : ''),
              );
            }}
          />
        )}
        {(canChangeType || draft.simple) && mode === 'transfer' && stored.kind !== 'transfer' && (
          <Banner tone="ok">
            Saved as a transfer, this leaves the spending totals, graphs and Daily Log. Your main
            balance stays the same.
          </Banner>
        )}

        <ReceiptForm
          draft={draft}
          setDraft={setDraft}
          errors={errors}
          showItems={!draft.simple && (stored.kind === 'scanned' || stored.items.length > 0)}
          excludeId={stored.id}
        />

        {message && <Banner tone={message.tone}>{message.text}</Banner>}
        {!dirty && !message && (
          <Text style={[styles.hint, { color: c.muted }]}>
            Saved {new Date(stored.updatedAt).toLocaleString()}
          </Text>
        )}

        <Button label="Save changes" onPress={save} disabled={!dirty} style={styles.save} />
        <Button label="Cancel" kind="secondary" onPress={cancel} />
        <Button label="Delete receipt" kind="danger" onPress={confirmDelete} />
      </ScrollView>
      <ImageViewer uris={images} index={viewer} onClose={() => setViewer(null)} />
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 14, padding: 20 },
  container: { padding: 12, gap: 10, paddingBottom: 40 },
  pages: { gap: 8 },
  attachRow: { flexDirection: 'row', gap: 8 },
  walletButtons: { gap: 8, marginTop: 6 },
  page: { width: 126, height: 168, borderRadius: 12, backgroundColor: '#888' },
  hint: { fontSize: 12 },
  save: { minHeight: 44, marginTop: 6 },
  summary: { borderRadius: 18, padding: 16, gap: 4, alignItems: 'center' },
  pillBadge: {
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 4,
    marginTop: 3,
  },
  viewStore: { fontSize: 19, fontWeight: '700' },
  viewTotal: { fontSize: 26, fontWeight: '700', marginTop: 2 },
  section: { borderRadius: 16, paddingHorizontal: 14, paddingVertical: 10 },
  sectionTitle: {
    fontSize: 11,
    fontWeight: '600',
    textTransform: 'uppercase',
    letterSpacing: 0.5,
    marginBottom: 4,
  },
  itemRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    paddingVertical: 8,
    borderBottomWidth: StyleSheet.hairlineWidth,
  },
  itemName: { fontSize: 14, fontWeight: '600' },
  itemTotal: { fontSize: 14, fontWeight: '700' },
  totalRow: { flexDirection: 'row', justifyContent: 'space-between', paddingTop: 10 },
  totalLabel: { fontSize: 15, fontWeight: '700' },
});
