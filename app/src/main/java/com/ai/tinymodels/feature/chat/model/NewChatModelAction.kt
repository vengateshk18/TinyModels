package com.ai.tinymodels.feature.chat.model

internal enum class NewChatModelAction { KEEP_CURRENT, LOAD_PREFERRED, AUTO_LOAD }

internal fun newChatModelAction(
    preferredModelId: String?,
    loadedModelId: String?,
    autoLoad: Boolean,
    preferredFileName: String? = null
): NewChatModelAction = when {
    preferredModelId != null && (preferredFileName != null || preferredModelId != loadedModelId) ->
        NewChatModelAction.LOAD_PREFERRED
    loadedModelId != null || !autoLoad -> NewChatModelAction.KEEP_CURRENT
    else -> NewChatModelAction.AUTO_LOAD
}
