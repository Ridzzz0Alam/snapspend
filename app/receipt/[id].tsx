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

import { Banner } from '@/components/form';
import { ReceiptForm } from '@/components/ReceiptForm';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { ImageViewer } from '@/components/ZoomableImage';
import { File } from 'expo-file-system';

import { db } from '@/db/client';
import { useNormalizeOptions } from '@/hooks/useLists';
import { deleteReceipt, getReceipt, updateReceipt, type StoredReceipt } from '@/db/repository';
import { saveStoreAlias } from '@/db/lists';
import { setWalletNoReceipt } from '@/db/wallet';
import { formatLogDate } from '@/lib/format';
import { formatFt } from '@/lib/money';
import {
  draftFromStored,
  validateDraft,
  type DraftErrors,
  type ReceiptDraft,
} from '@/lib/reviewDraft';
import { receiptTotal, sanityCheck } from '@/lib/totals';
import { importReceiptsFromGallery, scanReceipt } from '@/media/scanner';
import { matchWalletToReceipt } from '@/wallet/walletReview';

function fileExists(uri: string): boolean {
  try {
    return new File(uri).exists;
  } catch {
    return false;
  }
}

function parseImagePaths(json: string | null): string[] {
  if (!json) return [];
  try {
    const v: unknown = JSON.parse(json);
    if (!Array.isArray(v)) return [];
    // A receipt restored from a backup on another phone has paths to photos that aren't here (D72).
    return v.filter((x): x is string => typeof x === 'string' && fileExists(x));
  } catch {
    return [];
  }
}

export default function ReceiptDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  // Loaded once; the form keeps its own copy until saved.
  const [stored, setStored] = useState(() => (id ? getReceipt(db, id) : null));
  const [editing, setEditing] = useState(false);

  if (!stored) {
    return (
      <View style={styles.center}>
        <Stack.Screen options={{ title: 'Receipt' }} />
        <Text>This receipt no longer exists.</Text>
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
  const images = useMemo(() => parseImagePaths(stored.imagePaths), [stored.imagePaths]);
  const [viewer, setViewer] = useState<number | null>(null);
  const total = receiptTotal(stored);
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
      if (await scanReceipt(stored.id)) router.navigate('/scan');
    } catch (e) {
      setAttachError(e instanceof Error ? e.message : String(e));
    }
  }

  async function attachGallery() {
    setAttachError(null);
    if (await importReceiptsFromGallery(stored.id)) router.navigate('/scan');
  }

  return (
    <View style={{ flex: 1 }}>
      <Stack.Screen options={{ title: `${stored.store} · ${formatLogDate(stored.date)}` }} />
      <ScrollView contentContainerStyle={styles.container}>
        <View style={[styles.summary, { backgroundColor: c.card, borderColor: c.border }]}>
          <Text style={styles.viewStore}>{stored.store}</Text>
          <Text style={{ color: c.muted }}>
            {formatLogDate(stored.date)}
            {stored.time ? ` · ${stored.time}` : ''}
            {stored.kind !== 'scanned'
              ? ` · ${stored.kind === 'manual' ? 'manual entry' : 'total only'}`
              : ''}
          </Text>
          <Text style={styles.viewTotal}>{formatFt(total)}</Text>
          {payment ? <Text style={{ color: c.muted }}>{payment}</Text> : null}
          {stored.category ? <Text style={{ color: c.muted }}>{stored.category}</Text> : null}
          {stored.walletKey ? (
            <Text style={{ color: c.muted }}>
              Paid with Google Wallet
              {stored.walletDescriptor ? ` · ${stored.walletDescriptor}` : ''}
            </Text>
          ) : null}
        </View>

        {needsReceipt && (
          <View style={[styles.section, { backgroundColor: c.card, borderColor: c.warn }]}>
            <Text>
              This Google Wallet payment has no receipt yet. Scan it to add the items and photo; the
              payment time is kept.
            </Text>
            {attachError ? <Text style={{ color: c.error }}>{attachError}</Text> : null}
            <View style={[styles.attachRow, { backgroundColor: 'transparent' }]}>
              <Button label="Attach receipt" onPress={attachScan} style={{ flex: 1 }} />
              <Button
                label="From gallery"
                kind="secondary"
                onPress={attachGallery}
                style={{ flex: 1 }}
              />
            </View>
            <Text style={{ color: c.muted }}>
              Already saved its receipt? Match it so the purchase is counted once. No receipt at all
              (a vending machine, a ticket)? Mark it so it stops asking.
            </Text>
            <View style={[styles.attachRow, { backgroundColor: 'transparent' }]}>
              <Button
                label="Match a saved receipt"
                kind="secondary"
                onPress={() =>
                  matchWalletToReceipt(stored.id, (receiptId) =>
                    router.replace({ pathname: '/receipt/[id]', params: { id: receiptId } }),
                  )
                }
                style={{ flex: 1 }}
              />
              <Button
                label="No receipt"
                kind="secondary"
                onPress={() => {
                  setWalletNoReceipt(db, stored.id, true);
                  onChanged();
                }}
                style={{ flex: 1 }}
              />
            </View>
          </View>
        )}

        {markedNoReceipt && (
          <View style={[styles.section, { backgroundColor: c.card, borderColor: c.border }]}>
            <Text>You marked this Google Wallet payment as having no receipt.</Text>
            <Button
              label="It has a receipt after all"
              kind="secondary"
              onPress={() => {
                setWalletNoReceipt(db, stored.id, false);
                onChanged();
              }}
            />
          </View>
        )}

        {check && !check.ok && (
          <Banner tone="warn">
            Items add up to {formatFt(check.computed)}, the receipt says {formatFt(check.printed)}.
          </Banner>
        )}

        {stored.items.length > 0 && (
          <View style={[styles.section, { backgroundColor: c.card, borderColor: c.border }]}>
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
                    {quantityText(it)}
                    {it.nameOriginal ? ` · ${it.nameOriginal}` : ''}
                  </Text>
                  <Text style={{ color: c.muted, fontSize: 12 }}>{it.category}</Text>
                </View>
                <Text style={styles.itemTotal}>{formatFt(it.lineTotal)}</Text>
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
                  {formatFt(a.amount)}
                </Text>
              </View>
            ))}
            <View style={[styles.totalRow, { backgroundColor: 'transparent' }]}>
              <Text style={styles.totalLabel}>TOTAL</Text>
              <Text style={styles.totalLabel}>{formatFt(total)}</Text>
            </View>
          </View>
        )}

        {stored.note ? (
          <View style={[styles.section, { backgroundColor: c.card, borderColor: c.border }]}>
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

        <Button label="Edit receipt" kind="secondary" onPress={onEdit} style={styles.save} />
      </ScrollView>
      <ImageViewer uris={images} index={viewer} onClose={() => setViewer(null)} />
    </View>
  );
}

