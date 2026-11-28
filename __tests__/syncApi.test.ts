import { createSyncApi, formatLastSynced, SyncApiError } from '@/lib/syncApi';

type Call = { url: string; init: RequestInit };

function fakeFetch(status: number, body: unknown, calls: Call[] = []) {
  return async (url: string, init: RequestInit) => {
    calls.push({ url, init });
    return new Response(typeof body === 'string' ? body : JSON.stringify(body), { status });
  };
}

const api = (status: number, body: unknown, calls?: Call[]) =>
  createSyncApi({ baseUrl: 'https://x.test', fetch: fakeFetch(status, body, calls) });

async function kindOf(p: Promise<unknown>) {
  try {
    await p;
    return 'ok';
  } catch (e) {
    return e instanceof SyncApiError ? e.kind : 'other';
  }
}

const emptySync = { accepted: 0, stale: 0, docs: [], cursor: 0, more: false };

describe('sync API client', () => {
  it('sends the bearer token and JSON body, and validates the answer', async () => {
    const calls: Call[] = [];
    const res = await api(200, emptySync, calls).sync('tok'.repeat(12), { cursor: 0, docs: [] });
    expect(res).toEqual(emptySync);
    expect(calls[0]!.url).toBe('https://x.test/v1/sync');
    const headers = calls[0]!.init.headers as Record<string, string>;
    expect(headers.authorization).toBe(`Bearer ${'tok'.repeat(12)}`);
    expect(JSON.parse(calls[0]!.init.body as string)).toEqual({ cursor: 0, docs: [] });
  });

  it('logs in without a token', async () => {
    const calls: Call[] = [];
    const out = await api(200, { token: 'a'.repeat(43), device: 'S23' }, calls).login('id', 'S23');
    expect(out.device).toBe('S23');
    expect((calls[0]!.init.headers as Record<string, string>).authorization).toBeUndefined();
  });

  it('maps HTTP errors to kinds', async () => {
    const t = 'a'.repeat(43);
    expect(await kindOf(api(401, { error: 'signed out' }).sync(t, { cursor: 0, docs: [] }))).toBe(
      'signed_out',
    );
    expect(await kindOf(api(403, { error: 'no' }).login('x', 'y'))).toBe('not_allowed');
    expect(await kindOf(api(500, { error: 'server error' }).devices(t))).toBe('server');
    expect(await kindOf(api(200, { nonsense: true }).devices(t))).toBe('bad_response');
    expect(await kindOf(api(200, 'not json').devices(t))).toBe('bad_response');
  });

  it('rejects pulled documents that fail validation', async () => {
    const bad = { ...emptySync, docs: [{ kind: 'receipt', id: 'r', updatedAt: 1, body: {} }] };
    expect(await kindOf(api(200, bad).sync('a'.repeat(43), { cursor: 0, docs: [] }))).toBe(
      'bad_response',
    );
  });

  it('reports network failures', async () => {
    const offline = createSyncApi({
      baseUrl: 'https://x.test',
      fetch: async () => {
        throw new TypeError('Network request failed');
      },
    });
    expect(await kindOf(offline.devices('a'.repeat(43)))).toBe('network');
  });
});

describe('formatLastSynced', () => {
  const now = new Date(2026, 10, 28, 15, 0).getTime();
  it('describes recent and older syncs', () => {
    expect(formatLastSynced(null, now)).toBe('Never synced');
    expect(formatLastSynced(now - 20_000, now)).toBe('Synced just now');
    expect(formatLastSynced(now - 5 * 60_000, now)).toBe('Synced 5 min ago');
    expect(formatLastSynced(new Date(2026, 10, 28, 9, 5).getTime(), now)).toBe(
      'Synced today 09:05',
    );
    expect(formatLastSynced(new Date(2026, 10, 27, 22, 30).getTime(), now)).toBe(
      'Synced 27/11 22:30',
    );
  });
});
