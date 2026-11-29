/**
 * Which AI reads receipts (O3, D95): Gemini (default, SPEC §5) or a model on OpenRouter.
 * Both return the same validated result, so the scan queue doesn't care which one ran.
 */
import { extractReceipt, type ExtractedReceipt, type FetchLike, type GeminiResult } from './gemini';
import { extractReceiptOpenRouter } from './openrouter';

export type AiProvider = 'gemini' | 'openrouter';

export const AI_PROVIDERS: readonly { id: AiProvider; label: string }[] = [
  { id: 'gemini', label: 'Google Gemini' },
  { id: 'openrouter', label: 'OpenRouter (DeepSeek, GLM, Kimi, Qwen …)' },
];

export function parseProvider(value: string | null | undefined): AiProvider {
  return value === 'openrouter' ? 'openrouter' : 'gemini';
}

export interface ReaderConfig {
  provider: AiProvider;
  apiKey: string | null;
  model: string;
}

export function readReceipt(
  config: ReaderConfig,
  images: readonly string[],
  categories?: readonly string[],
  fetchImpl?: FetchLike,
): Promise<GeminiResult<ExtractedReceipt>> {
  const args = { apiKey: config.apiKey ?? '', model: config.model, images, categories, fetchImpl };
  return config.provider === 'openrouter' ? extractReceiptOpenRouter(args) : extractReceipt(args);
}
