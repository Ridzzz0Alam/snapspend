/**
 * Settings → Receipt reading (SPEC §2.8, D49, D76, D95): which AI reads receipts (Gemini or a
 * model on OpenRouter), its API key (secure store, masked), model, and Test key.
 * The full key never enters React state; only its masked form is shown.
 */
import { useMemo, useState } from 'react';
import {
  ActivityIndicator,
  KeyboardAvoidingView,
  ScrollView,
  StyleSheet,
  TextInput,
} from 'react-native';

import { ExternalLink } from '@/components/ExternalLink';
import { Banner } from '@/components/form';
import { SettingsGroup, SettingsRow } from '@/components/SettingsList';
import { Text, View } from '@/components/Themed';
import { Button, usePalette } from '@/components/ui';
import { FONT } from '@/constants/fonts';
import {
  getProvider,
  setProvider,
  useGeminiSettings,
  useOpenRouterSettings,
} from '@/hooks/useGeminiSettings';
import { DEFAULT_GEMINI_MODEL, type GeminiResult } from '@/lib/gemini';
import { DEFAULT_OPENROUTER_MODEL, fetchImageModels, type ImageModel } from '@/lib/openrouter';
import { AI_PROVIDERS, type AiProvider } from '@/lib/receiptReader';

type TestState =
  | { status: 'idle' }
  | { status: 'testing' }
  | { status: 'done'; result: GeminiResult<{ model: string }> };

