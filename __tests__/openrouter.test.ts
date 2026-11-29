/**
 * OpenRouter receipt reading (O3, D95): request shape, schema conversion, answer parsing, error
 * mapping, retry, provider choice and the model list. No network: `fetch` is a mock.
 */
import {
  buildOpenRouterReceiptRequest,
  chatAnswerText,
  classifyOpenRouterError,
  DEFAULT_OPENROUTER_MODEL,
  extractJsonText,
  extractReceiptOpenRouter,
  parseImageModels,
  RECEIPT_JSON_SCHEMA,
  testOpenRouterKey,
  toJsonSchema,
} from '@/lib/openrouter';
import { parseProvider, readReceipt } from '@/lib/receiptReader';

const KEY = 'sk-or-v1-secret-test-key';

const receiptJson = JSON.stringify({
  kind: 'scanned',
  store: 'Tesco',
  date: '2026-11-28',
  time: '17:43',
  cardLast4: '3588',
  paymentMethod: 'card',
  items: [
    {
      nameEn: 'Peanuts',
      nameOriginal: 'TS PIR.SOS FOLDIMOGY',
      sizeLabel: null,
      quantity: 1,
      unit: 'pcs',
      unitPrice: 659,
      lineTotal: 659,
      category: 'Snacks & Sweets',
    },
  ],
  adjustments: [],
  printedTotal: 659,
});

type Call = { url: string; init: RequestInit };
function mockFetch(responses: { status: number; body: unknown }[], calls: Call[] = []) {
  let i = 0;
  return async (url: string, init: RequestInit) => {
    calls.push({ url, init });
    const r = responses[Math.min(i++, responses.length - 1)]!;
    return new Response(typeof r.body === 'string' ? r.body : JSON.stringify(r.body), {
      status: r.status,
    });
  };
}
const chat = (content: unknown, finish = 'stop') => ({
  choices: [{ finish_reason: finish, message: { content } }],
});
const noSleep = async () => undefined;

describe('schema conversion', () => {
  it('turns the Gemini schema into closed, nullable JSON Schema', () => {
    expect(
      toJsonSchema({
        type: 'OBJECT',
        properties: {
          a: { type: 'STRING' },
          b: { type: 'STRING', nullable: true },
          c: { type: 'ARRAY', items: { type: 'NUMBER' } },
          d: { type: 'STRING', enum: ['x', 'y'] },
        },
      }),
    ).toEqual({
      type: 'object',
      properties: {
        a: { type: 'string' },
        b: { type: ['string', 'null'] },
        c: { type: 'array', items: { type: 'number' } },
        d: { type: 'string', enum: ['x', 'y'] },
      },
      required: ['a', 'b', 'c', 'd'],
      additionalProperties: false,
    });
  });

  it('converts the real receipt schema', () => {
    expect(RECEIPT_JSON_SCHEMA.type).toBe('object');
    expect(RECEIPT_JSON_SCHEMA.additionalProperties).toBe(false);
    expect(JSON.stringify(RECEIPT_JSON_SCHEMA)).not.toMatch(/"(STRING|OBJECT|ARRAY)"|nullable/);
  });
});

describe('request', () => {
  it('sends the prompt and one data-URI image per page with a JSON schema', () => {
    const body = buildOpenRouterReceiptRequest(
      ['AAA', 'BBB'],
      ['Bakery', 'Other'],
      'z-ai/glm-5.3-flash',
    );
    expect(body.model).toBe('z-ai/glm-5.3-flash');
    const content = body.messages[0]!.content;
    expect(content[0]).toMatchObject({ type: 'text' });
    expect((content[0] as { text: string }).text).toContain('Bakery');
    expect(content.slice(1)).toEqual([
      { type: 'image_url', image_url: { url: 'data:image/jpeg;base64,AAA' } },
      { type: 'image_url', image_url: { url: 'data:image/jpeg;base64,BBB' } },
    ]);
    expect(body.response_format.type).toBe('json_schema');
  });
});

