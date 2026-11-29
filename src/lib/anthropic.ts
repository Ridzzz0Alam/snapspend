/**
 * Anthropic Messages API client (D96): Claude directly, and the OpenCode Zen models served on its
 * Messages endpoint (Claude, Qwen). Plain `fetch` like every other provider (no SDK), same prompt,
 * zod check, retry and typed errors. The key goes in the `x-api-key` header only.
 */
import type { ExtractedReceipt, FetchLike, GeminiResult } from './gemini';
import {
  defaultSleep,
  LLM_TIMEOUT_MS,
  missingInput,
  receiptFromText,
  requestJson,
  sendWithFallbacks,
  TEST_TIMEOUT_MS,
  type ReadOptions,
} from './chatCompletions';
import { buildReceiptPrompt, RECEIPT_RESPONSE_SCHEMA } from './receiptPrompt';

export const ANTHROPIC_API = 'https://api.anthropic.com/v1';
export const ANTHROPIC_VERSION = '2026-10-21';
const MAX_TOKENS = 16_000;
const RETRY_DELAY_MS = 2_000;

export interface MessagesEndpoint {
  name: string;
  baseUrl: string;
}

export const ANTHROPIC_ENDPOINT: MessagesEndpoint = { name: 'Anthropic', baseUrl: ANTHROPIC_API };

type JsonSchema = { [key: string]: unknown };

/**
 * Gemini's schema → JSON Schema for Claude's structured outputs: lower-case types, objects closed
 * with every field required, and `nullable` written as `anyOf: [type, null]`.
 */
export function toAnthropicSchema(schema: Record<string, unknown>): JsonSchema {
  const type = String(schema.type ?? '').toLowerCase();
  const out: JsonSchema = { type };
  if (Array.isArray(schema.enum)) out.enum = schema.enum;
  if (type === 'object' && schema.properties && typeof schema.properties === 'object') {
    const props = schema.properties as Record<string, Record<string, unknown>>;
    out.properties = Object.fromEntries(
      Object.entries(props).map(([k, v]) => [k, toAnthropicSchema(v)]),
    );
    out.required = Object.keys(props);
    out.additionalProperties = false;
  }
  if (type === 'array' && schema.items && typeof schema.items === 'object') {
    out.items = toAnthropicSchema(schema.items as Record<string, unknown>);
  }
  return schema.nullable ? { anyOf: [out, { type: 'null' }] } : out;
}

export const RECEIPT_ANTHROPIC_SCHEMA = toAnthropicSchema(RECEIPT_RESPONSE_SCHEMA);

/**
 * Bodies to try in order: JSON schema + low effort, then without effort (older models), then
 * plain (models behind OpenCode that take neither). Thinking is left at the model's default.
 */
export function anthropicBodies(
  images: readonly string[],
  categories: readonly string[] | undefined,
  model: string,
): object[] {
  const base = {
    model,
    max_tokens: MAX_TOKENS,
    messages: [
      {
        role: 'user',
        content: [
          ...images.map((data) => ({
            type: 'image',
            source: { type: 'base64', media_type: 'image/jpeg', data },
          })),
          { type: 'text', text: buildReceiptPrompt(categories) },
        ],
      },
    ],
  };
  const format = { type: 'json_schema', schema: RECEIPT_ANTHROPIC_SCHEMA };
  return [
    { ...base, output_config: { effort: 'low', format } },
    { ...base, output_config: { format } },
    base,
  ];
}

export function anthropicHeaders(apiKey: string): Record<string, string> {
  return {
    'Content-Type': 'application/json',
    'x-api-key': apiKey,
    'anthropic-version': ANTHROPIC_VERSION,
  };
}

interface MessageBody {
  content?: { type?: string; text?: string }[];
  stop_reason?: string | null;
}

/** The text of a Messages response, or a typed error (refusal, empty). */
export function messageAnswerText(
  body: unknown,
): GeminiResult<{ text: string; truncated: boolean }> {
  const b = body as MessageBody;
  const stop = b?.stop_reason ?? undefined;
  if (stop === 'refusal') {
    return {
      ok: false,
      error: { kind: 'blocked', detail: stop, message: 'The model refused to read this image.' },
    };
  }
  const text = Array.isArray(b?.content)
    ? b.content
        .map((p) => (p?.type === 'text' && typeof p.text === 'string' ? p.text : ''))
        .join('')
    : '';
  if (!text.trim()) {
    return {
      ok: false,
      error: {
        kind: 'empty_response',
        detail: stop,
        message: 'The model sent an empty answer. Try again.',
      },
    };
  }
  return { ok: true, value: { text, truncated: stop === 'max_tokens' } };
}

export async function extractReceiptAnthropic(
  endpoint: MessagesEndpoint,
  {
    apiKey,
    model,
    images,
    categories,
    fetchImpl,
    timeoutMs = LLM_TIMEOUT_MS,
    retryDelayMs = RETRY_DELAY_MS,
    sleep = defaultSleep,
  }: ReadOptions,
): Promise<GeminiResult<ExtractedReceipt>> {
  const key = apiKey.trim();
  const missing = missingInput(endpoint.name, key, false, images);
  if (missing) return missing;
  const modelName = model.trim();
  const response = await sendWithFallbacks(
    anthropicBodies(images, categories, modelName),
    (body) =>
      requestJson({
        url: `${endpoint.baseUrl}/messages`,
        method: 'POST',
        headers: anthropicHeaders(key),
        body,
        apiKey: key,
        name: endpoint.name,
        model: modelName,
        fetchImpl,
        timeoutMs,
      }),
    retryDelayMs,
    sleep,
  );
  if (!response.ok) return response;
  const answer = messageAnswerText(response.value);
  if (!answer.ok) return answer;
  return receiptFromText(answer.value.text, answer.value.truncated);
}

/** Settings → "Test key": a one-line question to the chosen model. */
export async function testAnthropicModel(
  endpoint: MessagesEndpoint,
  { apiKey, model, fetchImpl }: { apiKey: string; model: string; fetchImpl?: FetchLike },
): Promise<GeminiResult<{ model: string }>> {
  const key = apiKey.trim();
  if (!key) {
    return {
      ok: false,
      error: { kind: 'no_key', message: `Enter a ${endpoint.name} API key first.` },
    };
  }
  const res = await requestJson({
    url: `${endpoint.baseUrl}/messages`,
    method: 'POST',
    headers: anthropicHeaders(key),
    body: {
      model,
      max_tokens: 256,
      messages: [{ role: 'user', content: 'Reply with the word OK.' }],
    },
    apiKey: key,
    name: endpoint.name,
    model,
    fetchImpl,
    timeoutMs: TEST_TIMEOUT_MS,
  });
  return res.ok ? { ok: true, value: { model } } : res;
}