/** "1 pcs", "2 × 159 Ft", "0.792 kg × 1,059 Ft/kg". */
function quantityText(it: StoredReceipt['items'][number]): string {
  if (it.unit === 'kg') {
    return `${it.quantity.toFixed(3)} kg${it.unitPrice != null ? ` × ${formatFt(it.unitPrice)}/kg` : ''}`;
  }
  if (it.quantity === 1) return '1 pcs';
  return `${it.quantity} × ${it.unitPrice != null ? formatFt(it.unitPrice) : ''}`.trim();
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
  const images = useMemo(() => parseImagePaths(stored.imagePaths), [stored.imagePaths]);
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

  function save() {
    const result = validateDraft(draft, lists);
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
      `${stored.store}, ${formatLogDate(stored.date)}, ${formatFt(receiptTotal(stored))}. It will disappear from every list and total.`,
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
      <Stack.Screen options={{ title: `Edit · ${stored.store}` }} />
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

        <ReceiptForm
          draft={draft}
          setDraft={setDraft}
          errors={errors}
          showItems={stored.kind === 'scanned' || stored.items.length > 0}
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
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 16, padding: 24 },
  container: { padding: 16, gap: 12, paddingBottom: 48 },
  pages: { gap: 8 },
  attachRow: { flexDirection: 'row', gap: 10 },
  page: { width: 150, height: 200, borderRadius: 6, backgroundColor: '#888' },
  hint: { fontSize: 12 },
  save: { minHeight: 52, marginTop: 8 },
  summary: { borderWidth: 1, borderRadius: 14, padding: 16, gap: 4, alignItems: 'center' },
  viewStore: { fontSize: 22, fontWeight: '700' },
  viewTotal: { fontSize: 30, fontWeight: '700', marginTop: 6 },
  section: { borderWidth: 1, borderRadius: 12, paddingHorizontal: 14, paddingVertical: 10 },
  sectionTitle: { fontSize: 13, marginBottom: 4 },
  itemRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: 8,
    borderBottomWidth: StyleSheet.hairlineWidth,
  },
  itemName: { fontSize: 15, fontWeight: '500' },
  itemTotal: { fontSize: 15, fontWeight: '600' },
  totalRow: { flexDirection: 'row', justifyContent: 'space-between', paddingTop: 10 },
  totalLabel: { fontSize: 16, fontWeight: '700' },
});
