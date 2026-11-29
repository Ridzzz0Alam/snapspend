/**
 * OpenRouter (O3, D95): many models (DeepSeek, GLM, Kimi, Qwen …) through one chat-completions
 * API. The request, retry and parsing live in chatCompletions.ts; this file holds what is
 * OpenRouter's own: the endpoint, the free key check, and the public model list.
 */
import {
  buildChatReceiptRequest,
  classifyChatError,
  extractReceiptChat,
  requestJson,
  TEST_TIMEOUT_MS,
  type ChatEndpoint,
  type ReadOptions,
} from './chatCompletions';
import type { ExtractedReceipt, FetchLike, GeminiError, GeminiResult } from './gemini';

export {
  chatAnswerText,
  extractJsonText,
  RECEIPT_JSON_SCHEMA,
  toJsonSchema,
} from './chatCompletions';

export const OPENROUTER_API = 'https://openrouter.ai/api/v1';

/**
 * Default model: reads images, supports structured output, and is among the cheapest image models
 * on OpenRouter (checked 2026-11-29 against the live model list). Changeable in Settings.
 */
export const DEFAULT_OPENROUTER_MODEL = 'deepseek/deepseek-v4.1-flash';

export const OPENROUTER_ENDPOINT: ChatEndpoint = {
  name: 'OpenRouter',
  baseUrl: OPENROUTER_API,
  flavor: 'openrouter',
  // App attribution shown on openrouter.ai (generic, no personal data).
  headers: { 'X-Title': 'Snap Spend' },
};

export function buildOpenRouterReceiptRequest(
  images: readonly string[],
  categories: readonly string[] | undefined,
  model: string,
) {
  return buildChatReceiptRequest(images, categories, model, 'openrouter');
}

export function classifyOpenRouterError(
  status: number,
  bodyText: string,
  model: string,
): GeminiError {
  return classifyChatError(status, bodyText, model, 'OpenRouter');
}

/** Reads a receipt through OpenRouter: one retry on 429 / 5xx / timeout, then the zod check. */
export function extractReceiptOpenRouter(
  opts: ReadOptions,
): Promise<GeminiResult<ExtractedReceipt>> {
  return extractReceiptChat(OPENROUTER_ENDPOINT, {
    ...opts,
    model: opts.model.trim() || DEFAULT_OPENROUTER_MODEL,
  });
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
  if (!key) {
    return { ok: false, error: { kind: 'no_key', message: 'Enter an OpenRouter API key first.' } };
  }
  const res = await requestJson({
    url: `${OPENROUTER_API}/key`,
    method: 'GET',
    headers: { Authorization: `Bearer ${key}`, ...OPENROUTER_ENDPOINT.headers },
    apiKey: key,
    name: 'OpenRouter',
    model: '',
    fetchImpl,
    timeoutMs: TEST_TIMEOUT_MS,
  });
  if (!res.ok) return res;
  const label = (res.value as { data?: { label?: unknown } })?.data?.label;
  return { ok: true, value: { label: typeof label === 'string' ? label : null } };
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
