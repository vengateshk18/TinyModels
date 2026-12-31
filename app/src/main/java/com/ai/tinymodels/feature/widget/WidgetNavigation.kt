package com.ai.tinymodels.feature.widget

import com.ai.tinymodels.domain.daily.DailyGame
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ai.tinymodels.feature.chat.ChatListViewModel
import com.ai.tinymodels.feature.startup.appEntryIntent

internal sealed interface WidgetDestination {
    data object Models : WidgetDestination
    data object NewChat : WidgetDestination
    data class OpenChat(val id: String) : WidgetDestination
    data object Discover : WidgetDestination
    data object Challenge : WidgetDestination
    data object DailyChess : WidgetDestination
    data object DailyWord : WidgetDestination
}

internal object WidgetNavigation {
    private const val ACTION_PREFIX = "com.ai.tinymodels.action.widget."
    private const val OPEN_MODELS = "${ACTION_PREFIX}OPEN_MODELS"
    private const val NEW_CHAT = "${ACTION_PREFIX}NEW_CHAT"
    private const val OPEN_CHAT = "${ACTION_PREFIX}OPEN_CHAT"
    private const val OPEN_DISCOVER = "${ACTION_PREFIX}OPEN_DISCOVER"
    private const val OPEN_CHALLENGE = "${ACTION_PREFIX}OPEN_CHALLENGE"
    private const val OPEN_CHESS = "${ACTION_PREFIX}OPEN_CHESS"
    private const val OPEN_WORD = "${ACTION_PREFIX}OPEN_WORD"
    private const val CHAT_SCHEME = "tinymodels-widget-chat"
    private val chatIdFormat = Regex("[A-Za-z0-9_-]{1,128}")

    fun openModels(context: Context): Intent = launchIntent(context, OPEN_MODELS)

    fun newChat(context: Context): Intent = launchIntent(context, NEW_CHAT)

    fun openChat(context: Context, id: String): Intent = launchIntent(context, OPEN_CHAT).apply {
        // The chat ID distinguishes PendingIntents for different conversations.
        data = Uri.fromParts(CHAT_SCHEME, id, null)
    }

    fun openDiscover(context: Context): Intent = launchIntent(context, OPEN_DISCOVER)

    fun openChallenge(context: Context): Intent = launchIntent(context, OPEN_CHALLENGE)

    fun openDaily(context: Context, game: DailyGame): Intent = when (game) {
        DailyGame.CONNECT_FOUR -> openChallenge(context)
        DailyGame.CHESS -> launchIntent(context, OPEN_CHESS)
        DailyGame.WORD -> launchIntent(context, OPEN_WORD)
    }

    fun target(intent: Intent?): WidgetDestination? = target(
        action = intent?.action,
        chatId = intent?.data?.takeIf { it.scheme == CHAT_SCHEME && it.isOpaque }?.schemeSpecificPart
    )

    fun target(action: String?, chatId: String?): WidgetDestination? = when (action) {
        OPEN_MODELS -> WidgetDestination.Models
        NEW_CHAT -> WidgetDestination.NewChat
        OPEN_CHAT -> chatId
            ?.takeIf { it != ChatListViewModel.NEW_CHAT_SENTINEL && chatIdFormat.matches(it) }
            ?.let { WidgetDestination.OpenChat(it) }
        OPEN_DISCOVER -> WidgetDestination.Discover
        OPEN_CHALLENGE -> WidgetDestination.Challenge
        OPEN_CHESS -> WidgetDestination.DailyChess
        OPEN_WORD -> WidgetDestination.DailyWord
        else -> null
    }

    private fun launchIntent(context: Context, widgetAction: String): Intent =
        appEntryIntent(context).apply {
            action = widgetAction
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
}
