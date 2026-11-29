/**
 * LLM API providers (D96): the catalogue, routing each provider to the right endpoint and wire
 * format, headers (key only where it belongs), the 400 fallback to plainer bodies, the Messages API
 * client, and the Ollama helpers. No network: `fetch` is a mock.
 */
import {
  anthropicBodies,
  messageAnswerText,
  RECEIPT_ANTHROPIC_SCHEMA,
  toAnthropicSchema,
} from '@/lib/anthropic';
import { chatBodies, classifyChatError } from '@/lib/chatCompletions';
import {
  isOllamaCloud,
  modelApi,
  normalizeOllamaServer,
  parseOllamaModels,
  parseProvider,
  PROVIDERS,
  providerInfo,
} from '@/lib/llmProviders';
import { readReceipt, testReader, type ReaderConfig } from '@/lib/receiptReader';

const KEY = 'sk-test-secret-key-1234';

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
const chat = (content: unknown) => ({ choices: [{ finish_reason: 'stop', message: { content } }] });
const message = (text: string, stop = 'end_turn') => ({
  content: [{ type: 'text', text }],
  stop_reason: stop,
});
const headers = (c: Call) => c.init.headers as Record<string, string>;
const body = (c: Call) => JSON.parse(String(c.init.body)) as Record<string, unknown>;

async function read(config: ReaderConfig, responses: { status: number; body: unknown }[]) {
  const calls: Call[] = [];
  const out = await readReceipt(config, ['AAA'], undefined, mockFetch(responses, calls));
  return { out, calls };
}

