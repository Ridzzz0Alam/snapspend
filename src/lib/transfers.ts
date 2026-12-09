/**
 * Transfers (D113): money sent to someone. Saved as receipts of kind `transfer` whose
 * `printedTotal` is everything that left the account (amount sent + fee).
 */
import { formatFt, formatMinorUnits } from './money';

export interface TransferLike {
  printedTotal: number;
  transferFee: number | null;
  receivedAmount: number | null;
  receivedCurrency: string | null;
}

export interface TransferSummary {
  count: number;
  /** Amounts sent, fees left out. */
  sent: number;
  fees: number;
  /** sent + fees: what left the account. */
  total: number;
}

export function amountSent(t: TransferLike): number {
  return t.printedTotal - (t.transferFee ?? 0);
}

export function summarizeTransfers(list: readonly TransferLike[]): TransferSummary {
  let fees = 0;
  let total = 0;
  for (const t of list) {
    fees += t.transferFee ?? 0;
    total += t.printedTotal;
  }
  return { count: list.length, sent: total - fees, fees, total };
}

/** `25,000.50 BDT`, or null when nothing was recorded. */
export function receivedText(t: TransferLike): string | null {
  if (t.receivedAmount == null || !t.receivedCurrency) return null;
  return `${formatMinorUnits(t.receivedAmount)} ${t.receivedCurrency}`;
}

/** One line under a transfer: `Sent 50,000.00 Ft, fee 1,500.00 Ft, 25,000.50 BDT received`. */
export function transferDetail(t: TransferLike): string {
  const parts = [`Sent ${formatFt(amountSent(t))}`];
  if (t.transferFee) parts.push(`fee ${formatFt(t.transferFee)}`);
  const received = receivedText(t);
  if (received) parts.push(`${received} received`);
  return parts.join(', ');
}