describe('answers', () => {
  it('reads string and array content, and flags cut-off answers', () => {
    expect(chatAnswerText(chat('{"a":1}'))).toEqual({
      ok: true,
      value: { text: '{"a":1}', truncated: false },
    });
    expect(
      chatAnswerText(
        chat(
          [
            { type: 'text', text: '{"a":' },
            { type: 'text', text: '1}' },
          ],
          'length',
        ),
      ),
    ).toEqual({ ok: true, value: { text: '{"a":1}', truncated: true } });
  });

  it('reports refusals and empty answers', () => {
    expect(chatAnswerText(chat('', 'content_filter'))).toMatchObject({
      ok: false,
      error: { kind: 'blocked' },
    });
    expect(chatAnswerText(chat(null))).toMatchObject({
      ok: false,
      error: { kind: 'empty_response' },
    });
    expect(chatAnswerText({})).toMatchObject({ ok: false, error: { kind: 'empty_response' } });
  });

  it('unwraps fenced or chatty JSON', () => {
    expect(extractJsonText('```json\n{"a":1}\n```')).toBe('{"a":1}');
    expect(extractJsonText('Here it is: {"a":{"b":2}} Hope that helps')).toBe('{"a":{"b":2}}');
    expect(extractJsonText('{"a":1}')).toBe('{"a":1}');
  });
});

describe('errors', () => {
  it.each([
    [401, 'bad_key'],
    [402, 'bad_request'],
    [404, 'model_not_found'],
    [429, 'rate_limited'],
    [502, 'server'],
    [418, 'bad_request'],
  ])('HTTP %s → %s', (status, kind) => {
    expect(classifyOpenRouterError(status, '{"error":{"message":"x"}}', 'm').kind).toBe(kind);
  });
});

describe('extractReceiptOpenRouter', () => {
  it('reads a receipt, with the key only in the Authorization header', async () => {
    const calls: Call[] = [];
    const out = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'moonshotai/kimi-k3.1-pro',
      images: ['AAA'],
      fetchImpl: mockFetch(
        [{ status: 200, body: chat(`\`\`\`json\n${receiptJson}\n\`\`\``) }],
        calls,
      ),
    });
    expect(out).toMatchObject({
      ok: true,
      value: { receipt: { store: 'Tesco', printedTotal: 659 } },
    });
    expect(calls[0]!.url).toBe('https://openrouter.ai/api/v1/chat/completions');
    expect((calls[0]!.init.headers as Record<string, string>).Authorization).toBe(`Bearer ${KEY}`);
    expect(calls[0]!.url).not.toContain(KEY);
  });

  it('retries once on 429/5xx, then gives up with the error', async () => {
    const calls: Call[] = [];
    const ok = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'm',
      images: ['AAA'],
      sleep: noSleep,
      fetchImpl: mockFetch(
        [
          { status: 503, body: { error: { message: 'busy' } } },
          { status: 200, body: chat(receiptJson) },
        ],
        calls,
      ),
    });
    expect(ok.ok).toBe(true);
    expect(calls).toHaveLength(2);
    const bad = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'm',
      images: ['AAA'],
      sleep: noSleep,
      fetchImpl: mockFetch([{ status: 429, body: {} }]),
    });
    expect(bad).toMatchObject({ ok: false, error: { kind: 'rate_limited' } });
  });

  it('treats an upstream error inside a 200 answer as an error', async () => {
    const out = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'm',
      images: ['AAA'],
      sleep: noSleep,
      fetchImpl: mockFetch([
        { status: 200, body: { error: { code: 502, message: 'provider down' } } },
      ]),
    });
    expect(out).toMatchObject({ ok: false, error: { kind: 'server' } });
  });

  it('returns the raw text for manual editing when the answer is not a receipt', async () => {
    const out = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'm',
      images: ['AAA'],
      fetchImpl: mockFetch([{ status: 200, body: chat('{"store": 5}') }]),
    });
    expect(out).toMatchObject({
      ok: false,
      error: { kind: 'invalid_receipt', rawText: '{"store": 5}' },
    });
    if (!out.ok) expect(out.error.message).not.toMatch(/^Gemini/);
  });

  it('never puts the key into an error detail', async () => {
    const out = await extractReceiptOpenRouter({
      apiKey: KEY,
      model: 'm',
      images: ['AAA'],
      fetchImpl: mockFetch([{ status: 401, body: { error: { message: `bad key ${KEY}` } } }]),
    });
    expect(out).toMatchObject({ ok: false, error: { kind: 'bad_key' } });
    if (!out.ok) expect(out.error.detail).not.toContain(KEY);
  });

  it('needs a key and an image', async () => {
    expect(await extractReceiptOpenRouter({ apiKey: ' ', model: '', images: ['A'] })).toMatchObject(
      {
        ok: false,
        error: { kind: 'no_key' },
      },
    );
    expect(await extractReceiptOpenRouter({ apiKey: KEY, model: '', images: [] })).toMatchObject({
      ok: false,
      error: { kind: 'bad_request' },
    });
  });
});

