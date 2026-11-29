/**
 * The LLM APIs that can read receipts (D96) and a short list of current image-reading models for
 * each, so Settings can offer a drop-down instead of a free-text field. Any other model id can
 * still be typed. Model lists and prices were checked on 2026-11-29 against each provider's live
 * model list (Gemini ListModels, OpenRouter /models, OpenCode Zen /models, Ollama Cloud /v1/models).
 * Prices are USD per million input tokens.
 */
import { DEFAULT_GEMINI_MODEL } from './gemini';
import { DEFAULT_OPENROUTER_MODEL } from './openrouter';

export type AiProvider = 'gemini' | 'openai' | 'anthropic' | 'opencode' | 'openrouter' | 'ollama';

/** Which wire format a model is called with. */
export type ModelApi = 'gemini' | 'chat' | 'messages';

export interface ModelOption {
  id: string;
  /** One line under the id: what it is and what it costs. */
  note: string;
  /** OpenCode Zen serves some models on the Messages API instead of chat completions. */
  api?: 'chat' | 'messages';
}

export interface ProviderInfo {
  id: AiProvider;
  label: string;
  /** One line under the label in the drop-down. */
  blurb: string;
  keyUrl: `https://${string}`;
  keyRequired: boolean;
  defaultModel: string;
  models: readonly ModelOption[];
}

export const OPENAI_API = 'https://api.openai.com/v1';
export const OPENCODE_CHAT_API = 'https://opencode.ai/inference/openai/v1';
export const OPENCODE_MESSAGES_API = 'https://opencode.ai/inference/anthropic/v1';
/** Ollama Cloud. A computer running Ollama can be used instead (Settings → Server). */
export const OLLAMA_CLOUD = 'https://ollama.com';

export const PROVIDERS: readonly ProviderInfo[] = [
  {
    id: 'gemini',
    label: 'Google Gemini',
    blurb: 'Default. Free tier available',
    keyUrl: 'https://aistudio.google.com/apikey',
    keyRequired: true,
    defaultModel: DEFAULT_GEMINI_MODEL,
    models: [
      { id: 'gemini-3.8-flash', note: 'Default. Fast and accurate · $0.83' },
      { id: 'gemini-4-hydrogen', note: 'Newest everyday model, free tier · $1.50' },
      { id: 'gemini-4-argon', note: 'Fast frontier model · $2.00' },
      { id: 'gemini-4-carbon', note: 'Strongest reasoning · $2.00' },
      { id: 'gemini-4-neon', note: 'Newest (Nov 2026) · $3.00' },
      { id: 'gemini-3.6-flash', note: 'Reliable fallback when busy · $0.75' },
      { id: 'gemini-3.5-flash-lite', note: 'Cheapest · $0.30' },
    ],
  },
  {
    id: 'openai',
    label: 'OpenAI',
    blurb: 'GPT models',
    keyUrl: 'https://platform.openai.com/api-keys',
    keyRequired: true,
    defaultModel: 'gpt-6-luna',
    models: [
      { id: 'gpt-6-luna', note: 'Small and cheap · $0.10' },
      { id: 'gpt-6.1-terra', note: 'Balanced · $1.00' },
      { id: 'gpt-6.2-sol', note: 'Newest (Nov 2026) · $2.00' },
      { id: 'gpt-6.2-astra', note: 'Most capable · $8.00' },
      { id: 'gpt-5.6-luna', note: 'Previous small model · $0.20' },
      { id: 'gpt-5.4-mini', note: 'Older mini · $0.75' },
    ],
  },
  {
    id: 'anthropic',
    label: 'Anthropic',
    blurb: 'Claude models',
    keyUrl: 'https://platform.claude.com/settings/keys',
    keyRequired: true,
    defaultModel: 'claude-haiku-5-5',
    models: [
      { id: 'claude-haiku-5-5', note: 'Fast and cheap · $0.10' },
      { id: 'claude-sonnet-5-5', note: 'Balanced · $2.00' },
      { id: 'claude-opus-5-5', note: 'Very capable · $4.00' },
      { id: 'claude-fable-5-2', note: 'Most capable · $8.00' },
    ],
  },
  {
    id: 'opencode',
    label: 'OpenCode Zen',
    blurb: 'One key for DeepSeek, GLM, Kimi, Claude …',
    keyUrl: 'https://opencode.ai/auth',
    keyRequired: true,
    defaultModel: 'deepseek-v4.1-flash',
    models: [
      { id: 'deepseek-v4.1-flash', note: 'DeepSeek, cheap · $0.12', api: 'chat' },
      { id: 'deepseek-v4.1-flash-free', note: 'DeepSeek, free (rate limited)', api: 'chat' },
      { id: 'glm-5.3-flash', note: 'GLM (Z.ai) · $0.15', api: 'chat' },
      { id: 'qwen3.8-flash', note: 'Qwen · $0.15', api: 'messages' },
      { id: 'claude-haiku-5-5', note: 'Claude Haiku · $0.10', api: 'messages' },
      { id: 'mistral-large-4', note: 'Mistral · $0.68', api: 'chat' },
      { id: 'kimi-k3.1-pro', note: 'Kimi (Moonshot) · $2.00', api: 'chat' },
      { id: 'claude-sonnet-5-5', note: 'Claude Sonnet · $2.00', api: 'messages' },
    ],
  },
  {
    id: 'openrouter',
    label: 'OpenRouter',
    blurb: 'Hundreds of models with one key',
    keyUrl: 'https://openrouter.ai/settings/keys',
    keyRequired: true,
    defaultModel: DEFAULT_OPENROUTER_MODEL,
    models: [
      { id: 'deepseek/deepseek-v4.1-flash', note: 'DeepSeek, cheapest · $0.05' },
      { id: 'anthropic/claude-haiku-5.5', note: 'Claude Haiku · $0.10' },
      { id: 'openai/gpt-6-luna', note: 'GPT small · $0.10' },
      { id: 'qwen/qwen3.8-flash', note: 'Qwen · $0.15' },
      { id: 'z-ai/glm-5.3-flash', note: 'GLM (Z.ai) · $0.15' },
      { id: 'mistralai/mistral-small-2603', note: 'Mistral · $0.15' },
      { id: 'moonshotai/kimi-k3.1-pro', note: 'Kimi (Moonshot) · $0.25' },
      { id: 'google/gemini-3.8-flash', note: 'Gemini Flash · $0.83' },
      { id: 'x-ai/grok-4.7', note: 'Grok (xAI) · $2.00' },
    ],
  },
  {
    id: 'ollama',
    label: 'Ollama',
    blurb: 'Ollama Cloud, or your own computer',
    keyUrl: 'https://ollama.com/settings/keys',
    keyRequired: false,
    defaultModel: 'deepseek-v4.1-flash',
    models: [
      { id: 'deepseek-v4.1-flash', note: 'Cloud · DeepSeek' },
      { id: 'glm-5.3-flash', note: 'Cloud · GLM (Z.ai)' },
      { id: 'kimi-k3.1-pro', note: 'Cloud · Kimi (Moonshot)' },
      { id: 'mistral-large-4', note: 'Cloud · Mistral' },
      { id: 'gemma4:31b', note: 'Cloud or local · Gemma 4' },
      { id: 'mimo-v2.6-flash', note: 'Cloud · MiMo (Xiaomi)' },
      { id: 'qwen3-vl:8b', note: 'Local · Qwen3-VL, 6 GB' },
    ],
  },
];

