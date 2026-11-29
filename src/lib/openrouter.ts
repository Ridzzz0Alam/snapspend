/**
 * OpenRouter client for reading receipts with other models (O3, D95): DeepSeek, GLM, Kimi, Qwen …
 * through one OpenAI-style "chat completions" API. Same prompt, same zod check and the same retry
 * rule as Gemini (SPEC §5); only the request and response shapes differ. Plain `fetch`, typed
 * results, never throws. The key goes in the Authorization header only and is never logged.
 */
import type {
  ExtractedReceipt,
  FetchLike,
  GeminiError,
  GeminiErrorKind,
  GeminiResult,
} from './gemini';
import { buildReceiptPrompt, RECEIPT_RESPONSE_SCHEMA } from './receiptPrompt';
import { validateReceipt } from './receiptSchema';

export const OPENROUTER_API = 'https://openrouter.ai/api/v1';

/**
 * Default model: reads images, supports structured output, and is among the cheapest image models
 * on OpenRouter (checked 2026-11-29 against the live model list). Changeable in Settings.
 */
export const DEFAULT_OPENROUTER_MODEL = 'deepseek/deepseek-v4.1-flash';

export const OPENROUTER_TIMEOUT_MS = 90_000;
const RETRY_DELAY_MS = 2_000;
const MAX_DETAIL = 300;

type JsonSchema = { [key: string]: unknown };

/**
 * Gemini's OpenAPI-style schema → standard JSON Schema: lower-case types, `nullable: true` →
 * `["string","null"]`, and every object closed with all its properties required (what OpenAI-style
 * strict structured output expects; optional fields are nullable instead).
 */
export function toJsonSchema(schema: Record<string, unknown>): JsonSchema {
  const type = String(schema.type ?? '').toLowerCase();
  const out: JsonSchema = {};
  out.type = schema.nullable ? [type, 'null'] : type;
  if (Array.isArray(schema.enum)) out.enum = schema.nullable ? [...schema.enum, null] : schema.enum;
  if (type === 'object' && schema.properties && typeof schema.properties === 'object') {
    const props = schema.properties as Record<string, Record<string, unknown>>;
    out.properties = Object.fromEntries(
      Object.entries(props).map(([k, v]) => [k, toJsonSchema(v)]),
    );
    out.required = Object.keys(props);
    out.additionalProperties = false;
  }
  if (type === 'array' && schema.items && typeof schema.items === 'object') {
    out.items = toJsonSchema(schema.items as Record<string, unknown>);
  }
  return out;
}

export const RECEIPT_JSON_SCHEMA = toJsonSchema(RECEIPT_RESPONSE_SCHEMA);

/** The chat-completions body: prompt + one JPEG data URI per page, JSON answer. */
export function buildOpenRouterReceiptRequest(
  images: readonly string[],
  categories: readonly string[] | undefined,
  model: string,
) {
  return {
    model,
    temperature: 0.1,
    messages: [
      {
        role: 'user',
        content: [
          { type: 'text', text: buildReceiptPrompt(categories) },
          ...images.map((data) => ({
            type: 'image_url',
            image_url: { url: `data:image/jpeg;base64,${data}` },
          })),
        ],
      },
    ],
    response_format: {
      type: 'json_schema',
      json_schema: { name: 'receipt', strict: true, schema: RECEIPT_JSON_SCHEMA },
    },
    // Low reasoning where supported: reading a receipt doesn't need long thinking (like D88).
    reasoning: { effort: 'low', exclude: true },
  };
}

function apiErrorMessage(bodyText: string): string | undefined {
  try {
    const e = (JSON.parse(bodyText) as { error?: { message?: unknown } })?.error;
    return typeof e?.message === 'string' ? e.message.slice(0, MAX_DETAIL) : undefined;
  } catch {
    return bodyText ? bodyText.slice(0, MAX_DETAIL) : undefined;
  }
}

export function classifyOpenRouterError(
  status: number,
  bodyText: string,
  model: string,
): GeminiError {
  const detail = apiErrorMessage(bodyText);
  const err = (kind: GeminiErrorKind, message: string): GeminiError => ({
    kind,
    status,
    detail,
    message,
  });
  if (status === 401 || status === 403) {
    return err('bad_key', 'The OpenRouter API key was rejected. Check it in Settings.');
  }
  if (status === 402) {
    return err(
      'bad_request',
      'Your OpenRouter credits are used up. Add credits or pick a free model.',
    );
  }
  if (status === 404 || (status === 400 && /model|not a valid/i.test(detail ?? ''))) {
    return err('model_not_found', `OpenRouter has no model "${model}". Pick one in Settings.`);
  }
  if (status === 429) return err('rate_limited', 'OpenRouter is busy. Try again in a minute.');
  if (status === 408 || status >= 500) {
    return err('server', 'The model had a server problem. Try again shortly.');
  }
  return err('bad_request', `OpenRouter refused the request (HTTP ${status}).`);
}

