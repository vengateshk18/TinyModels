package com.ai.tinymodels.feature.server

import java.nio.charset.StandardCharsets

/** Deliberately conservative preflight; exact tokenization stays with the native model. */
internal fun serverPromptFits(messages: List<String>, context: Int, output: Int): Boolean =
    64L + messages.sumOf { 16L + it.toByteArray(StandardCharsets.UTF_8).size } <= context.toLong() - output

internal fun serverOutputLimit(requested: Int?, context: Int): Int =
    (requested ?: 512).coerceIn(1, minOf(1024, (context / 4).coerceAtLeast(1)))

/** Refuse a setting the engine would ignore, rather than answer as if it had been used. */
internal fun serverSamplerAllowed(acceptsSampler: Boolean, temperature: Float?, topP: Float?): Boolean =
    acceptsSampler || (temperature == null && topP == null)

/** The atomically streamed answer is append-only; never repeat or splice rewrites. */
internal fun serverDelta(emitted: String, snapshot: String): String =
    if (snapshot.startsWith(emitted)) snapshot.substring(emitted.length) else ""

internal fun serverKey(random: java.security.SecureRandom = java.security.SecureRandom()): String =
    java.util.Base64.getUrlEncoder().withoutPadding()
        .encodeToString(ByteArray(32).also(random::nextBytes))
