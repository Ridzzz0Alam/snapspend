/**
 * Gemini settings on the device: the API key in expo-secure-store (Android Keystore-backed),
 * the model name in expo-sqlite's key-value store (not secret). DECISIONS D49.
 * Development builds may also take the key from the local `.env` (D52); a key saved in
 * Settings always wins. The full key never goes into React state, only its masked form.
 */
import * as SecureStore from 'expo-secure-store';
import Storage from 'expo-sqlite/kv-store';
import { useCallback, useEffect, useState } from 'react';

import { testApiKey, type GeminiResult } from '@/lib/gemini';
import { DEFAULT_OPENROUTER_MODEL, testOpenRouterKey } from '@/lib/openrouter';
import { parseProvider, type AiProvider, type ReaderConfig } from '@/lib/receiptReader';
import {
  cleanApiKey,
  maskApiKey,
  normalizeModelName,
  resolveApiKey,
  type ApiKeySource,
} from '@/lib/settings';

const API_KEY_KEY = 'gemini_api_key';
const MODEL_KEY = 'gemini_model';
/** O3, D95: which AI reads receipts, and the OpenRouter key and model. */
const PROVIDER_KEY = 'ai_provider';
const OPENROUTER_KEY_KEY = 'openrouter_api_key';
const OPENROUTER_MODEL_KEY = 'openrouter_model';

/**
 * `.env` key for development builds. Written as a literal `process.env.EXPO_PUBLIC_…` so Expo can
 * inline it, and behind `__DEV__` so release builds drop it (verified, D52).
 */
const DEV_ENV_KEY: string | undefined = __DEV__
  ? process.env.EXPO_PUBLIC_GEMINI_API_KEY
  : undefined;

export interface GeminiConfig {
  apiKey: string | null;
  /** Where the key came from, or null when there is none. */
  keySource: ApiKeySource | null;
  model: string;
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

export async function getOpenRouterConfig(): Promise<{ apiKey: string | null; model: string }> {
  const saved = await SecureStore.getItemAsync(OPENROUTER_KEY_KEY).catch(() => null);
  const model = (Storage.getItemSync(OPENROUTER_MODEL_KEY) ?? '').trim();
  return { apiKey: saved || null, model: model || DEFAULT_OPENROUTER_MODEL };
}

/** The scan flow's settings: the chosen provider with its key and model. */
export async function getReaderConfig(): Promise<ReaderConfig> {
  const provider = getProvider();
  if (provider === 'openrouter') return { provider, ...(await getOpenRouterConfig()) };
  const g = await getGeminiConfig();
  return { provider, apiKey: g.apiKey, model: g.model };
}

/** OpenRouter settings for Settings → Receipt reading (key masked, never in React state). */
export function useOpenRouterSettings() {
  const [maskedKey, setMaskedKey] = useState('');
  const [model, setModel] = useState(DEFAULT_OPENROUTER_MODEL);

  const refresh = useCallback(async () => {
    const cfg = await getOpenRouterConfig();
    setMaskedKey(maskApiKey(cfg.apiKey));
    setModel(cfg.model);
  }, []);

  useEffect(() => {
    let cancelled = false;
    getOpenRouterConfig()
      .then((cfg) => {
        if (cancelled) return;
        setMaskedKey(maskApiKey(cfg.apiKey));
        setModel(cfg.model);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, []);

  const saveKey = useCallback(
    async (input: string): Promise<boolean> => {
      const key = cleanApiKey(input);
      if (!key) return false;
      await SecureStore.setItemAsync(OPENROUTER_KEY_KEY, key);
      await refresh();
      return true;
    },
    [refresh],
  );

  const removeKey = useCallback(async () => {
    await SecureStore.deleteItemAsync(OPENROUTER_KEY_KEY);
    await refresh();
  }, [refresh]);

  const saveModel = useCallback((input: string): string => {
    const name = input.trim() || DEFAULT_OPENROUTER_MODEL;
    Storage.setItemSync(OPENROUTER_MODEL_KEY, name);
    setModel(name);
    return name;
  }, []);

  const testKey = useCallback(async () => {
    const cfg = await getOpenRouterConfig();
    return testOpenRouterKey({ apiKey: cfg.apiKey ?? '' });
  }, []);

  return { hasKey: maskedKey !== '', maskedKey, model, saveKey, removeKey, saveModel, testKey };
}

/** For non-UI callers: the Gemini key to use (or null), its source, and the model. */
export async function getGeminiConfig(): Promise<GeminiConfig> {
  const saved = await SecureStore.getItemAsync(API_KEY_KEY).catch(() => null);
  const { key, source } = resolveApiKey({ saved, envKey: DEV_ENV_KEY, isDev: __DEV__ });
  return {
    apiKey: key,
    keySource: source,
    model: normalizeModelName(Storage.getItemSync(MODEL_KEY)),
  };
}

export function useGeminiSettings() {
  const [loading, setLoading] = useState(true);
  const [maskedKey, setMaskedKey] = useState('');
  const [keySource, setKeySource] = useState<ApiKeySource | null>(null);
  const [model, setModel] = useState(() => normalizeModelName(null));

  const refresh = useCallback(async () => {
    const cfg = await getGeminiConfig();
    setMaskedKey(maskApiKey(cfg.apiKey));
    setKeySource(cfg.keySource);
    setModel(cfg.model);
  }, []);

  useEffect(() => {
    let cancelled = false;
    getGeminiConfig()
      .then((cfg) => {
        if (cancelled) return;
        setMaskedKey(maskApiKey(cfg.apiKey));
        setKeySource(cfg.keySource);
        setModel(cfg.model);
      })
      .catch(() => {
        // Settings unreadable: behave as if nothing is saved.
      })
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, []);

  /** Returns false (and saves nothing) when the input is blank. */
  const saveKey = useCallback(
    async (input: string): Promise<boolean> => {
      const key = cleanApiKey(input);
      if (!key) return false;
      await SecureStore.setItemAsync(API_KEY_KEY, key);
      await refresh();
      return true;
    },
    [refresh],
  );

  /** Removes the key saved in Settings (a dev build may then fall back to the `.env` key). */
  const removeKey = useCallback(async () => {
    await SecureStore.deleteItemAsync(API_KEY_KEY);
    await refresh();
  }, [refresh]);

  /** Saves the normalized name and returns it (blank → default model). */
  const saveModel = useCallback((input: string): string => {
    const name = normalizeModelName(input);
    Storage.setItemSync(MODEL_KEY, name);
    setModel(name);
    return name;
  }, []);

  const testKey = useCallback(async (): Promise<GeminiResult<{ model: string }>> => {
    const cfg = await getGeminiConfig();
    return testApiKey({ apiKey: cfg.apiKey ?? '', model: cfg.model });
  }, []);

  return {
    loading,
    hasKey: maskedKey !== '',
    maskedKey,
    keySource,
    model,
    saveKey,
    removeKey,
    saveModel,
    testKey,
  };
}
