/**
 * LLM API settings on the device (D49, D95, D96): which provider reads receipts, each provider's
 * API key in expo-secure-store (Android Keystore-backed) and its model in expo-sqlite's key-value
 * store (not secret). Every provider keeps its own key and model, so switching back and forth
 * loses nothing. Development builds may also take the Gemini key from the local `.env` (D52); a
 * key saved in Settings always wins. The full key never goes into React state, only its masked form.
 */
import * as SecureStore from 'expo-secure-store';
import Storage from 'expo-sqlite/kv-store';
import { useCallback, useEffect, useState } from 'react';

import type { GeminiResult } from '@/lib/gemini';
import {
  normalizeOllamaServer,
  parseProvider,
  providerInfo,
  type AiProvider,
} from '@/lib/llmProviders';
import { testReader, type ReaderConfig } from '@/lib/receiptReader';
import {
  cleanApiKey,
  maskApiKey,
  normalizeModelName,
  resolveApiKey,
  type ApiKeySource,
} from '@/lib/settings';

const PROVIDER_KEY = 'ai_provider';
const OLLAMA_SERVER_KEY = 'ollama_server';
/** `gemini_api_key`, `openrouter_api_key` … (the first two names predate D96 and are kept). */
const keyKey = (p: AiProvider) => `${p}_api_key`;
const modelKey = (p: AiProvider) => `${p}_model`;

/**
 * `.env` key for development builds. Written as a literal `process.env.EXPO_PUBLIC_…` so Expo can
 * inline it, and behind `__DEV__` so release builds drop it (verified, D52).
 */
const DEV_ENV_KEY: string | undefined = __DEV__
  ? process.env.EXPO_PUBLIC_GEMINI_API_KEY
  : undefined;

export interface ProviderConfig {
  apiKey: string | null;
  /** Where the key came from, or null when there is none. */
  keySource: ApiKeySource | null;
  model: string;
  server: string;
}

export function getProvider(): AiProvider {
  try {
    return parseProvider(Storage.getItemSync(PROVIDER_KEY));
  } catch {
    return 'gemini';
  }
}

export function setProvider(provider: AiProvider): void {
  Storage.setItemSync(PROVIDER_KEY, provider);
}

function cleanModel(provider: AiProvider, input: string | null | undefined): string {
  if (provider === 'gemini') return normalizeModelName(input);
  return (input ?? '').trim() || providerInfo(provider).defaultModel;
}

export async function getProviderConfig(provider: AiProvider): Promise<ProviderConfig> {
  const saved = await SecureStore.getItemAsync(keyKey(provider)).catch(() => null);
  const { key, source } =
    provider === 'gemini'
      ? resolveApiKey({ saved, envKey: DEV_ENV_KEY, isDev: __DEV__ })
      : { key: saved || null, source: saved ? ('settings' as const) : null };
  return {
    apiKey: key,
    keySource: source,
    model: cleanModel(provider, Storage.getItemSync(modelKey(provider))),
    server: normalizeOllamaServer(Storage.getItemSync(OLLAMA_SERVER_KEY)),
  };
}

/** The scan flow's settings: the chosen provider with its key, model and server. */
export async function getReaderConfig(): Promise<ReaderConfig> {
  const provider = getProvider();
  const { apiKey, model, server } = await getProviderConfig(provider);
  return { provider, apiKey, model, server };
}

/** Settings for one provider (key masked, never in React state). */
export function useLlmSettings(provider: AiProvider) {
  const [loaded, setLoaded] = useState<AiProvider | null>(null);
  const [maskedKey, setMaskedKey] = useState('');
  const [keySource, setKeySource] = useState<ApiKeySource | null>(null);
  const [model, setModel] = useState(() => providerInfo(provider).defaultModel);
  const [server, setServer] = useState(() => normalizeOllamaServer(null));

  const apply = useCallback((cfg: ProviderConfig) => {
    setMaskedKey(maskApiKey(cfg.apiKey));
    setKeySource(cfg.keySource);
    setModel(cfg.model);
    setServer(cfg.server);
  }, []);

  useEffect(() => {
    let cancelled = false;
    getProviderConfig(provider)
      .then((cfg) => !cancelled && apply(cfg))
      // Settings unreadable: behave as if nothing is saved.
      .catch(() => undefined)
      .finally(() => !cancelled && setLoaded(provider));
    return () => {
      cancelled = true;
    };
  }, [provider, apply]);

  const refresh = useCallback(
    async () => apply(await getProviderConfig(provider)),
    [provider, apply],
  );

  /** Returns false (and saves nothing) when the input is blank. */
  const saveKey = useCallback(
    async (input: string): Promise<boolean> => {
      const key = cleanApiKey(input);
      if (!key) return false;
      await SecureStore.setItemAsync(keyKey(provider), key);
      await refresh();
      return true;
    },
    [provider, refresh],
  );

  /** Removes the key saved in Settings (a dev build may then fall back to the `.env` key). */
  const removeKey = useCallback(async () => {
    await SecureStore.deleteItemAsync(keyKey(provider));
    await refresh();
  }, [provider, refresh]);

  /** Saves the cleaned name and returns it (blank → the provider's default model). */
  const saveModel = useCallback(
    (input: string): string => {
      const name = cleanModel(provider, input);
      Storage.setItemSync(modelKey(provider), name);
      setModel(name);
      return name;
    },
    [provider],
  );

  const saveServer = useCallback((input: string): string => {
    const url = normalizeOllamaServer(input);
    Storage.setItemSync(OLLAMA_SERVER_KEY, url);
    setServer(url);
    return url;
  }, []);

  const testKey = useCallback(async (): Promise<GeminiResult<{ model: string }>> => {
    const cfg = await getProviderConfig(provider);
    return testReader({ provider, apiKey: cfg.apiKey, model: cfg.model, server: cfg.server });
  }, [provider]);

  return {
    loading: loaded !== provider,
    hasKey: maskedKey !== '',
    maskedKey,
    keySource,
    model,
    server,
    saveKey,
    removeKey,
    saveModel,
    saveServer,
    testKey,
  };
}
