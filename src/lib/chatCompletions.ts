/**
 * OpenAI-style "chat completions" client shared by every provider that speaks it (D95, D96):
 * OpenAI, OpenRouter, OpenCode Zen and Ollama. Same prompt, same zod check and the same retry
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

export const LLM_TIMEOUT_MS = 90_000;
export const TEST_TIMEOUT_MS = 30_000;
const RETRY_DELAY_MS = 2_000;
const MAX_DETAIL = 300;

/**
 * Which extra fields a provider gets on top of the standard ones. Unknown fields can make a
 * provider answer 400, so each request falls back to plainer bodies (see `chatBodies`).
 */
export type ChatFlavor = 'openrouter' | 'openai' | 'generic';

export interface ChatEndpoint {
  /** Shown in error messages: "The OpenAI API key was rejected." */
  name: string;
  /** Up to and including `/v1` (no trailing slash). */
  baseUrl: string;
  flavor: ChatFlavor;
  /** Ollama on your own computer needs no key. */
  keyOptional?: boolean;
  headers?: Record<string, string>;
}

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

function receiptMessages(images: readonly string[], categories: readonly string[] | undefined) {
  return [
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
  ];
}

const RESPONSE_FORMAT = {
  type: 'json_schema',
  json_schema: { name: 'receipt', strict: true, schema: RECEIPT_JSON_SCHEMA },
} as const;

/** The full request body for a provider: prompt + one JPEG data URI per page, JSON answer. */
export function buildChatReceiptRequest(
  images: readonly string[],
  categories: readonly string[] | undefined,
  model: string,
  flavor: ChatFlavor = 'openrouter',
) {
  const base = { model, messages: receiptMessages(images, categories) };
  if (flavor === 'openai') {
    // GPT-5 and later only accept the default temperature; low reasoning is plenty (like D88).
    return { ...base, response_format: RESPONSE_FORMAT, reasoning_effort: 'low' };
  }
  if (flavor === 'generic') {
    return { ...base, temperature: 0.1, response_format: RESPONSE_FORMAT, reasoning_effort: 'low' };
  }
  return {
    ...base,
    temperature: 0.1,
    response_format: RESPONSE_FORMAT,
    // Low reasoning where supported: reading a receipt doesn't need long thinking (like D88).
    reasoning: { effort: 'low', exclude: true },
  };
}

/**
 * Bodies to try in order when a provider answers 400 to an optional field: the full one, then
 * without temperature and reasoning, then without the JSON schema too (the prompt still asks for
 * JSON, and the answer is unwrapped and checked by zod either way).
 */
export function chatBodies(
  images: readonly string[],
  categories: readonly string[] | undefined,
  model: string,
  flavor: ChatFlavor,
): object[] {
  const messages = receiptMessages(images, categories);
  return [
    buildChatReceiptRequest(images, categories, model, flavor),
    { model, messages, response_format: RESPONSE_FORMAT },
    { model, messages },
  ];
}

function apiErrorMessage(bodyText: string): string | undefined {
  try {
    const e = (JSON.parse(bodyText) as { error?: { message?: unknown } | string })?.error;
    if (typeof e === 'string') return e.slice(0, MAX_DETAIL);
    return typeof e?.message === 'string' ? e.message.slice(0, MAX_DETAIL) : undefined;
  } catch {
    return bodyText ? bodyText.slice(0, MAX_DETAIL) : undefined;
  }
}

const UNKNOWN_MODEL =
  /model[^.]*(not found|does not exist|not exist|not a valid|invalid model|unknown|not supported by)|(not a valid|unknown|invalid|no such) model|model_not_found/i;

/** HTTP status + body → a typed error with a friendly message naming the provider. */
export function classifyChatError(
  status: number,
  bodyText: string,
  model: string,
  name: string,
): GeminiError {
  const detail = apiErrorMessage(bodyText);
  const err = (kind: GeminiErrorKind, message: string): GeminiError => ({
    kind,
    status,
    detail,
    message,
  });
  if (status === 401 || status === 403) {
    return err('bad_key', `The ${name} API key was rejected. Check it in Settings.`);
  }
  // OpenAI answers 429 with code "insufficient_quota" when the account has no credit.
  if (status === 402 || /insufficient_quota|credit balance|out of credits/i.test(bodyText)) {
    return err(
      'bad_request',
      `Your ${name} credits are used up. Add credits or pick another model.`,
    );
  }
  if (status === 404 || (status === 400 && UNKNOWN_MODEL.test(detail ?? ''))) {
    return err('model_not_found', `${name} has no model "${model}". Pick one in Settings.`);
  }
  if (status === 429) return err('rate_limited', `${name} is busy. Try again in a minute.`);
  if (status === 408 || status >= 500) {
    return err('server', 'The model had a server problem. Try again shortly.');
  }
  return err('bad_request', `${name} refused the request (HTTP ${status}).`);
}

export function redactKey(error: GeminiError, apiKey: string): GeminiError {
  if (!apiKey || !error.detail?.includes(apiKey)) return error;
  return { ...error, detail: error.detail.split(apiKey).join('[key]') };
}

export interface JsonRequest {
  url: string;
  method: 'GET' | 'POST';
  headers: Record<string, string>;
  body?: unknown;
  /** For redacting error details. */
  apiKey: string;
  name: string;
  model: string;
  fetchImpl?: FetchLike;
  timeoutMs?: number;
}

