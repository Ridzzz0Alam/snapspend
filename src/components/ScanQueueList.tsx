/**
 * The scan queue on Home (D104, was the Scan tab, SPEC §2.2): receipts being prepared and read by
 * the AI, ready to review, or failed, each with Review / Retry / Edit by hand / Discard.
 */
import { router } from 'expo-router';
import { ActivityIndicator, Image, Pressable, StyleSheet } from 'react-native';

import { Text, View } from '@/components/Themed';
import { Button, cardSurface, usePalette } from '@/components/ui';
import { removeJob, retryJob, useScanQueue } from '@/hooks/useScanQueue';
import { formatMoney } from '@/lib/money';
import type { ScanJob } from '@/lib/scanQueue';

/** Every queued receipt, newest scans included; renders nothing when the queue is empty. */
export function ScanQueueList() {
  const { jobs } = useScanQueue();
  if (!jobs.length) return null;
  return (
    <View style={styles.list}>
      {jobs.map((job) => (
        <JobRow key={job.id} job={job} />
      ))}
    </View>
  );
}

const STATUS_TEXT: Record<ScanJob['status'], string> = {
  queued: 'Waiting…',
  compressing: 'Preparing image…',
  compressed: 'Waiting to be read…',
  reading: 'Reading the receipt…',
  ready: 'Ready to review',
  failed: 'Failed',
};

function JobRow({ job }: { job: ScanJob }) {
  const c = usePalette();
  const thumb = job.pages[0]?.uri ?? job.originalUris[0];
  const busy = job.status !== 'ready' && job.status !== 'failed';
  const receipt = job.extracted?.receipt;
  const canOpen = job.status === 'ready' || job.error?.kind === 'invalid_receipt';
  const pagesLabel = job.originalUris.length > 1 ? `, ${job.originalUris.length} pages` : '';

  const open = () => router.push({ pathname: '/review/[jobId]', params: { jobId: job.id } });

  return (
    <View style={[styles.job, cardSurface(c)]}>
      <Pressable
        onPress={canOpen ? open : undefined}
        disabled={!canOpen}
        accessibilityRole="button"
        accessibilityLabel={canOpen ? 'Open review' : undefined}
        style={[styles.jobMain, { backgroundColor: 'transparent' }]}
      >
        {thumb ? <Image source={{ uri: thumb }} style={styles.thumb} /> : null}
        <View style={[styles.jobText, { backgroundColor: 'transparent' }]}>
          {receipt ? (
            <Text style={styles.jobTitle} numberOfLines={1}>
              {receipt.store}, {formatMoney(receipt.printedTotal, receipt.currency)}
            </Text>
          ) : (
            <Text style={styles.jobTitle}>
              {job.attachTo
                ? 'Receipt for a Google Wallet payment'
                : job.source === 'scanner'
                  ? 'Scanned receipt'
                  : 'Gallery photo'}
              {pagesLabel}
            </Text>
          )}
          <View style={[styles.statusRow, { backgroundColor: 'transparent' }]}>
            {busy && <ActivityIndicator size="small" />}
            <Text
              style={{
                color: job.status === 'failed' ? c.error : job.status === 'ready' ? c.ok : c.muted,
              }}
            >
              {job.status === 'failed' && job.error ? job.error.message : STATUS_TEXT[job.status]}
            </Text>
          </View>
        </View>
      </Pressable>
      <View style={[styles.row, { backgroundColor: 'transparent' }]}>
        {job.status === 'ready' && <Button label="Review" onPress={open} />}
        {job.status === 'failed' && <Button label="Retry" onPress={() => retryJob(job.id)} />}
        {job.error?.kind === 'invalid_receipt' && (
          <Button label="Edit by hand" kind="secondary" onPress={open} />
        )}
        <Button
          label={busy ? 'Cancel' : 'Discard'}
          kind="secondary"
          onPress={() => removeJob(job.id)}
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  list: { gap: 8, backgroundColor: 'transparent' },
  row: { flexDirection: 'row', gap: 8, flexWrap: 'wrap' },
  job: { borderRadius: 16, padding: 12, gap: 10 },
  jobMain: { flexDirection: 'row', gap: 10, alignItems: 'center' },
  thumb: { width: 44, height: 58, borderRadius: 8, backgroundColor: '#888' },
  jobText: { flex: 1, gap: 3 },
  jobTitle: { fontSize: 14, fontWeight: '600' },
  statusRow: { flexDirection: 'row', gap: 6, alignItems: 'center', flexWrap: 'wrap' },
});
