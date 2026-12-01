/**
 * Settings → LLM API (SPEC §2.8, D49, D76, D95, D96): a drop-down of providers (Gemini, OpenAI,
 * Anthropic, OpenCode Zen, OpenRouter, Ollama), then that provider's API key (secure store,
 * masked), a drop-down of current models (or any model id typed by hand), and Test key.
 * The full key never enters React state; only its masked form is shown.
 */
import { useEffect, useMemo, useState } from 'react';
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  ScrollView,
  StyleSheet,
  TextInput,
} from 'react-native';

import { Dropdown, type DropdownOption } from '@/components/Dropdown';
import { ExternalLink } from '@/components/ExternalLink';
import { Banner } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import { getProvider, setProvider, useLlmSettings } from '@/hooks/useLlmSettings';
import type { GeminiResult } from '@/lib/gemini';
import {
  isOllamaCloud,
  parseOllamaModels,
  parseProvider,
  PROVIDERS,
  providerInfo,
  type AiProvider,
} from '@/lib/llmProviders';
import { fetchImageModels } from '@/lib/openrouter';

const OTHER = '__other__';

type TestState =
  | { status: 'idle' }
  | { status: 'testing' }
  | { status: 'done'; result: GeminiResult<{ model: string }> };

const PROVIDER_OPTIONS: DropdownOption[] = PROVIDERS.map((p) => ({
  value: p.id,
  title: p.label,
  subtitle: p.blurb,
}));