/** One HTTP round trip with a timeout: parsed JSON, or a typed error. Never throws. */
export async function requestJson({
  url,
  method,
  headers,
  body,
  apiKey,
  name,
  model,
  fetchImpl = fetch,
  timeoutMs = LLM_TIMEOUT_MS,
}: JsonRequest): Promise<GeminiResult<unknown>> {
  const controller = new AbortController();
  let timedOut = false;
  const timer = setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, timeoutMs);
  try {
    let response: Response;
    try {
      response = await fetchImpl(url, {
        method,
        headers,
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
        error: redactKey(
          {
            kind: 'network',
            message: `Could not reach ${name}. Check the internet connection.`,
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
        error: redactKey(classifyChatError(response.status, text, model, name), apiKey),
      };
    }
    try {
      const value = JSON.parse(text) as unknown;
      // OpenRouter can answer 200 with an error object when the upstream provider failed.
      const upstream = (value as { error?: { code?: unknown } })?.error;
      if (upstream && typeof upstream === 'object') {
        const code = typeof upstream.code === 'number' ? upstream.code : 502;
        return {
          ok: false,
          error: redactKey(classifyChatError(code, JSON.stringify(value), model, name), apiKey),
        };
      }
      return { ok: true, value };
    } catch {
      return {
        ok: false,
        error: {
          kind: 'bad_response',
          status: response.status,
          message: `${name} sent a response the app could not read.`,
        },
      };
    }
  } finally {
    clearTimeout(timer);
  }
}

export function chatHeaders(endpoint: ChatEndpoint, apiKey: string): Record<string, string> {
  return {
    'Content-Type': 'application/json',
    ...(apiKey ? { Authorization: `Bearer ${apiKey}` } : {}),
    ...endpoint.headers,
  };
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

/** Answer text → validated receipt, or `invalid_receipt` with the raw text for manual editing. */
export function receiptFromText(raw: string, truncated: boolean): GeminiResult<ExtractedReceipt> {
  const text = extractJsonText(raw);
  const validated = validateReceipt(text);
  if (!validated.ok) {
    return {
      ok: false,
      error: {
        kind: 'invalid_receipt',
        message: truncated
          ? 'The answer was cut off (receipt too long). Try again, or edit it by hand.'
          : `${validated.error.replace(/^Gemini/, 'The model')} You can retry or edit it by hand.`,
        issues: validated.issues,
        rawText: raw,
      },
    };
  }
  return { ok: true, value: { receipt: validated.data, rawJson: text } };
}

const RETRYABLE: ReadonlySet<GeminiErrorKind> = new Set(['rate_limited', 'server', 'timeout']);
export const defaultSleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export interface ReadOptions {
  apiKey: string;
  model: string;
  images: readonly string[];
  categories?: readonly string[];
  fetchImpl?: FetchLike;
  timeoutMs?: number;
  retryDelayMs?: number;
  sleep?: (ms: number) => Promise<void>;
}

/**
 * Sends the bodies in order: a 400 for an optional field moves on to the next (plainer) body,
 * and 429 / 5xx / timeout is retried once. Shared by the chat-completions and Messages clients.
 */
export async function sendWithFallbacks(
  bodies: readonly object[],
  send: (body: object) => Promise<GeminiResult<unknown>>,
  retryDelayMs: number,
  sleep: (ms: number) => Promise<void>,
): Promise<GeminiResult<unknown>> {
  let retried = false;
  let response: GeminiResult<unknown> = {
    ok: false,
    error: { kind: 'bad_request', message: 'Nothing to send.' },
  };
  for (let i = 0; i < bodies.length;) {
    response = await send(bodies[i]!);
    if (response.ok) return response;
    if (RETRYABLE.has(response.error.kind) && !retried) {
      retried = true;
      await sleep(retryDelayMs);
      continue;
    }
    if (response.error.kind === 'bad_request' && response.error.status === 400) {
      i++;
      continue;
    }
    return response;
  }
  return response;
}

export function missingInput(
  name: string,
  key: string,
  keyOptional: boolean | undefined,
  images: readonly string[],
): GeminiResult<never> | null {
  if (!key && !keyOptional) {
    return {
      ok: false,
      error: { kind: 'no_key', message: `Add your ${name} API key in Settings first.` },
    };
  }
  if (images.length === 0) {
    return { ok: false, error: { kind: 'bad_request', message: 'No receipt image to read.' } };
  }
  return null;
}

/** Reads a receipt through any chat-completions endpoint, then the zod check. */
export async function extractReceiptChat(
  endpoint: ChatEndpoint,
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
  const missing = missingInput(endpoint.name, key, endpoint.keyOptional, images);
  if (missing) return missing;
  const modelName = model.trim();
  const response = await sendWithFallbacks(
    chatBodies(images, categories, modelName, endpoint.flavor),
    (body) =>
      requestJson({
        url: `${endpoint.baseUrl}/chat/completions`,
        method: 'POST',
        headers: chatHeaders(endpoint, key),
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
  const answer = chatAnswerText(response.value);
  if (!answer.ok) return answer;
  return receiptFromText(answer.value.text, answer.value.truncated);
}

/** Settings → "Test key": a one-line question to the chosen model (costs a fraction of a cent). */
export async function testChatModel(
  endpoint: ChatEndpoint,
  { apiKey, model, fetchImpl }: { apiKey: string; model: string; fetchImpl?: FetchLike },
): Promise<GeminiResult<{ model: string }>> {
  const key = apiKey.trim();
  if (!key && !endpoint.keyOptional) {
    return {
      ok: false,
      error: { kind: 'no_key', message: `Enter a ${endpoint.name} API key first.` },
    };
  }
  const res = await requestJson({
    url: `${endpoint.baseUrl}/chat/completions`,
    method: 'POST',
    headers: chatHeaders(endpoint, key),
    body: { model, messages: [{ role: 'user', content: 'Reply with the word OK.' }] },
    apiKey: key,
    name: endpoint.name,
    model,
    fetchImpl,
    timeoutMs: TEST_TIMEOUT_MS,
  });
  return res.ok ? { ok: true, value: { model } } : res;
}
