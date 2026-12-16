package com.snapspend.app.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapspend.app.AppContainer
import com.snapspend.app.data.ProviderScreenState
import com.snapspend.app.data.cleanModelName
import com.snapspend.app.data.getProviderScreenState
import com.snapspend.app.data.prefs.PrefKeys
import com.snapspend.app.data.removeApiKey
import com.snapspend.app.data.saveApiKey
import com.snapspend.app.data.saveModel
import com.snapspend.app.data.saveServer
import com.snapspend.app.data.setProvider
import com.snapspend.app.data.testProvider
import com.snapspend.app.ui.components.Banner
import com.snapspend.app.ui.components.BannerTone
import com.snapspend.app.ui.components.ButtonKind
import com.snapspend.app.ui.components.Dropdown
import com.snapspend.app.ui.components.DropdownOption
import com.snapspend.app.ui.components.SettingsDivider
import com.snapspend.app.ui.components.SettingsGroup
import com.snapspend.app.ui.components.SettingsRow
import com.snapspend.app.ui.components.SnapButton
import com.snapspend.app.ui.components.SnapText
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.InterRegular
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.core.llm.AiProvider
import com.snapspend.core.llm.GeminiResult
import com.snapspend.core.llm.ModelTestResult
import com.snapspend.core.llm.PROVIDERS
import com.snapspend.core.llm.fetchImageModels
import com.snapspend.core.llm.fetchOllamaModels
import com.snapspend.core.llm.isOllamaCloud
import com.snapspend.core.llm.normalizeOllamaServer
import com.snapspend.core.llm.parseProvider
import com.snapspend.core.llm.providerInfo
import com.snapspend.core.misc.ApiKeySource
import kotlinx.coroutines.launch

private const val OTHER = "__other__"

private fun openUrl(
    context: Context,
    url: String,
) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

@Composable
fun LlmSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val c = LocalSnapPalette.current
    val scope = rememberCoroutineScope()
    val prefs = container.preferences
    val rawProvider by prefs.stringFlow(PrefKeys.AI_PROVIDER).collectAsStateWithLifecycle(initialValue = null)
    val provider = parseProvider(rawProvider)
    val providerOptions = PROVIDERS.map { DropdownOption(it.id.wire, it.label, it.blurb) }
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = "LLM API", onBack = onBack)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(
                title = "Provider",
                footer =
                    "Every provider gets the same prompt, and every answer is checked the same way. Each one " +
                        "keeps its own key and model.",
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Dropdown(
                        label = "LLM provider",
                        value = provider.wire,
                        options = providerOptions,
                        onChange = { v ->
                            val p = parseProvider(v)
                            scope.launch { setProvider(prefs, p) }
                        },
                    )
                }
            }
            key(provider) { ProviderForm(provider, container) }
        }
    }
}

