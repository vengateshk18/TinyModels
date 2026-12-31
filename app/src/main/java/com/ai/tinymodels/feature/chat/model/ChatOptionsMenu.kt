package com.ai.tinymodels.feature.chat.model

import androidx.annotation.StringRes
import com.ai.tinymodels.R

/**
 * Contents of the "+" menu in the chat input bar.
 *
 * Pure model (no Compose) so the menu's structure and the web-search switch
 * state are pinned by unit tests; `ChatInputBar` only renders it.
 */
sealed interface PlusMenuItem {
    /** Switched on or attached: the row and the + button show a dot. */
    val active: Boolean get() = false

    /** Camera capture entry. Disabled with reason text when model lacks vision. */
    data class TakePhoto(
        val enabled: Boolean,
        @StringRes val disabledReasonRes: Int? = null
    ) : PlusMenuItem

    /** Photo-attach entry. Disabled with reason text when model lacks vision. */
    data class AttachPhoto(
        val enabled: Boolean,
        /**
         * Resource id of the human-readable reason shown when disabled
         * (e.g. "This model can't read photos..."). Null = enabled or just busy.
         */
        @StringRes val disabledReasonRes: Int? = null,
        val attached: Boolean = false
    ) : PlusMenuItem {
        override val active get() = attached
    }

    /** Files to ask about; [count] is how many are waiting to be sent or used by this chat. */
    data class Documents(val count: Int) : PlusMenuItem {
        override val active get() = count > 0
    }

    /**
     * Web-search toggle entry, rendered with a [androidx.compose.material3.Switch].
     * [checked] is the tool's EFFECTIVE state: the global availability gate
     * AND the per-chat opt-in must both hold for the tool to run.
     */
    data class WebSearch(val checked: Boolean, val enabled: Boolean) : PlusMenuItem {
        override val active get() = checked
    }

    /** Opens the Tools & skills screen; [activeCount] is how many tools and skills this chat sends. */
    data class Tools(val activeCount: Int) : PlusMenuItem {
        override val active get() = activeCount > 0
    }

    /** The language of every reply; empty follows the question. */
    data class ReplyLanguage(val tag: String) : PlusMenuItem {
        override val active get() = tag.isNotEmpty()
    }

    /** Goes back from this chat's own picture to the background of all chats. */
    data object AppBackground : PlusMenuItem

    /** Leaves the chat for Image Studio, so it comes last. */
    data object CreateImage : PlusMenuItem
}

/**
 * Builds the "+" menu in fixed order: what goes with the question first, leaving the chat last.
 *
 * @param webSearchAvailable global availability gate (Settings switch).
 * @param webSearchEnabled per-chat opt-in.
 * @param canAttachPhoto whether a photo can be picked right now.
 * @param supportsVision whether the loaded model has a vision encoder.
 *   Text-only models show a disabled photo entry with explanatory text.
 */
fun buildPlusMenuItems(
    webSearchAvailable: Boolean,
    webSearchEnabled: Boolean,
    canAttachPhoto: Boolean,
    supportsVision: Boolean,
    activeTools: Int = 0,
    /** Null where a chat has no documents. */
    documentCount: Int? = null,
    photoAttached: Boolean = false,
    /** Null where the language can't be chosen. */
    replyLanguage: String? = null,
    ownBackground: Boolean = false,
    canCreateImage: Boolean = false
): List<PlusMenuItem> = listOfNotNull(
    PlusMenuItem.TakePhoto(
        enabled = supportsVision && canAttachPhoto,
        disabledReasonRes = if (supportsVision) null
        else R.string.chat_attach_photo_unavailable
    ),
    PlusMenuItem.AttachPhoto(
        enabled = supportsVision && canAttachPhoto,
        disabledReasonRes = if (supportsVision) null
        else R.string.chat_attach_photo_unavailable,
        attached = photoAttached
    ),
    documentCount?.let(PlusMenuItem::Documents),
    PlusMenuItem.WebSearch(
        checked = webSearchAvailable && webSearchEnabled,
        enabled = webSearchAvailable
    ),
    PlusMenuItem.Tools(activeCount = activeTools),
    replyLanguage?.let(PlusMenuItem::ReplyLanguage),
    PlusMenuItem.AppBackground.takeIf { ownBackground },
    PlusMenuItem.CreateImage.takeIf { canCreateImage }
)