export default function ReceiptReadingSettingsScreen() {
  const settings = useGeminiSettings();
  const [provider, setProviderState] = useState<AiProvider>(getProvider);
  if (settings.loading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }
  const choose = (p: AiProvider) => {
    setProvider(p);
    setProviderState(p);
  };
  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior="height">
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <SettingsGroup
          title="Who reads receipts"
          footer="Both get the same prompt and every answer is checked the same way. Gemini is the default."
        >
          {AI_PROVIDERS.map((p) => (
            <SettingsRow
              key={p.id}
              title={p.label}
              selected={provider === p.id}
              onPress={() => choose(p.id)}
            />
          ))}
        </SettingsGroup>
        {provider === 'gemini' ? <GeminiForm s={settings} /> : <OpenRouterForm />}
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

/** Mounted only after settings have loaded, so the inputs start from the saved values. */
function GeminiForm({ s }: { s: ReturnType<typeof useGeminiSettings> }) {
  const c = usePalette();
  const [editingKey, setEditingKey] = useState(false);
  const [keyInput, setKeyInput] = useState('');
  const [modelInput, setModelInput] = useState(s.model);
  const [test, setTest] = useState<TestState>({ status: 'idle' });

  const showKeyInput = !s.hasKey || editingKey;
  const inputStyle = [
    styles.input,
    { color: c.text, borderColor: c.border, backgroundColor: c.field },
  ];

  async function onSaveKey() {
    if (await s.saveKey(keyInput)) {
      setKeyInput('');
      setEditingKey(false);
      setTest({ status: 'idle' });
    }
  }

  async function onTest() {
    setTest({ status: 'testing' });
    setTest({ status: 'done', result: await s.testKey() });
  }

  function onSaveModel() {
    setModelInput(s.saveModel(modelInput));
    setTest({ status: 'idle' });
  }

  return (
    <>
      <SettingsGroup
        title="Gemini API key"
        footer={
          <Text style={[styles.footer, { color: c.muted }]}>
            Stored encrypted on this phone only. Get a free key at{' '}
            <ExternalLink href="https://aistudio.google.com/apikey" style={{ color: c.link }}>
              aistudio.google.com/apikey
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
              placeholder="Paste your Gemini API key"
              placeholderTextColor={c.muted}
              secureTextEntry
              autoCapitalize="none"
              autoCorrect={false}
              autoComplete="off"
              importantForAutofill="no"
              accessibilityLabel="Gemini API key"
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

      <SettingsGroup title="Model" footer={`Default: ${DEFAULT_GEMINI_MODEL}`}>
        <View style={styles.pad}>
          <TextInput
            value={modelInput}
            onChangeText={setModelInput}
            onSubmitEditing={onSaveModel}
            onBlur={onSaveModel}
            placeholder={DEFAULT_GEMINI_MODEL}
            placeholderTextColor={c.muted}
            autoCapitalize="none"
            autoCorrect={false}
            accessibilityLabel="Gemini model name"
            style={inputStyle}
          />
          {(modelInput.trim() !== s.model || s.model !== DEFAULT_GEMINI_MODEL) && (
            <View style={styles.buttons}>
              {modelInput.trim() !== s.model && <Button label="Save model" onPress={onSaveModel} />}
              {s.model !== DEFAULT_GEMINI_MODEL && (
                <Button
                  label="Use default"
                  kind="secondary"
                  onPress={() => {
                    setModelInput(s.saveModel(DEFAULT_GEMINI_MODEL));
                    setTest({ status: 'idle' });
                  }}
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
          subtitle={`Sends a tiny request to ${s.model}`}
          chevron={false}
          busy={test.status === 'testing'}
          disabled={!s.hasKey}
          onPress={onTest}
        />
      </SettingsGroup>
      {test.status === 'done' && (
        <TestResult result={test.result} okText={(v) => `✓ Key works with ${v.model}.`} />
      )}
    </>
  );
}

function OpenRouterForm() {
  const c = usePalette();
  const s = useOpenRouterSettings();
  const [editingKey, setEditingKey] = useState(false);
  const [keyInput, setKeyInput] = useState('');
  const [modelInput, setModelInput] = useState(s.model);
  const [test, setTest] = useState<
    | { status: 'idle' }
    | { status: 'testing' }
    | { status: 'done'; result: GeminiResult<{ label: string | null }> }
  >({ status: 'idle' });
  const [models, setModels] = useState<ImageModel[] | null | 'loading' | 'failed'>(null);
  const [search, setSearch] = useState('');

  // The saved model arrives after the first render: take it in once it changes.
  const [seenModel, setSeenModel] = useState(s.model);
  if (seenModel !== s.model) {
    setSeenModel(s.model);
    setModelInput(s.model);
  }

  const inputStyle = [
    styles.input,
    { color: c.text, borderColor: c.border, backgroundColor: c.field },
  ];
  const showKeyInput = !s.hasKey || editingKey;

  const shown = useMemo(() => {
    if (!Array.isArray(models)) return [];
    const q = search.trim().toLowerCase();
    return (q ? models.filter((m) => `${m.id} ${m.name}`.toLowerCase().includes(q)) : models).slice(
      0,
      40,
    );
  }, [models, search]);

  async function loadModels() {
    setModels('loading');
    setModels((await fetchImageModels()) ?? 'failed');
  }

  function pick(id: string) {
    setModelInput(s.saveModel(id));
    setTest({ status: 'idle' });
  }

  return (
    <>
      <SettingsGroup
        title="OpenRouter API key"
        footer={
          <Text style={[styles.footer, { color: c.muted }]}>
            Stored encrypted on this phone only. Create a key at{' '}
            <ExternalLink href="https://openrouter.ai/settings/keys" style={{ color: c.link }}>
              openrouter.ai/settings/keys
            </ExternalLink>
            . Paid models need credits on your OpenRouter account.
          </Text>
        }
      >
        {s.hasKey && (
          <SettingsRow icon="vpn_key" title={s.maskedKey} subtitle="Saved on this phone" />
        )}
        {s.hasKey && !editingKey && (
          <SettingsRow
            icon="edit"
            title="Replace key"
            chevron={false}
            onPress={() => setEditingKey(true)}
          />
        )}
        {s.hasKey && !editingKey && (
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
              placeholder="Paste your OpenRouter API key"
              placeholderTextColor={c.muted}
              secureTextEntry
              autoCapitalize="none"
              autoCorrect={false}
              autoComplete="off"
              importantForAutofill="no"
              accessibilityLabel="OpenRouter API key"
              style={inputStyle}
            />
            <View style={styles.buttons}>
              <Button
                label="Save key"
                disabled={!keyInput.trim()}
                onPress={async () => {
                  if (await s.saveKey(keyInput)) {
                    setKeyInput('');
                    setEditingKey(false);
                    setTest({ status: 'idle' });
                  }
                }}
              />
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
        footer={`It must read images. Default: ${DEFAULT_OPENROUTER_MODEL}. Models marked JSON ✓ follow the receipt format most reliably.`}
      >
        <View style={styles.pad}>
          <TextInput
            value={modelInput}
            onChangeText={setModelInput}
            onSubmitEditing={() => pick(modelInput)}
            onBlur={() => modelInput.trim() !== s.model && pick(modelInput)}
            placeholder={DEFAULT_OPENROUTER_MODEL}
            placeholderTextColor={c.muted}
            autoCapitalize="none"
            autoCorrect={false}
            accessibilityLabel="OpenRouter model"
            style={inputStyle}
          />
          <View style={styles.buttons}>
            {models === null && (
              <Button label="Choose from the list" kind="secondary" onPress={loadModels} />
            )}
            {s.model !== DEFAULT_OPENROUTER_MODEL && (
              <Button
                label="Use default"
                kind="secondary"
                onPress={() => pick(DEFAULT_OPENROUTER_MODEL)}
              />
            )}
          </View>
          {models === 'loading' && <ActivityIndicator />}
          {Array.isArray(models) && (
            <TextInput
              value={search}
              onChangeText={setSearch}
              placeholder="Search: deepseek, glm, kimi, qwen…"
              placeholderTextColor={c.muted}
              autoCapitalize="none"
              autoCorrect={false}
              accessibilityLabel="Search models"
              style={inputStyle}
            />
          )}
        </View>
        {Array.isArray(models) &&
          shown.map((m) => (
            <SettingsRow
              key={m.id}
              title={m.id}
              subtitle={[
                m.free
                  ? 'free'
                  : m.inputPerMillion != null
                    ? `$${m.inputPerMillion} / M input`
                    : '',
                m.structured ? 'JSON ✓' : 'JSON by prompt',
              ]
                .filter(Boolean)
                .join(' · ')}
              selected={m.id === s.model}
              onPress={() => pick(m.id)}
            />
          ))}
        {models === 'failed' && (
          <SettingsRow
            title="Could not load the model list"
            subtitle="Check the connection, then tap to try again"
            onPress={loadModels}
          />
        )}
      </SettingsGroup>

      <SettingsGroup>
        <SettingsRow
          icon="check_circle"
          title="Test key"
          subtitle="Checks the key with OpenRouter (free)"
          chevron={false}
          busy={test.status === 'testing'}
          disabled={!s.hasKey}
          onPress={async () => {
            setTest({ status: 'testing' });
            setTest({ status: 'done', result: await s.testKey() });
          }}
        />
      </SettingsGroup>
      {test.status === 'done' && (
        <TestResult
          result={test.result}
          okText={(v) =>
            `✓ Key works${v.label ? ` (${v.label})` : ''}. Receipts will be read by ${s.model}.`
          }
        />
      )}
    </>
  );
}

function TestResult<T>({ result, okText }: { result: GeminiResult<T>; okText: (v: T) => string }) {
  const c = usePalette();
  if (result.ok) {
    return <Banner tone="ok">{okText(result.value)}</Banner>;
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
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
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
