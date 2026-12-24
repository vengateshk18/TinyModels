package com.ai.tinymodels.feature.tiny

import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.feature.chat.model.BubbleStatus
import com.ai.tinymodels.feature.chat.voice.VoiceVisualState
import com.ai.tinymodels.feature.daily.ChallengeMessage
import com.ai.tinymodels.feature.imagegen.StudioPhase
import com.ai.tinymodels.feature.onboarding.OnboardingArt

// Tiny only ever acts out what really happens. All the places decide it here, so it stays one character.

/** Null where a plain icon stays, because the reply is over. */
internal val BubbleStatus.tinyMood: TinyMood?
    get() = when (this) {
        BubbleStatus.PREPARING -> TinyMood.LISTENING
        BubbleStatus.THINKING -> TinyMood.THINKING
        BubbleStatus.BROWSING -> TinyMood.CURIOUS
        BubbleStatus.RESPONDING -> TinyMood.TALKING
        BubbleStatus.NO_ANSWER -> TinyMood.CONFUSED
        BubbleStatus.DETAILS, BubbleStatus.INTERRUPTED -> null
    }

internal val VoiceVisualState.tinyMood: TinyMood
    get() = when (this) {
        VoiceVisualState.NOT_READY -> TinyMood.SLEEPY
        VoiceVisualState.IDLE -> TinyMood.IDLE
        VoiceVisualState.LISTENING -> TinyMood.LISTENING
        VoiceVisualState.THINKING -> TinyMood.THINKING
        VoiceVisualState.SPEAKING -> TinyMood.TALKING
    }

/** Never gloating and never sad: after a loss Tiny is simply ready for the next round. */
internal val GameOutcome.tinyMood: TinyMood
    get() = when (this) {
        GameOutcome.WIN -> TinyMood.CHEER
        GameOutcome.LOSS -> TinyMood.CURIOUS
        GameOutcome.DRAW, GameOutcome.IN_PROGRESS -> TinyMood.HAPPY
    }

internal val XoResult.tinyMood: TinyMood
    get() = when (this) {
        XoResult.HUMAN_WIN -> TinyMood.CHEER
        XoResult.MODEL_WIN -> TinyMood.CURIOUS
        XoResult.DRAW -> TinyMood.HAPPY
        XoResult.IN_PROGRESS -> TinyMood.IDLE
    }

internal val ChallengeMessage?.tinyMood: TinyMood
    get() = when (this) {
        ChallengeMessage.TRY_AGAIN -> TinyMood.CONFUSED
        ChallengeMessage.GOOD_MOVE -> TinyMood.HAPPY
        else -> TinyMood.CURIOUS
    }

internal val StudioPhase.tinyMood: TinyMood
    get() = when (this) {
        StudioPhase.LOADING -> TinyMood.SLEEPY
        StudioPhase.GENERATING -> TinyMood.PAINTING
        StudioPhase.CHECKING, StudioPhase.CANCELLING -> TinyMood.CURIOUS
        StudioPhase.SAVING -> TinyMood.HAPPY
    }

internal val OnboardingArt.tinyMood: TinyMood
    get() = when (this) {
        OnboardingArt.PRIVACY -> TinyMood.LOVE
        OnboardingArt.DOWNLOAD -> TinyMood.READING
        OnboardingArt.CHAT -> TinyMood.TALKING
        OnboardingArt.PERSONALIZE -> TinyMood.PAINTING
        OnboardingArt.READY -> TinyMood.CHEER
    }
