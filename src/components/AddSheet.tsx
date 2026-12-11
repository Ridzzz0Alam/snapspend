/**
 * The Add menu behind the raised "+" in the tab bar (D115), as a kit option sheet: a white card
 * with radius 24 over a dim backdrop. Scan receipt and From gallery go to Home first, so the
 * scan queue there shows the photo being read.
 */
import { router } from 'expo-router';
import { SymbolView } from 'expo-symbols';
import { Modal, Pressable, StyleSheet, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Text } from '@/components/Themed';
import { showToast } from '@/components/Toast';
import { IconBox, usePalette } from '@/components/ui';
import { importReceiptsFromGallery, scanReceipt } from '@/media/scanner';

interface AddOption {
  icon: string;
  title: string;
  hint: string;
  run: () => void;
}

export function AddSheet({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const c = usePalette();
  const { bottom } = useSafeAreaInsets();

  async function scan() {
    router.navigate('/');
    try {
      await scanReceipt();
    } catch (e) {
      showToast(e instanceof Error ? e.message : String(e), 'warn');
    }
  }

  async function gallery() {
    router.navigate('/');
    try {
      await importReceiptsFromGallery();
    } catch (e) {
      showToast(e instanceof Error ? e.message : String(e), 'warn');
    }
  }

  const options: AddOption[] = [
    {
      icon: 'document_scanner',
      title: 'Scan receipt',
      hint: 'Long receipts can have several pages',
      run: () => void scan(),
    },
    {
      icon: 'photo_library',
      title: 'From gallery',
      hint: 'Each photo becomes its own expense',
      run: () => void gallery(),
    },
    {
      icon: 'edit_note',
      title: 'Add expense',
      hint: 'By hand, a transfer or a pass',
      run: () => router.push('/expense/new'),
    },
    {
      icon: 'savings',
      title: 'Add money',
      hint: 'Money in, raises the main balance',
      run: () => router.push({ pathname: '/balance/entry', params: { kind: 'add' } }),
    },
  ];

  return (
    <Modal visible={visible} transparent animationType="fade" onRequestClose={onClose}>
      <Pressable
        style={styles.backdrop}
        onPress={onClose}
        accessibilityRole="button"
        accessibilityLabel="Close"
      >
        <Pressable
          // Taps on the card itself don't close it.
          onPress={() => {}}
          style={[
            styles.sheet,
            { backgroundColor: c.card, marginBottom: 24 + bottom, shadowColor: c.shadow },
          ]}
        >
          <Text style={styles.title}>Add</Text>
          {options.map((o, i) => (
            <Pressable
              key={o.title}
              accessibilityRole="button"
              accessibilityLabel={`${o.title}. ${o.hint}`}
              onPress={() => {
                onClose();
                o.run();
              }}
              style={({ pressed }) => [
                styles.row,
                i > 0 && { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: c.border },
                pressed && { backgroundColor: c.field },
              ]}
            >
              <IconBox tint={i === 0 ? c.primarySoft : undefined}>
                <SymbolView
                  name={{ android: o.icon, ios: 'circle', web: o.icon } as never}
                  tintColor={i === 0 ? c.onPrimarySoft : c.text}
                  size={24}
                />
              </IconBox>
              <View style={styles.texts}>
                <Text style={styles.rowTitle}>{o.title}</Text>
                <Text style={[styles.hint, { color: c.muted }]} numberOfLines={1}>
                  {o.hint}
                </Text>
              </View>
              <SymbolView
                name={
                  { android: 'chevron_right', ios: 'chevron.right', web: 'chevron_right' } as never
                }
                tintColor={c.faint}
                size={22}
              />
            </Pressable>
          ))}
        </Pressable>
      </Pressable>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, justifyContent: 'flex-end', backgroundColor: 'rgba(36,45,53,0.45)' },
  sheet: {
    marginHorizontal: 16,
    borderRadius: 24,
    paddingVertical: 12,
    paddingHorizontal: 8,
    shadowOffset: { width: 0, height: 8 },
    shadowOpacity: 0.12,
    shadowRadius: 32,
    elevation: 12,
  },
  title: {
    fontSize: 18,
    lineHeight: 24,
    fontWeight: '600',
    paddingHorizontal: 16,
    paddingVertical: 8,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 14,
    paddingVertical: 12,
    paddingHorizontal: 16,
    borderRadius: 12,
  },
  texts: { flex: 1, gap: 2 },
  rowTitle: { fontSize: 16, lineHeight: 20, fontWeight: '600' },
  hint: { fontSize: 13, lineHeight: 18 },
});