export default function LlmApiSettingsScreen() {
  const [provider, setProviderState] = useState<AiProvider>(getProvider);
  const settings = useLlmSettings(provider);
  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <SettingsGroup
          title="Provider"
          footer="Every provider gets the same prompt, and every answer is checked the same way. Each one keeps its own key and model."
        >
          <View style={styles.pad}>
            <Dropdown
              label="LLM provider"
              value={provider}
              options={PROVIDER_OPTIONS}
              onChange={(v) => {
                const p = parseProvider(v);
                setProvider(p);
                setProviderState(p);
              }}
            />
          </View>
        </SettingsGroup>
        {settings.loading ? (
          <ActivityIndicator />
        ) : (
          // Remount per provider so the inputs start from that provider's saved values.
          <ProviderForm key={provider} provider={provider} s={settings} />
        )}
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

function ProviderForm({
  provider,
  s,
}: {
  provider: AiProvider;
  s: ReturnType<typeof useLlmSettings>;
}) {
  const c = usePalette();
  const info = providerInfo(provider);
  const [editingKey, setEditingKey] = useState(false);
  const [keyInput, setKeyInput] = useState('');
  const [typing, setTyping] = useState(false);
  const [modelInput, setModelInput] = useState(s.model);
  const [serverInput, setServerInput] = useState(s.server);
  const [test, setTest] = useState<TestState>({ status: 'idle' });
  const [liveModels, setLiveModels] = useState<DropdownOption[]>([]);

  const cloud = provider !== 'ollama' || isOllamaCloud(s.server);
  const keyNeeded = info.keyRequired || cloud;
  const showKeyInput = !s.hasKey || editingKey;
  const inputStyle = [
    styles.input,
    { color: c.text, borderColor: c.border, backgroundColor: c.field },
  ];

  // OpenRouter and Ollama publish their model lists: add them below the short list.
  useEffect(() => {
    let cancelled = false;
    if (provider === 'openrouter') {
      fetchImageModels()
        .then((list) => {
          if (cancelled || !list) return;
          setLiveModels(
            list.map((m) => ({
              value: m.id,
              title: m.id,
              subtitle: [
                m.free ? 'free' : m.inputPerMillion != null ? `$${m.inputPerMillion}` : '',
                m.structured ? 'structured output' : 'JSON by prompt',
              ]
                .filter(Boolean)
                .join(', '),
            })),
          );
        })
        .catch(() => undefined);
    } else if (provider === 'ollama') {
      fetch(`${s.server}/v1/models`)
        .then((r) => (r.ok ? r.json() : null))
        .then((body) => {
          if (cancelled || !body) return;
          setLiveModels(
            parseOllamaModels(body).map((id) => ({
              value: id,
              title: id,
              subtitle: cloud ? 'On Ollama Cloud, reads images' : 'On your server',
            })),
          );
        })
        .catch(() => undefined);
    }
    return () => {
      cancelled = true;
    };
  }, [provider, s.server, cloud]);

  const modelOptions = useMemo(() => {
    const listed: DropdownOption[] = info.models.map((m) => ({
      value: m.id,
      title: m.id,
      subtitle: m.note,
    }));
    const seen = new Set(listed.map((o) => o.value));
    const extra = liveModels.filter((o) => !seen.has(o.value) && seen.add(o.value));
    const saved =
      !seen.has(s.model) && !extra.some((o) => o.value === s.model)
        ? [{ value: s.model, title: s.model, subtitle: 'Typed by hand' }]
        : [];
    return [
      ...saved,
      ...listed,
      ...extra,
      { value: OTHER, title: 'Other model…', subtitle: 'Type any model id' },
    ];
  }, [info.models, liveModels, s.model]);

  async function onSaveKey() {
    if (await s.saveKey(keyInput)) {
      setKeyInput('');
      setEditingKey(false);
      setTest({ status: 'idle' });
    }
  }

  function pickModel(id: string) {
    if (id === OTHER) {
      setModelInput('');
      setTyping(true);
      return;
    }
    setTyping(false);
    setModelInput(s.saveModel(id));
    setTest({ status: 'idle' });
  }

  function saveTypedModel() {
    if (!modelInput.trim()) return;
    pickModel(modelInput.trim());
  }

  return (
    <>
      {provider === 'ollama' && (
        <SettingsGroup
          title="Server"
          footer="https://ollama.com for Ollama Cloud, or the https address of a computer running Ollama. Android blocks plain http addresses in this build."
        >
          <View style={styles.pad}>
            <TextInput
              value={serverInput}
              onChangeText={setServerInput}
              onSubmitEditing={() => setServerInput(s.saveServer(serverInput))}
              onBlur={() => setServerInput(s.saveServer(serverInput))}
              placeholder="https://ollama.com"
              placeholderTextColor={c.muted}
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="url"
              accessibilityLabel="Ollama server address"
              style={inputStyle}
            />
          </View>
        </SettingsGroup>
      )}

      <SettingsGroup
        title={`${info.label} API key`}
        footer={
          <Text style={[styles.footer, { color: c.muted }]}>
            {keyNeeded
              ? 'Stored encrypted on this phone only. '
              : 'Not needed for your own server. '}
            Get a key at{' '}
            <ExternalLink href={info.keyUrl} style={{ color: c.link }}>
              {info.keyUrl.replace(/^https:\/\//, '')}
            </ExternalLink>
          </Text>
        }
      >
        {s.hasKey && (
          <SettingsRow
            icon="vpn_key"
            title={s.maskedKey}
            subtitle={
              s.keySource === 'env'
                ? 'From the .env file (development builds only). A key saved here takes priority.'
                : 'Saved on this phone'
            }
          />
        )}
        {s.hasKey && !editingKey && (
          <SettingsRow
            icon="edit"
            title="Replace key"
            chevron={false}
            onPress={() => setEditingKey(true)}
          />
        )}
        {s.hasKey && !editingKey && s.keySource === 'settings' && (
          <SettingsRow
            icon="delete"
            title="Remove key"
            danger
            chevron={false}
            onPress={() => {
              void s.removeKey();
              setTest({ status: 'idle' });
            }}
          />
        )}
        {showKeyInput && (
          <View style={styles.pad}>
            <TextInput
              value={keyInput}
              onChangeText={setKeyInput}
              placeholder={`Paste your ${info.label} API key`}
              placeholderTextColor={c.muted}
              secureTextEntry
              autoCapitalize="none"
              autoCorrect={false}
              autoComplete="off"
              importantForAutofill="no"
              accessibilityLabel={`${info.label} API key`}
              style={inputStyle}
            />
            <View style={styles.buttons}>
              <Button label="Save key" onPress={onSaveKey} disabled={!keyInput.trim()} />
              {s.hasKey && (
                <Button
                  label="Cancel"
                  kind="secondary"
                  onPress={() => {
                    setEditingKey(false);
                    setKeyInput('');
                  }}
                />
              )}
            </View>
          </View>
        )}
      </SettingsGroup>

      <SettingsGroup
        title="Model"
        footer={`It must read images. The default is ${info.defaultModel}. Prices are USD per million input tokens.`}
      >
        <View style={styles.pad}>
          <Dropdown
            label={`${info.label} model`}
            value={typing ? OTHER : s.model}
            options={modelOptions}
            onChange={pickModel}
          />
          {typing && (
            <TextInput
              value={modelInput}
              onChangeText={setModelInput}
              onSubmitEditing={saveTypedModel}
              autoFocus
              placeholder="Model id, e.g. provider/model-name"
              placeholderTextColor={c.muted}
              autoCapitalize="none"
              autoCorrect={false}
              accessibilityLabel="Model id"
              style={inputStyle}
            />
          )}
          {(typing || s.model !== info.defaultModel) && (
            <View style={styles.buttons}>
              {typing && (
                <Button
                  label="Use this model"
                  onPress={saveTypedModel}
                  disabled={!modelInput.trim()}
                />
              )}
              {typing ? (
                <Button label="Cancel" kind="secondary" onPress={() => setTyping(false)} />
              ) : (
                <Button
                  label="Use default"
                  kind="secondary"
                  onPress={() => pickModel(info.defaultModel)}
                />
              )}
            </View>
          )}
        </View>
      </SettingsGroup>

      <SettingsGroup>
        <SettingsRow
          icon="check_circle"
          title="Test key"
          subtitle={
            provider === 'gemini'
              ? `Sends a tiny request to ${s.model}`
              : `Asks ${s.model} for one word (costs a fraction of a cent)`
          }
          chevron={false}
          busy={test.status === 'testing'}
          disabled={keyNeeded && !s.hasKey}
          onPress={async () => {
            setTest({ status: 'testing' });
            setTest({ status: 'done', result: await s.testKey() });
          }}
        />
      </SettingsGroup>
      {test.status === 'done' && <TestResult result={test.result} />}
    </>
  );
}

function TestResult({ result }: { result: GeminiResult<{ model: string }> }) {
  const c = usePalette();
  if (result.ok) {
    return <Banner tone="ok">{`Works. Receipts will be read by ${result.value.model}.`}</Banner>;
  }
  return (
    <Banner tone="error">
      <Text style={{ color: c.error, fontWeight: '600' }}>✗ {result.error.message}</Text>
      {result.error.detail ? (
        <Text style={[styles.detail, { color: c.muted }]} selectable>
          {result.error.status ? `HTTP ${result.error.status}: ` : ''}
          {result.error.detail}
        </Text>
      ) : null}
    </Banner>
  );
}

const styles = StyleSheet.create({
  container: { padding: 16, gap: 24 },
  pad: { padding: 16, gap: 12, backgroundColor: 'transparent' },
  buttons: { flexDirection: 'row', gap: 12, flexWrap: 'wrap', backgroundColor: 'transparent' },
  footer: { fontSize: 12, lineHeight: 17, marginHorizontal: 16 },
  detail: { fontSize: 12, lineHeight: 17 },
  input: {
    fontFamily: FONT.regular,
    minHeight: 48,
    borderWidth: 1,
    borderRadius: 10,
    paddingHorizontal: 12,
    fontSize: 16,
  },
});
