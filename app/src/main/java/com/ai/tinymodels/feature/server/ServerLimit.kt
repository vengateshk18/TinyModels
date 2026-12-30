package com.ai.tinymodels.feature.server

/** How long sharing may last, in minutes. Null means until somebody stops it. */
internal object ServerLimit {
    private const val SHORTEST = 5
    const val LONGEST = 24 * 60
    val CHOICES: List<Int?> = listOf(null, 30, 60, 3 * 60, 8 * 60)

    fun clean(minutes: Int?): Int? = minutes?.coerceIn(SHORTEST, LONGEST)
}

/** Times are of the clock that keeps running while the phone sleeps. */
internal data class ServerClock(val startedAt: Long, val minutes: Int?, private val limitFrom: Long = startedAt) {
    val endsAt: Long? get() = minutes?.let { limitFrom + it * 60_000L }

    fun over(now: Long): Boolean = endsAt?.let { now >= it } == true
    fun left(now: Long): Long? = endsAt?.let { (it - now).coerceAtLeast(0) }

    /** What is left of the limit, from 1 down to 0. */
    fun part(now: Long): Float? = minutes?.let { (left(now) ?: 0) / (it * 60_000f) }?.coerceIn(0f, 1f)
    fun ranFor(now: Long): Long = (now - startedAt).coerceAtLeast(0)

    /** A new limit counts from the moment it is chosen. */
    fun changed(now: Long, minutes: Int?): ServerClock = copy(minutes = minutes, limitFrom = now)
}
