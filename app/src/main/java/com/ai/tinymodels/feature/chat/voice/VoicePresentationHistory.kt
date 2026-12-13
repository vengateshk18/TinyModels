package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage

/** The model sees the whole chat; captions and playback see only this voice visit. */
internal fun voicePresentationMessages(
    messages: List<UiChatMessage>,
    sharedRoom: Boolean,
    hasVoiceTurn: Boolean,
    roomHistoryBoundaryId: String?
): List<UiChatMessage> {
    if (!sharedRoom) return messages
    if (!hasVoiceTurn) return emptyList()
    if (roomHistoryBoundaryId == null) return messages
    val lastRoomMessage = messages.indexOfLast { it.id == roomHistoryBoundaryId }
    return if (lastRoomMessage < 0) emptyList() else messages.subList(lastRoomMessage + 1, messages.size)
}