function redact(error: GeminiError, apiKey: string): GeminiError {
  if (!apiKey || !error.detail?.includes(apiKey)) return error;
  return { ...error, detail: error.detail.split(apiKey).join('[key]') };
}

interface CallOptions {
  apiKey: string;
  model: string;
  fetchImpl?: FetchLike;
  timeoutMs?: number;
}

async function call(
  method: 'GET' | 'POST',
  path: string,
  body: unknown,
  { apiKey, model, fetchImpl = fetch, timeoutMs = OPENROUTER_TIMEOUT_MS }: CallOptions,
): Promise<GeminiResult<unknown>> {
  const controller = new AbortController();
  let timedOut = false;
  const timer = setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, timeoutMs);
  try {
    let response: Response;
    try {
      response = await fetchImpl(`${OPENROUTER_API}${path}`, {
        method,
        headers: {
          Authorization: `Bearer ${apiKey}`,
          'Content-Type': 'application/json',
          // App attribution shown on openrouter.ai (generic, no personal data).
          'X-Title': 'Snap Spend',
        },
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: controller.signal,
      });
    } catch (e) {
      if (timedOut) {
        return {
          ok: false,
          error: { kind: 'timeout', message: 'The model took too long to answer. Try again.' },
        };
      }
      return {
        ok: false,
        error: redact(
          {
            kind: 'network',
            message: 'Could not reach OpenRouter. Check the internet connection.',
            detail: e instanceof Error ? e.message.slice(0, MAX_DETAIL) : undefined,
          },
          apiKey,
        ),
      };
    }
    const text = await response.text().catch(() => '');
    if (!response.ok) {
      return {
        ok: false,
        error: redact(classifyOpenRouterError(response.status, text, model), apiKey),
      };
    }
    try {
      const value = JSON.parse(text) as unknown;
      // OpenRouter can answer 200 with an error object when the upstream provider failed.
      const upstream = (value as { error?: { code?: unknown; message?: unknown } })?.error;
      if (upstream && typeof upstream === 'object') {
        const code = typeof upstream.code === 'number' ? upstream.code : 502;
        return {
          ok: false,
          error: redact(classifyOpenRouterError(code, JSON.stringify(value), model), apiKey),
        };
      }
      return { ok: true, value };
    } catch {
      return {
        ok: false,
        error: {
          kind: 'bad_response',
          status: response.status,
          message: 'OpenRouter sent a response the app could not read.',
        },
      };
    }
  } finally {
    clearTimeout(timer);
  }
}

/** Settings → "Test key": GET /key checks the key without spending anything. */
export async function testOpenRouterKey({
  apiKey,
  fetchImpl,
}: {
  apiKey: string;
  fetchImpl?: FetchLike;
}): Promise<GeminiResult<{ label: string | null }>> {
  const key = apiKey.trim();
  if (!key)
    return { ok: false, error: { kind: 'no_key', message: 'Enter an OpenRouter API key first.' } };
  const res = await call('GET', '/key', undefined, {
    apiKey: key,
    model: '',
    fetchImpl,
    timeoutMs: 30_000,
  });
  if (!res.ok) return res;
  const label = (res.value as { data?: { label?: unknown } })?.data?.label;
  return { ok: true, value: { label: typeof label === 'string' ? label : null } };
}

interface ChatBody {
  choices?: {
    finish_reason?: string | null;
    message?: {
      content?: string | { type?: string; text?: string }[] | null;
      refusal?: string | null;
    };
  }[];
}

/** The answer text of a chat completion (array content joined), or a typed error. */
export function chatAnswerText(body: unknown): GeminiResult<{ text: string; truncated: boolean }> {
  const choice = (body as ChatBody)?.choices?.[0];
  const finish = choice?.finish_reason ?? undefined;
  if (choice?.message?.refusal || finish === 'content_filter') {
    return {
      ok: false,
      error: {
        kind: 'blocked',
        detail: choice?.message?.refusal ?? finish,
        message: 'The model refused to read this image.',
      },
    };
  }
  const content = choice?.message?.content;
  const text =
    typeof content === 'string'
      ? content
      : Array.isArray(content)
        ? content.map((p) => (typeof p?.text === 'string' ? p.text : '')).join('')
        : '';
  if (!text.trim()) {
    return {
      ok: false,
      error: {
        kind: 'empty_response',
        detail: finish,
        message: 'The model sent an empty answer. Try again.',
      },
    };
  }
  return { ok: true, value: { text, truncated: finish === 'length' } };
}

