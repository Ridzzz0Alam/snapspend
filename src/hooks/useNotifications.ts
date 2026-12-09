/**
 * The in-app notifications (D109) for the bell on Home and the notification box. Re-reads when
 * expenses change, and when a "Keep both" answer is saved (kv-store, see `walletReview.ts`).
 */
import { useMemo, useSyncExternalStore } from 'react';

import { db } from '@/db/client';
import { listNeedsReceipt } from '@/db/wallet';
import { useReceiptsVersion } from '@/hooks/useReceiptsVersion';
import { buildNotifications } from '@/lib/notifications';
import { getKeepBothVersion, listWalletDuplicates, subscribeKeepBoth } from '@/wallet/walletReview';

export function useNotifications() {
  const version = useReceiptsVersion();
  const changed = useSyncExternalStore(subscribeKeepBoth, getKeepBothVersion);
  return useMemo(() => {
    void version;
    void changed;
    try {
      return buildNotifications(listNeedsReceipt(db), listWalletDuplicates());
    } catch {
      return [];
    }
  }, [version, changed]);
}
