package com.ai.tinymodels.feature.chat.voice

import androidx.annotation.StringRes
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.HeaderPhase
import com.ai.tinymodels.feature.chat.model.headerPhase

internal data class VoiceSearchControl(val checked: Boolean, val enabled: Boolean)

internal fun voiceSearchControl(global: Boolean, chatOptIn: Boolean, busy: Boolean) =
    VoiceSearchControl(checked = global && chatOptIn, enabled = global && !busy)

@StringRes
internal fun voiceReplyLabel(state: ChatUiState, searching: Boolean): Int? =
    when (headerPhase(state, searching)) {
        HeaderPhase.QUEUED -> R.string.chat_server_queued
        HeaderPhase.PREPARING -> R.string.chat_activity_preparing
        HeaderPhase.SEARCHING -> R.string.insights_searching
        HeaderPhase.BROWSING -> R.string.chat_activity_opening
        HeaderPhase.THINKING -> R.string.chat_thinking_label
        HeaderPhase.WRITING -> R.string.chat_activity_responding
        HeaderPhase.COMPACTING -> R.string.chat_room_compacting
        else -> null
    }
