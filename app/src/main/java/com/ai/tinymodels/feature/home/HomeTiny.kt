package com.ai.tinymodels.feature.home

import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.domain.tiny.TinyLine
import com.ai.tinymodels.domain.usecase.model.DownloadStatus

/** How Tiny feels about the phone it lives in. A small phone makes it curious, never sad. */
internal val AiCapability.tinyMood: TinyMood
    get() = when (this) {
        AiCapability.LOW -> TinyMood.CURIOUS
        AiCapability.LIMITED, AiCapability.UNKNOWN -> TinyMood.IDLE
        AiCapability.GOOD -> TinyMood.HAPPY
        AiCapability.EXCELLENT -> TinyMood.CHEER
    }

/** Tiny beside the model that is offered or on its way. */
internal fun pickMood(image: Boolean, status: DownloadStatus): TinyMood = when (status) {
    DownloadStatus.IDLE -> if (image) TinyMood.PAINTING else TinyMood.HAPPY
    DownloadStatus.CHECKING_SIZE, DownloadStatus.WAITING_FOR_NETWORK, DownloadStatus.DOWNLOADING -> TinyMood.CURIOUS
    DownloadStatus.PAUSED -> TinyMood.SLEEPY
    DownloadStatus.FAILED -> TinyMood.CONFUSED
    DownloadStatus.COMPLETED -> TinyMood.CHEER
}

private const val MOVING_AT_ONCE = 2

/** The Tinys that move: the first ones that can be seen completely. The rest stand still and cost nothing. */
internal fun tinysOnStage(places: Map<String, ClosedFloatingPointRange<Float>>, visible: ClosedFloatingPointRange<Float>): Set<String> =
    places.filterValues { it.start >= visible.start && it.endInclusive <= visible.endInclusive }
        .entries.sortedBy { it.value.start }.take(MOVING_AT_ONCE).mapTo(mutableSetOf()) { it.key }

/** Knows where every Tiny on the screen is. */
@Stable
internal class TinyStage {
    private val places = mutableStateMapOf<String, ClosedFloatingPointRange<Float>>()
    private var visible by mutableStateOf(0f..Float.MAX_VALUE)
    val moving by derivedStateOf { tinysOnStage(places, visible) }

    fun place(id: String, at: LayoutCoordinates) { if (at.isAttached) places[id] = at.span() }
    fun window(at: LayoutCoordinates) { if (at.isAttached) visible = at.span() }

    private fun LayoutCoordinates.span() = positionInWindow().y.let { it..it + size.height }
}

internal val LocalTinyStage = staticCompositionLocalOf { TinyStage() }

/** Put this on the part of the screen that shows the cards. */
internal fun Modifier.tinyStage(stage: TinyStage): Modifier = onGloballyPositioned(stage::window)

/** A Tiny on Home: it moves only while it is one of the first in view. */
@Composable
internal fun StageTiny(id: String, mood: TinyMood, modifier: Modifier = Modifier, stance: TinyStance = TinyStance.STAND) {
    val stage = LocalTinyStage.current
    val moving by remember(stage, id) { derivedStateOf { id in stage.moving } }
    Tiny(mood, modifier.onGloballyPositioned { stage.place(id, it) }, stance = stance, moving = moving)
}

/** Lines about a hot phone or a low battery stay as long as they are true. */
internal fun changesByItself(line: TinyLine): Boolean = line != TinyLine.HOT && line != TinyLine.LOW_BATTERY

private val DOT_ANGLES = listOf(20f, 95f, 178f, 232f)

/** The dots on the ring around Tiny as directions from its middle, [turn] of a full round further on. */
internal fun orbitDots(turn: Float): List<Offset> = DOT_ANGLES.map { angle ->
    val at = (angle / 360 + turn) * 2 * PI.toFloat()
    Offset(cos(at), sin(at))
}

/** How far the ring leans, in degrees. */
internal fun orbitTilt(turn: Float): Float = 24f + 6 * sin(turn * 2 * PI.toFloat())
