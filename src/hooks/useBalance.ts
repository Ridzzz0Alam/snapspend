/**
 * The main balance (D105), refreshed whenever an expense or a balance entry changes.
 */
import { count, max } from 'drizzle-orm';
import { useLiveQuery } from 'drizzle-orm/expo-sqlite';
import { useMemo } from 'react';

import { getBalance } from '@/db/balance';
import { db } from '@/db/client';
import { balanceEntries } from '@/db/schema';
import type { BalanceSummary } from '@/lib/balance';

import { useReceiptsVersion } from './useReceiptsVersion';

/** Changes when a balance entry is added, edited or deleted. */
export function useBalanceVersion(): string {
  const { data } = useLiveQuery(
    db.select({ n: count(), changed: max(balanceEntries.updatedAt) }).from(balanceEntries),
  );
  return `${data[0]?.n ?? 0}|${data[0]?.changed ?? 0}`;
}

/** The current balance, or null when it was never set. */
export function useBalance(): BalanceSummary | null {
  const receiptsVersion = useReceiptsVersion();
  const balanceVersion = useBalanceVersion();
  return useMemo(() => {
    void receiptsVersion;
    void balanceVersion;
    try {
      return getBalance(db);
    } catch {
      return null;
    }
  }, [receiptsVersion, balanceVersion]);
}