describe('catalogue', () => {
  it('has the six providers, each with a listed default model', () => {
    expect(PROVIDERS.map((p) => p.id)).toEqual([
      'gemini',
      'openai',
      'anthropic',
      'opencode',
      'openrouter',
      'ollama',
    ]);
    for (const p of PROVIDERS) {
      expect(p.models.map((m) => m.id)).toContain(p.defaultModel);
      expect(new Set(p.models.map((m) => m.id)).size).toBe(p.models.length);
      expect(p.keyUrl).toMatch(/^https:\/\//);
    }
    expect(providerInfo('gemini').defaultModel).toBe('gemini-3.8-flash');
  });

  it('keeps em dashes out of text shown in the app', () => {
    expect(JSON.stringify(PROVIDERS)).not.toContain('—');
  });

  it('parses saved providers, falling back to Gemini', () => {
    expect(parseProvider('anthropic')).toBe('anthropic');
    expect(parseProvider('ollama')).toBe('ollama');
    expect(parseProvider(null)).toBe('gemini');
    expect(parseProvider('bard')).toBe('gemini');
  });

  it('routes OpenCode Claude and Qwen models to the Messages API', () => {
    expect(modelApi('opencode', 'deepseek-v4.1-flash')).toBe('chat');
    expect(modelApi('opencode', 'qwen3.8-flash')).toBe('messages');
    expect(modelApi('opencode', 'claude-opus-5-5')).toBe('messages');
    expect(modelApi('opencode', 'kimi-k3')).toBe('chat');
    expect(modelApi('anthropic', 'anything')).toBe('messages');
    expect(modelApi('openai', 'gpt-6-luna')).toBe('chat');
    expect(modelApi('gemini', 'gemini-4-neon')).toBe('gemini');
  });
});

describe('routing and headers', () => {
  it('OpenAI: chat completions with a Bearer key, no temperature, low reasoning', async () => {
    const { out, calls } = await read({ provider: 'openai', apiKey: KEY, model: 'gpt-6-luna' }, [
      { status: 200, body: chat(receiptJson) },
    ]);
    expect(out.ok).toBe(true);
    expect(calls[0]!.url).toBe('https://api.openai.com/v1/chat/completions');
    expect(headers(calls[0]!).Authorization).toBe(`Bearer ${KEY}`);
    expect(body(calls[0]!)).toMatchObject({ model: 'gpt-6-luna', reasoning_effort: 'low' });
    expect(body(calls[0]!)).not.toHaveProperty('temperature');
  });

  it('Anthropic: Messages API with x-api-key and a version, never a Bearer header', async () => {
    const { out, calls } = await read(
      { provider: 'anthropic', apiKey: KEY, model: 'claude-haiku-5-5' },
      [{ status: 200, body: message(receiptJson) }],
    );
    expect(out).toMatchObject({ ok: true, value: { receipt: { store: 'Tesco' } } });
    expect(calls[0]!.url).toBe('https://api.anthropic.com/v1/messages');
    expect(headers(calls[0]!)['x-api-key']).toBe(KEY);
    expect(headers(calls[0]!)['anthropic-version']).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(headers(calls[0]!)).not.toHaveProperty('Authorization');
    expect(body(calls[0]!)).toMatchObject({
      model: 'claude-haiku-5-5',
      output_config: { effort: 'low', format: { type: 'json_schema' } },
    });
    expect(calls[0]!.url).not.toContain(KEY);
  });

  it('OpenCode Zen: chat models and Messages models go to different endpoints', async () => {
    const a = await read({ provider: 'opencode', apiKey: KEY, model: 'glm-5.3-flash' }, [
      { status: 200, body: chat(receiptJson) },
    ]);
    expect(a.calls[0]!.url).toBe('https://opencode.ai/inference/openai/v1/chat/completions');
    const b = await read({ provider: 'opencode', apiKey: KEY, model: 'qwen3.8-flash' }, [
      { status: 200, body: message(receiptJson) },
    ]);
    expect(b.out.ok).toBe(true);
    expect(b.calls[0]!.url).toBe('https://opencode.ai/inference/anthropic/v1/messages');
  });

  it('Ollama: Cloud by default, own server without a key', async () => {
    const cloud = await read({ provider: 'ollama', apiKey: KEY, model: 'gemma4:31b' }, [
      { status: 200, body: chat(receiptJson) },
    ]);
    expect(cloud.calls[0]!.url).toBe('https://ollama.com/v1/chat/completions');
    const local = await read(
      { provider: 'ollama', apiKey: null, model: 'qwen3-vl:8b', server: 'https://box.lan:11434/' },
      [{ status: 200, body: chat(receiptJson) }],
    );
    expect(local.out.ok).toBe(true);
    expect(local.calls[0]!.url).toBe('https://box.lan:11434/v1/chat/completions');
    expect(headers(local.calls[0]!)).not.toHaveProperty('Authorization');
  });

  it('a blank model uses the provider default; a missing key is reported, not sent', async () => {
    const { calls } = await read({ provider: 'openai', apiKey: KEY, model: ' ' }, [
      { status: 200, body: chat(receiptJson) },
    ]);
    expect(body(calls[0]!).model).toBe('gpt-6-luna');
    const none = await read({ provider: 'anthropic', apiKey: null, model: '' }, []);
    expect(none.out).toMatchObject({ ok: false, error: { kind: 'no_key' } });
    expect(none.calls).toHaveLength(0);
  });

  it('Test key asks the chosen model one word on the right endpoint', async () => {
    const calls: Call[] = [];
    const out = await testReader(
      { provider: 'anthropic', apiKey: KEY, model: 'claude-sonnet-5-5' },
      mockFetch([{ status: 200, body: message('OK') }], calls),
    );
    expect(out).toEqual({ ok: true, value: { model: 'claude-sonnet-5-5' } });
    expect(calls[0]!.url).toBe('https://api.anthropic.com/v1/messages');
    const bad = await testReader(
      { provider: 'openai', apiKey: KEY, model: 'gpt-6-luna' },
      mockFetch([{ status: 401, body: { error: { message: 'Incorrect API key' } } }]),
    );
    expect(bad).toMatchObject({ ok: false, error: { kind: 'bad_key' } });
    if (!bad.ok) expect(bad.error.message).toContain('OpenAI');
  });
});

describe('fallback to plainer requests', () => {
  it('drops an unsupported field after a 400 and still reads the receipt', async () => {
    const { out, calls } = await read({ provider: 'opencode', apiKey: KEY, model: 'kimi-k3' }, [
      {
        status: 400,
        body: { error: { message: "Unsupported parameter: 'reasoning_effort' for this model" } },
      },
      { status: 200, body: chat(receiptJson) },
    ]);
    expect(out.ok).toBe(true);
    expect(calls).toHaveLength(2);
    expect(body(calls[0]!)).toHaveProperty('reasoning_effort');
    expect(body(calls[1]!)).not.toHaveProperty('reasoning_effort');
    expect(body(calls[1]!)).toHaveProperty('response_format');
  });

  it('gives up after the plainest body, and never retries an unknown model', async () => {
    const all400 = await read({ provider: 'ollama', apiKey: null, model: 'x' }, [
      { status: 400, body: { error: 'bad' } },
    ]);
    expect(all400.calls).toHaveLength(3);
    expect(all400.out).toMatchObject({ ok: false, error: { kind: 'bad_request' } });
    const unknown = await read({ provider: 'openai', apiKey: KEY, model: 'gpt-9' }, [
      { status: 404, body: { error: { message: 'The model gpt-9 does not exist' } } },
    ]);
    expect(unknown.calls).toHaveLength(1);
    expect(unknown.out).toMatchObject({ ok: false, error: { kind: 'model_not_found' } });
  });

  it('builds three bodies: full, schema only, plain', () => {
    const bodies = chatBodies(['A'], undefined, 'm', 'generic');
    expect(bodies[0]).toHaveProperty('temperature');
    expect(bodies[1]).not.toHaveProperty('temperature');
    expect(bodies[2]).not.toHaveProperty('response_format');
    const a = anthropicBodies(['A'], undefined, 'm');
    expect(a[0]).toMatchObject({ output_config: { effort: 'low' } });
    expect(a[1]).not.toMatchObject({ output_config: { effort: 'low' } });
    expect(a[2]).not.toHaveProperty('output_config');
  });

  it('tells an unknown model apart from an unsupported parameter', () => {
    const model = (msg: string) =>
      classifyChatError(400, JSON.stringify({ error: { message: msg } }), 'm', 'X').kind;
    expect(model('model "foo" not found')).toBe('model_not_found');
    expect(model('Invalid model: foo')).toBe('model_not_found');
    expect(model("'temperature' is not supported with this model.")).toBe('bad_request');
    expect(
      classifyChatError(
        429,
        '{"error":{"message":"You exceeded your quota","code":"insufficient_quota"}}',
        'm',
        'OpenAI',
      ).kind,
    ).toBe('bad_request');
  });
});

describe('Messages API answers', () => {
  it('writes nullable fields as anyOf and closes every object', () => {
    expect(
      toAnthropicSchema({
        type: 'OBJECT',
        properties: { a: { type: 'STRING', nullable: true }, b: { type: 'INTEGER' } },
      }),
    ).toEqual({
      type: 'object',
      properties: { a: { anyOf: [{ type: 'string' }, { type: 'null' }] }, b: { type: 'integer' } },
      required: ['a', 'b'],
      additionalProperties: false,
    });
    expect(JSON.stringify(RECEIPT_ANTHROPIC_SCHEMA)).not.toMatch(/nullable|"STRING"/);
  });

  it('joins text blocks, flags cut-off answers, reports refusals and empty answers', () => {
    expect(
      messageAnswerText({
        content: [
          { type: 'thinking', thinking: '' },
          { type: 'text', text: '{"a":' },
          { type: 'text', text: '1}' },
        ],
        stop_reason: 'max_tokens',
      }),
    ).toEqual({ ok: true, value: { text: '{"a":1}', truncated: true } });
    expect(messageAnswerText(message('', 'refusal'))).toMatchObject({
      ok: false,
      error: { kind: 'blocked' },
    });
    expect(messageAnswerText({ content: [] })).toMatchObject({
      ok: false,
      error: { kind: 'empty_response' },
    });
  });

  it('never puts the key into an error detail', async () => {
    const { out } = await read({ provider: 'anthropic', apiKey: KEY, model: 'claude-haiku-5-5' }, [
      { status: 401, body: { type: 'error', error: { message: `invalid x-api-key ${KEY}` } } },
    ]);
    expect(out).toMatchObject({ ok: false, error: { kind: 'bad_key' } });
    if (!out.ok) expect(out.error.detail).not.toContain(KEY);
  });
});

describe('Ollama helpers', () => {
  it('cleans a typed server address', () => {
    expect(normalizeOllamaServer('')).toBe('https://ollama.com');
    expect(normalizeOllamaServer(null)).toBe('https://ollama.com');
    expect(normalizeOllamaServer('ollama.com/')).toBe('https://ollama.com');
    expect(normalizeOllamaServer('https://box.lan:11434/v1/')).toBe('https://box.lan:11434');
    expect(normalizeOllamaServer('http://10.0.0.5:11434/api')).toBe('http://10.0.0.5:11434');
    expect(isOllamaCloud('https://ollama.com')).toBe(true);
    expect(isOllamaCloud('https://box.lan')).toBe(false);
  });

  it('lists image models from Ollama Cloud, and every model from a local server', () => {
    expect(
      parseOllamaModels({
        data: [{ id: 'glm-5.3' }, { id: 'kimi-k3' }],
        models: [
          { slug: 'kimi-k3', input_modalities: ['text', 'image'] },
          { slug: 'glm-5.3', input_modalities: ['text'] },
        ],
      }),
    ).toEqual(['kimi-k3']);
    expect(parseOllamaModels({ data: [{ id: 'qwen3-vl:8b' }, { id: 'gemma4:31b' }] })).toEqual([
      'gemma4:31b',
      'qwen3-vl:8b',
    ]);
    expect(parseOllamaModels(null)).toEqual([]);
  });
});