@Composable
private fun ProviderForm(
    provider: AiProvider,
    container: AppContainer,
) {
    val c = LocalSnapPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = container.preferences
    val secrets = container.secretStore
    val info = providerInfo(provider)
    var loading by remember { mutableStateOf(true) }
    var maskedKey by remember { mutableStateOf("") }
    var keySource by remember { mutableStateOf<ApiKeySource?>(null) }
    var model by remember { mutableStateOf(info.defaultModel) }
    var server by remember { mutableStateOf(normalizeOllamaServer(null)) }
    var editingKey by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    var modelInput by remember { mutableStateOf(info.defaultModel) }
    var serverInput by remember { mutableStateOf(normalizeOllamaServer(null)) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<GeminiResult<ModelTestResult>?>(null) }
    var liveModels by remember { mutableStateOf<List<DropdownOption>>(emptyList()) }

    suspend fun applyState(updateInputs: Boolean) {
        val st: ProviderScreenState = getProviderScreenState(prefs, secrets, provider)
        maskedKey = st.maskedKey
        keySource = st.keySource
        model = st.model
        server = st.server
        if (updateInputs) {
            modelInput = st.model
            serverInput = st.server
        }
    }

    LaunchedEffect(provider) {
        try {
            applyState(updateInputs = true)
        } catch (_: Exception) {
        }
        loading = false
    }

    val cloud = provider != AiProvider.OLLAMA || isOllamaCloud(server)
    LaunchedEffect(provider, server, cloud) {
        liveModels = emptyList()
        if (provider == AiProvider.OPENROUTER) {
            val list =
                try {
                    fetchImageModels()
                } catch (_: Exception) {
                    null
                }
            if (list != null) {
                liveModels =
                    list.map { m ->
                        val price =
                            if (m.free) {
                                "free"
                            } else if (m.inputPerMillion != null) {
                                "\$${m.inputPerMillion}"
                            } else {
                                ""
                            }
                        val subtitle =
                            listOf(
                                price,
                                if (m.structured) "structured output" else "JSON by prompt",
                            ).filter { it.isNotEmpty() }.joinToString(", ")
                        DropdownOption(value = m.id, title = m.id, subtitle = subtitle)
                    }
            }
        } else if (provider == AiProvider.OLLAMA) {
            val ids =
                try {
                    fetchOllamaModels(server)
                } catch (_: Exception) {
                    null
                }
            if (ids != null) {
                liveModels =
                    ids.map { id ->
                        DropdownOption(
                            value = id,
                            title = id,
                            subtitle = if (cloud) "On Ollama Cloud, reads images" else "On your server",
                        )
                    }
            }
        }
    }

    val modelOptions =
        remember(info, liveModels, model) {
            val listed = info.models.map { m -> DropdownOption(m.id, m.id, m.note) }
            val seen = listed.map { it.value }.toMutableSet()
            val extra = liveModels.filter { seen.add(it.value) }
            val saved =
                if (!seen.contains(model) && extra.none { it.value == model }) {
                    listOf(DropdownOption(value = model, title = model, subtitle = "Typed by hand"))
                } else {
                    emptyList()
                }
            saved + listed + extra + DropdownOption(OTHER, "Other model…", "Type any model id")
        }

    val keyNeeded = info.keyRequired || cloud
    val hasKey = maskedKey.isNotEmpty()
    val showKeyInput = !hasKey || editingKey

    fun saveKey() {
        scope.launch {
            if (saveApiKey(secrets, provider, keyInput)) {
                try {
                    applyState(updateInputs = false)
                } catch (_: Exception) {
                }
                keyInput = ""
                editingKey = false
                testResult = null
            }
        }
    }

    fun removeKey() {
        scope.launch {
            removeApiKey(secrets, provider)
            try {
                applyState(updateInputs = false)
            } catch (_: Exception) {
            }
            testResult = null
        }
    }

    fun pickModel(id: String) {
        if (id == OTHER) {
            modelInput = ""
            typing = true
            return
        }
        typing = false
        val saved = cleanModelName(provider, id)
        model = saved
        modelInput = saved
        testResult = null
        scope.launch {
            try {
                saveModel(prefs, provider, id)
            } catch (_: Exception) {
            }
        }
    }

    fun saveTypedModel() {
        if (modelInput.trim().isEmpty()) return
        pickModel(modelInput.trim())
    }

    fun saveServerNow() {
        scope.launch {
            try {
                val url = saveServer(prefs, serverInput)
                server = url
                serverInput = url
            } catch (_: Exception) {
            }
        }
    }

    fun runTest() {
        testing = true
        scope.launch {
            val result =
                try {
                    testProvider(prefs, secrets, provider)
                } catch (e: Exception) {
                    GeminiResult.Err(
                        com.snapspend.core.llm.GeminiError(
                            kind = com.snapspend.core.llm.GeminiErrorKind.NETWORK,
                            message = e.message ?: "Test failed.",
                        ),
                    )
                }
            testResult = result
            testing = false
        }
    }

    if (loading) {
        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (provider == AiProvider.OLLAMA) {
        SettingsGroup(
            title = "Server",
            footer =
                "https://ollama.com for Ollama Cloud, or the https address of a computer running Ollama. " +
                    "Android blocks plain http addresses in this build.",
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsTextField(
                    value = serverInput,
                    onChange = { serverInput = it },
                    placeholder = "https://ollama.com",
                    accessibilityLabel = "Ollama server address",
                    keyboardType = KeyboardType.Uri,
                    onDone = ::saveServerNow,
                    onBlur = ::saveServerNow,
                )
            }
        }
    }

    SettingsGroup(
        title = "${info.label} API key",
        footerContent = {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SnapText(
                    text =
                        (if (keyNeeded) "Stored encrypted on this phone only. " else "Not needed for your own server. ") +
                            "Get a key at",
                    color = c.muted,
                    fontSize = 12f,
                    lineHeight = 17f,
                )
                val linkText = info.keyUrl.replace(Regex("^https://"), "")
                SnapText(
                    text = linkText,
                    modifier =
                        Modifier
                            .clickable(role = Role.Button) { openUrl(context, info.keyUrl) }
                            .semantics { contentDescription = "Open ${info.keyUrl}" },
                    color = c.link,
                    fontSize = 12f,
                    lineHeight = 17f,
                )
            }
        },
    ) {
        if (hasKey) {
            SettingsRow(
                icon = "vpn_key",
                title = maskedKey,
                subtitle =
                    if (keySource == ApiKeySource.ENV) {
                        "From the .env file (development builds only). A key saved here takes priority."
                    } else {
                        "Saved on this phone"
                    },
            )
            if (!editingKey) {
                SettingsDivider()
                SettingsRow(
                    icon = "edit",
                    title = "Replace key",
                    chevron = false,
                    onPress = { editingKey = true },
                )
                if (keySource == ApiKeySource.SETTINGS) {
                    SettingsDivider()
                    SettingsRow(
                        icon = "delete",
                        title = "Remove key",
                        danger = true,
                        chevron = false,
                        onPress = ::removeKey,
                    )
                }
            }
        }
        if (showKeyInput) {
            if (hasKey) SettingsDivider()
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsTextField(
                    value = keyInput,
                    onChange = { keyInput = it },
                    placeholder = "Paste your ${info.label} API key",
                    accessibilityLabel = "${info.label} API key",
                    secure = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SnapButton(
                        label = "Save key",
                        onClick = ::saveKey,
                        disabled = keyInput.trim().isEmpty(),
                    )
                    if (hasKey) {
                        SnapButton(
                            label = "Cancel",
                            kind = ButtonKind.SECONDARY,
                            onClick = {
                                editingKey = false
                                keyInput = ""
                            },
                        )
                    }
                }
            }
        }
    }

    SettingsGroup(
        title = "Model",
        footer =
            "It must read images. The default is ${info.defaultModel}. Prices are USD per million input tokens.",
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Dropdown(
                label = "${info.label} model",
                value = if (typing) OTHER else model,
                options = modelOptions,
                onChange = ::pickModel,
            )
            if (typing) {
                SettingsTextField(
                    value = modelInput,
                    onChange = { modelInput = it },
                    placeholder = "Model id, e.g. provider/model-name",
                    accessibilityLabel = "Model id",
                    autoFocus = true,
                    onDone = ::saveTypedModel,
                )
            }
            if (typing || model != info.defaultModel) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (typing) {
                        SnapButton(
                            label = "Use this model",
                            onClick = ::saveTypedModel,
                            disabled = modelInput.trim().isEmpty(),
                        )
                        SnapButton(
                            label = "Cancel",
                            kind = ButtonKind.SECONDARY,
                            onClick = { typing = false },
                        )
                    } else {
                        SnapButton(
                            label = "Use default",
                            kind = ButtonKind.SECONDARY,
                            onClick = { pickModel(info.defaultModel) },
                        )
                    }
                }
            }
        }
    }

    SettingsGroup {
        SettingsRow(
            icon = "check_circle",
            title = "Test key",
            subtitle =
                if (provider == AiProvider.GEMINI) {
                    "Sends a tiny request to $model"
                } else {
                    "Asks $model for one word (costs a fraction of a cent)"
                },
            chevron = false,
            busy = testing,
            disabled = keyNeeded && !hasKey,
            onPress = ::runTest,
        )
    }

    val currentResult = testResult
    if (!testing && currentResult != null) {
        when (currentResult) {
            is GeminiResult.Ok -> {
                Banner(
                    tone = BannerTone.OK,
                    text = "Works. Receipts will be read by ${currentResult.value.model}.",
                )
            }
            is GeminiResult.Err -> {
                Banner(tone = BannerTone.ERROR) {
                    SnapText(
                        text = "✗ ${currentResult.error.message}",
                        color = c.error,
                        fontWeight = 600,
                    )
                    val detail = currentResult.error.detail
                    if (detail != null) {
                        val prefix =
                            currentResult.error.status?.let { "HTTP $it: " } ?: ""
                        SnapText(
                            text = "$prefix$detail",
                            color = c.muted,
                            fontSize = 12f,
                            lineHeight = 17f,
                            selectable = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    secure: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    autoFocus: Boolean = false,
    onDone: (() -> Unit)? = null,
    onBlur: (() -> Unit)? = null,
) {
    val c = LocalSnapPalette.current
    val shape = RoundedCornerShape(10.dp)
    val focusRequester = remember { FocusRequester() }
    var wasFocused by remember { mutableStateOf(false) }
    if (autoFocus) {
        LaunchedEffect(Unit) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(c.field, shape)
                .border(1.dp, c.border, shape)
                .semantics { contentDescription = accessibilityLabel }
                .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (autoFocus) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged {
                        if (it.isFocused) {
                            wasFocused = true
                        } else if (wasFocused) {
                            wasFocused = false
                            onBlur?.invoke()
                        }
                    },
            singleLine = true,
            textStyle =
                TextStyle(
                    color = c.text,
                    fontFamily = InterRegular,
                    fontSize = 16.sp,
                ),
            cursorBrush = SolidColor(c.primary),
            visualTransformation =
                if (secure) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = if (secure) KeyboardType.Password else keyboardType,
                    imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
                ),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        SnapText(
                            text = placeholder,
                            color = c.muted,
                            fontSize = 16f,
                        )
                    }
                    inner()
                }
            },
        )
    }
}
