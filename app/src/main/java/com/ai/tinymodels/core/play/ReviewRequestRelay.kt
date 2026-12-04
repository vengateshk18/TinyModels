package com.ai.tinymodels.core.play

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Carries "ask for a review now" from the ViewModel to whichever screen is
 * showing. A plain shared flow drops an emission when nothing is collecting
 * (voice mode, rotation, the reply finishing as the screen changes), so the
 * request would silently vanish. A conflated channel keeps one pending request
 * until a screen collects it, and collapses repeats into a single prompt.
 */
class ReviewRequestRelay {
    private val channel = Channel<Unit>(Channel.CONFLATED)

    fun request() {
        channel.trySend(Unit)
    }

    val requests: Flow<Unit> = channel.receiveAsFlow()
}