describe('test key and provider choice', () => {
  it('checks the key with GET /key', async () => {
    const calls: Call[] = [];
    const out = await testOpenRouterKey({
      apiKey: KEY,
      fetchImpl: mockFetch([{ status: 200, body: { data: { label: 'snap' } } }], calls),
    });
    expect(out).toEqual({ ok: true, value: { label: 'snap' } });
    expect(calls[0]!.url).toBe('https://openrouter.ai/api/v1/key');
    expect(calls[0]!.init.method).toBe('GET');
  });

  it('defaults to Gemini and routes OpenRouter requests to OpenRouter', async () => {
    expect(parseProvider(null)).toBe('gemini');
    expect(parseProvider('nonsense')).toBe('gemini');
    expect(parseProvider('openrouter')).toBe('openrouter');
    const calls: Call[] = [];
    await readReceipt(
      { provider: 'openrouter', apiKey: KEY, model: DEFAULT_OPENROUTER_MODEL },
      ['AAA'],
      undefined,
      mockFetch([{ status: 200, body: chat(receiptJson) }], calls),
    );
    expect(calls[0]!.url).toContain('openrouter.ai');
    const gCalls: Call[] = [];
    await readReceipt(
      { provider: 'gemini', apiKey: 'g', model: 'gemini-3.8-flash' },
      ['AAA'],
      undefined,
      mockFetch([{ status: 200, body: {} }], gCalls),
    );
    expect(gCalls[0]!.url).toContain('generativelanguage.googleapis.com');
  });
});

describe('model list', () => {
  it('keeps image models only, structured ones first, cheapest first, no batch variants', () => {
    const list = parseImageModels({
      data: [
        {
          id: 'a/text-only',
          architecture: { input_modalities: ['text'] },
          pricing: { prompt: '0' },
        },
        {
          id: 'b/vision-cheap',
          name: 'B',
          architecture: { input_modalities: ['text', 'image'] },
          pricing: { prompt: '0.0000001' },
          supported_parameters: [],
        },
        {
          id: 'c/vision-json',
          architecture: { input_modalities: ['image', 'text'] },
          pricing: { prompt: '0.000002' },
          supported_parameters: ['structured_outputs'],
        },
        {
          id: 'c/vision-json:batch',
          architecture: { input_modalities: ['image'] },
          pricing: { prompt: '0.000001' },
          supported_parameters: ['structured_outputs'],
        },
        {
          id: 'openrouter/auto',
          architecture: { input_modalities: ['image'] },
          pricing: { prompt: '-1' },
          supported_parameters: ['structured_outputs'],
        },
        {
          id: 'e/varies',
          architecture: { input_modalities: ['image'] },
          pricing: { prompt: '-1' },
          supported_parameters: ['structured_outputs'],
        },
        {
          id: 'd/free:free',
          architecture: { input_modalities: ['image'] },
          pricing: { prompt: '0' },
          supported_parameters: ['structured_outputs'],
        },
      ],
    });
    expect(list.map((m) => m.id)).toEqual([
      'd/free:free',
      'c/vision-json',
      'e/varies',
      'b/vision-cheap',
    ]);
    expect(list.find((m) => m.id === 'e/varies')?.inputPerMillion).toBeNull();
    expect(list[0]).toMatchObject({ free: true, structured: true, inputPerMillion: 0 });
    expect(list[1]).toMatchObject({ inputPerMillion: 2 });
    expect(parseImageModels({ nope: 1 })).toEqual([]);
  });
});
