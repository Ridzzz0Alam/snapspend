/**
 * Which LLM API reads receipts (O3, D95, D96): Gemini (default, SPEC §5), OpenAI, Anthropic,
 * OpenCode Zen, OpenRouter or Ollama. All return the same validated result, so the scan queue
 * doesn't care which one ran.
 */
import { ANTHROPIC_ENDPOINT, extractReceiptAnthropic, testAnthropicModel } from './anthropic';
import { extractReceiptChat, testChatModel, type ChatEndpoint } from './chatCompletions';
import {
  extractReceipt,
  testApiKey,
  type ExtractedReceipt,
  type FetchLike,
  type GeminiResult,
} from './gemini';
import {
  modelApi,
  normalizeOllamaServer,
  OPENAI_API,
  OPENCODE_CHAT_API,
  OPENCODE_MESSAGES_API,
  providerInfo,
  type AiProvider,
} from './llmProviders';
import { OPENROUTER_ENDPOINT } from './openrouter';

export { parseProvider, PROVIDERS, type AiProvider } from './llmProviders';

export interface ReaderConfig {
  provider: AiProvider;
  apiKey: string | null;
  model: string;
  /** Ollama only: the server (Ollama Cloud or a computer running Ollama). */
  server?: string;
}

function chatEndpoint(config: ReaderConfig): ChatEndpoint {
  switch (config.provider) {
    case 'openai':
      return { name: 'OpenAI', baseUrl: OPENAI_API, flavor: 'openai' };
    case 'opencode':
      return { name: 'OpenCode Zen', baseUrl: OPENCODE_CHAT_API, flavor: 'generic' };
    case 'ollama':
      return {
        name: 'Ollama',
        baseUrl: `${normalizeOllamaServer(config.server)}/v1`,
        flavor: 'generic',
        keyOptional: true,
      };
    default:
      return OPENROUTER_ENDPOINT;
  }
}

function messagesEndpoint(config: ReaderConfig) {
  return config.provider === 'opencode'
    ? { name: 'OpenCode Zen', baseUrl: OPENCODE_MESSAGES_API }
    : ANTHROPIC_ENDPOINT;
}

function modelOf(config: ReaderConfig): string {
  return config.model.trim() || providerInfo(config.provider).defaultModel;
}

export function readReceipt(
  config: ReaderConfig,
  images: readonly string[],
  categories?: readonly string[],
  fetchImpl?: FetchLike,
): Promise<GeminiResult<ExtractedReceipt>> {
  const model = modelOf(config);
  const args = { apiKey: config.apiKey ?? '', model, images, categories, fetchImpl };
  switch (modelApi(config.provider, model)) {
    case 'gemini':
      return extractReceipt(args);
    case 'messages':
      return extractReceiptAnthropic(messagesEndpoint(config), args);
    default:
      return extractReceiptChat(chatEndpoint(config), args);
  }
}

/** Settings → "Test key": checks the key and the chosen model together. */
export function testReader(
  config: ReaderConfig,
  fetchImpl?: FetchLike,
): Promise<GeminiResult<{ model: string }>> {
  const model = modelOf(config);
  const args = { apiKey: config.apiKey ?? '', model, fetchImpl };
  switch (modelApi(config.provider, model)) {
    case 'gemini':
      return testApiKey(args);
    case 'messages':
      return testAnthropicModel(messagesEndpoint(config), args);
    default:
      return testChatModel(chatEndpoint(config), args);
  }
}
