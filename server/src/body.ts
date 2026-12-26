/**
 * Reads a request body without trusting `Content-Length`: a chunked upload has none, and a client
 * can send any value. Reading stops as soon as the limit is passed, so a huge body never fills the
 * Worker's memory.
 */
export async function readCapped(
  request: Request,
  maxBytes: number,
): Promise<Uint8Array | 'too_large'> {
  if (Number(request.headers.get('content-length') ?? '0') > maxBytes) return 'too_large';
  if (!request.body) return new Uint8Array(0);
  const reader = (request.body as ReadableStream<Uint8Array>).getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > maxBytes) {
      await reader.cancel().catch(() => undefined);
      return 'too_large';
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let at = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, at);
    at += chunk.byteLength;
  }
  return bytes;
}