/** Some models wrap JSON in ```json fences or add a sentence around it: keep the object only. */
export function extractJsonText(text: string): string {
  const fenced = /```(?:json)?\s*([\s\S]*?)```/i.exec(text);
  const inner = (fenced ? fenced[1]! : text).trim();
  const start = inner.indexOf('{');
  const end = inner.lastIndexOf('}');
  return start >= 0 && end > start ? inner.slice(start, end + 1) : inner;
}

const RETRYABLE: ReadonlySet<GeminiErrorKind> = new Set(['rate_limited', 'server', 'timeout']);
const defaultSleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/** Reads a receipt through OpenRouter: one retry on 429 / 5xx / timeout, then the zod check. */
export async function extractReceiptOpenRouter({
  apiKey,
  model,
  images,
  categories,
  fetchImpl,
  timeoutMs = OPENROUTER_TIMEOUT_MS,
  retryDelayMs = RETRY_DELAY_MS,
  sleep = defaultSleep,
}: {
  apiKey: string;
  model: string;
  images: readonly string[];
  categories?: readonly string[];
  fetchImpl?: FetchLike;
  timeoutMs?: number;
  retryDelayMs?: number;
  sleep?: (ms: number) => Promise<void>;
}): Promise<GeminiResult<ExtractedReceipt>> {
  const key = apiKey.trim();
  const modelName = model.trim() || DEFAULT_OPENROUTER_MODEL;
  if (!key) {
    return {
      ok: false,
      error: { kind: 'no_key', message: 'Add your OpenRouter API key in Settings first.' },
    };
  }
  if (images.length === 0) {
    return { ok: false, error: { kind: 'bad_request', message: 'No receipt image to read.' } };
  }
  const body = buildOpenRouterReceiptRequest(images, categories, modelName);
  const opts = { apiKey: key, model: modelName, fetchImpl, timeoutMs };
  let response = await call('POST', '/chat/completions', body, opts);
  if (!response.ok && RETRYABLE.has(response.error.kind)) {
    await sleep(retryDelayMs);
    response = await call('POST', '/chat/completions', body, opts);
  }
  if (!response.ok) return response;

  const answer = chatAnswerText(response.value);
  if (!answer.ok) return answer;
  const text = extractJsonText(answer.value.text);
  const validated = validateReceipt(text);
  if (!validated.ok) {
    return {
      ok: false,
      error: {
        kind: 'invalid_receipt',
        message: answer.value.truncated
          ? 'The answer was cut off (receipt too long). Try again, or edit it by hand.'
          : `${validated.error.replace(/^Gemini/, 'The model')} You can retry or edit it by hand.`,
        issues: validated.issues,
        rawText: answer.value.text,
      },
    };
  }
  return { ok: true, value: { receipt: validated.data, rawJson: text } };
}

export interface ImageModel {
  id: string;
  name: string;
  /** USD per million input tokens, or null if unknown. */
  inputPerMillion: number | null;
  /** Supports `response_format` json_schema (more reliable JSON). */
  structured: boolean;
  free: boolean;
}

/** Image-reading models from GET /models, structured-output ones first, then cheapest first. */
export function parseImageModels(body: unknown): ImageModel[] {
  const data = (body as { data?: unknown })?.data;
  if (!Array.isArray(data)) return [];
  const out: ImageModel[] = [];
  for (const m of data as Record<string, unknown>[]) {
    const arch = m?.architecture as { input_modalities?: unknown } | undefined;
    const inputs = Array.isArray(arch?.input_modalities) ? arch.input_modalities : [];
    if (typeof m?.id !== 'string' || !inputs.includes('image') || m.id.endsWith(':batch')) continue;
    // Routers (openrouter/auto…) may pick a model that can't read images: leave them out.
    if (m.id.startsWith('openrouter/')) continue;
    const params = Array.isArray(m.supported_parameters)
      ? (m.supported_parameters as string[])
      : [];
    const price = Number((m.pricing as { prompt?: unknown } | undefined)?.prompt);
    out.push({
      id: m.id,
      name: typeof m.name === 'string' ? m.name : m.id,
      // Negative prices (-1) mean "varies": unknown.
      inputPerMillion:
        Number.isFinite(price) && price >= 0 ? Math.round(price * 1e6 * 1000) / 1000 : null,
      structured: params.includes('structured_outputs'),
      free: m.id.endsWith(':free') || price === 0,
    });
  }
  return out.sort(
    (a, b) =>
      Number(b.structured) - Number(a.structured) ||
      (a.inputPerMillion ?? 1e9) - (b.inputPerMillion ?? 1e9) ||
      a.id.localeCompare(b.id),
  );
}

/** The public model list (no key needed). */
export async function fetchImageModels(fetchImpl: FetchLike = fetch): Promise<ImageModel[] | null> {
  try {
    const res = await fetchImpl(`${OPENROUTER_API}/models`, { method: 'GET' });
    if (!res.ok) return null;
    return parseImageModels(await res.json());
  } catch {
    return null;
  }
}
