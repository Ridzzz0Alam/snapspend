package com.snapspend.core.misc

/**
 * Message plus up to `maxFrames` Java frames (`Class.method:line`), or null when there's no error.
 * Approximates React Native's `stackElements` with the throwable's own stack trace.
 */
fun describeNativeError(
    e: Throwable?,
    maxFrames: Int = 3,
): String? {
    if (e == null) return null
    val message = e.message ?: e.toString()
    val cause = e.cause
    val frames =
        if (cause != null) {
            cause.stackTrace
                .take(maxFrames)
                .map { "${it.className}.${it.methodName}:${it.lineNumber}" }
        } else {
            emptyList()
        }
    return if (frames.isNotEmpty()) "$message\nat ${frames.joinToString("\nat ")}" else message
}
