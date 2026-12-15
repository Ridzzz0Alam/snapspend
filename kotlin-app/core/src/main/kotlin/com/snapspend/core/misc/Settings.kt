package com.snapspend.core.misc

import com.snapspend.core.text.JS_SPACES

/** Matches `DEFAULT_GEMINI_MODEL` in `src/lib/gemini.ts`; the client itself is not ported here. */
const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"

private const val MASK = "••••••••"

/** A pasted key often carries spaces or a line break; API keys never contain whitespace. */
fun cleanApiKey(input: String): String = input.replace(JS_SPACES, "")

/** `••••••••abcd`. Keys shorter than 8 characters are fully hidden. */
fun maskApiKey(key: String?): String {
    if (key.isNullOrEmpty()) return ""
    return if (key.length < 8) MASK else MASK + key.takeLast(4)
}

/** Trims, drops a pasted `models/` prefix, and falls back to the default model when blank. */
fun normalizeModelName(input: String?): String {
    val name = Regex("^models/").replace((input ?: "").trim(), "")
    return name.ifEmpty { DEFAULT_GEMINI_MODEL }
}

enum class ApiKeySource {
    SETTINGS,
    ENV,
}

data class ResolvedApiKey(
    val key: String?,
    val source: ApiKeySource?,
)

/** Which Gemini key to use (D52): the one saved in Settings wins, else the `.env` key in dev. */
fun resolveApiKey(
    saved: String?,
    envKey: String?,
    isDev: Boolean,
): ResolvedApiKey {
    if (!saved.isNullOrEmpty()) return ResolvedApiKey(saved, ApiKeySource.SETTINGS)
    val fromEnv = if (isDev) cleanApiKey(envKey ?: "") else ""
    return if (fromEnv.isNotEmpty()) ResolvedApiKey(fromEnv, ApiKeySource.ENV) else ResolvedApiKey(null, null)
}