export function providerInfo(id: AiProvider): ProviderInfo {
  return PROVIDERS.find((p) => p.id === id) ?? PROVIDERS[0]!;
}

export function parseProvider(value: string | null | undefined): AiProvider {
  return PROVIDERS.some((p) => p.id === value) ? (value as AiProvider) : 'gemini';
}

/** How to call a model: Gemini's own API, chat completions, or the Messages API. */
export function modelApi(provider: AiProvider, model: string): ModelApi {
  if (provider === 'gemini') return 'gemini';
  if (provider === 'anthropic') return 'messages';
  if (provider !== 'opencode') return 'chat';
  const listed = providerInfo('opencode').models.find((m) => m.id === model)?.api;
  if (listed) return listed;
  // OpenCode Zen serves Claude and most Qwen models on its Messages endpoint.
  return /^(claude-|qwen3\.[5-8]-(plus|flash))/.test(model) ? 'messages' : 'chat';
}

/**
 * A server address typed by hand → base URL with `/v1`: adds https:// when no scheme is given,
 * drops trailing slashes and a pasted `/v1` or `/api`. Blank → Ollama Cloud.
 */
export function normalizeOllamaServer(input: string | null | undefined): string {
  let s = (input ?? '').trim().replace(/\/+$/, '');
  if (!s) return OLLAMA_CLOUD;
  if (!/^https?:\/\//i.test(s)) s = `https://${s}`;
  return s.replace(/\/(v1|api)$/i, '');
}

export function isOllamaCloud(server: string): boolean {
  return /^https:\/\/(www\.)?ollama\.com$/i.test(normalizeOllamaServer(server));
}

/** Image-reading models a server offers (Ollama `/v1/models`), for the model drop-down. */
export function parseOllamaModels(body: unknown): string[] {
  const b = body as {
    data?: { id?: unknown }[];
    models?: { slug?: unknown; input_modalities?: unknown }[];
  };
  // Ollama Cloud lists input types; a local server doesn't, so all its models are offered.
  if (Array.isArray(b?.models) && b.models.some((m) => Array.isArray(m?.input_modalities))) {
    return b.models
      .filter((m) => Array.isArray(m.input_modalities) && m.input_modalities.includes('image'))
      .map((m) => String(m.slug))
      .sort();
  }
  if (!Array.isArray(b?.data)) return [];
  return b.data
    .map((m) => m?.id)
    .filter((id): id is string => typeof id === 'string')
    .sort();
}
