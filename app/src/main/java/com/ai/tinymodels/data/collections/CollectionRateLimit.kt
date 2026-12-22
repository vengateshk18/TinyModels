package com.ai.tinymodels.data.collections

import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import kotlinx.coroutines.currentCoroutineContext
import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One backoff for concurrent Hub collection requests; retries are deliberately bounded. */
internal class CollectionRateLimit(
    private val clock: Clock = Clock.systemUTC(),
    private val monotonicMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private data class Cooldown(val deadline: Long, val response: HttpException)

    private val mutex = Mutex()
    private var cooldown: Cooldown? = null
    private val seconds = MutableStateFlow<Int?>(null)
    val pauseSeconds = seconds.asStateFlow()

    suspend fun <T> request(fetch: suspend () -> T): T {
        val budget = currentCoroutineContext()[CollectionPrefillBudget]
        suspend fun attempt(): T {
            budget?.claimRequest()
            return fetch()
        }
        awaitCooldown()
        return try {
            attempt()
        } catch (http: HttpException) {
            if (http.code != 429) throw http
            register(http)
            awaitCooldown()
            try {
                attempt()
            } catch (retry: HttpException) {
                if (retry.code == 429) register(retry)
                throw retry
            }
        }
    }

    private suspend fun register(http: HttpException) {
        val now = monotonicMs()
        val delayMillis = waitSeconds(http.retryAfter).coerceAtMost(Long.MAX_VALUE / 1_000) * 1_000
        val deadline = if (now > Long.MAX_VALUE - delayMillis) Long.MAX_VALUE else now + delayMillis
        mutex.withLock {
            if (deadline > (cooldown?.deadline ?: Long.MIN_VALUE)) {
                cooldown = Cooldown(deadline, http)
                seconds.value = when {
                    delayMillis > MAX_AUTO_WAIT_SECONDS * 1_000 -> null
                    else -> ((delayMillis + 999) / 1_000).toInt()
                }
            }
        }
    }

    private suspend fun awaitCooldown() {
        while (true) {
            val captured = mutex.withLock { cooldown } ?: return
            val wait = if (captured.deadline < monotonicMs()) 0L else {
                // Saturate rather than wrapping if an enormous Retry-After was returned.
                val now = monotonicMs()
                try {
                    Math.subtractExact(captured.deadline, now).coerceAtLeast(0)
                } catch (_: ArithmeticException) { Long.MAX_VALUE }
            }
            // A long server pause isn't a spinner. Keep the gate closed and surface
            // the standard retryable 429 error instead of silently polling sooner.
            if (wait > MAX_AUTO_WAIT_SECONDS * 1_000) throw captured.response
            delay(wait)
            mutex.withLock {
                if (cooldown === captured) {
                    cooldown = null
                    seconds.value = null
                    return
                }
            }
            // A concurrent response may have extended the shared deadline.
        }
    }

    private fun waitSeconds(header: String?): Long {
        val value = header?.trim() ?: return DEFAULT_SECONDS
        return value.toLongOrNull()?.coerceAtLeast(1)
            ?: runCatching {
                val until = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
                val duration = Duration.between(clock.instant(), until)
                (duration.seconds + if (duration.nano > 0) 1 else 0).coerceAtLeast(1)
            }.getOrDefault(DEFAULT_SECONDS)
    }

    companion object {
        val Shared = CollectionRateLimit()
        const val MAX_AUTO_WAIT_SECONDS = 60L
        const val DEFAULT_SECONDS = 10L
    }
}
