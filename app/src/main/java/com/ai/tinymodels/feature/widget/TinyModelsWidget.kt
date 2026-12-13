package com.ai.tinymodels.feature.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ai.tinymodels.MainActivity
import com.ai.tinymodels.R
import kotlinx.coroutines.CancellationException

class TinyModelsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val lock = WidgetStateLoader.appLockEnabled(context)
        val state = loadQuickChatState(context)
        provideContent {
            val locked by lock.collectAsState()
            // A widget update does not restart an active Glance session. Observe
            // the lock directly so an existing RemoteViews preview is also redacted.
            val visible = if (locked && state.displayState == WidgetDisplayState.CONTINUE) {
                WidgetStateResolver.resolve(
                    state.downloadedModelCount, state.lastChatTitle, state.lastChatId,
                    appLockEnabled = true
                )
            } else {
                state
            }
            GlanceTheme { QuickChatWidgetContent(context, visible) }
        }
    }
}

private suspend fun loadQuickChatState(context: Context): WidgetUiState = try {
    WidgetStateLoader.load(context)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    WidgetUiState(WidgetDisplayState.UNAVAILABLE)
}

private data class QuickChatContent(val title: String, val subtitle: String, val actionLabel: String, val intent: Intent)

private fun WidgetUiState.quickChatContent(context: Context, narrow: Boolean): QuickChatContent {
    fun text(id: Int) = context.getString(id)
    val models = context.resources.getQuantityString(R.plurals.widget_models_ready, downloadedModelCount, downloadedModelCount)
    return when (displayState) {
        WidgetDisplayState.GET_STARTED -> QuickChatContent(
            text(if (narrow) R.string.widget_cta_browse_models else R.string.widget_get_started_title),
            text(R.string.widget_get_started_subtitle), text(R.string.widget_cta_browse_models), WidgetNavigation.openModels(context)
        )
        WidgetDisplayState.READY -> QuickChatContent(
            text(R.string.chat_new_chat), models, text(R.string.widget_cta_start_chat), WidgetNavigation.newChat(context)
        )
        WidgetDisplayState.CONTINUE -> QuickChatContent(
            lastChatTitle ?: text(R.string.widget_continue_title),
            if (narrow) text(R.string.widget_continue_title) else "${text(R.string.widget_continue_title)} · $models",
            text(R.string.widget_cta_continue_chat),
            lastChatId?.let { WidgetNavigation.openChat(context, it) } ?: WidgetNavigation.newChat(context)
        )
        WidgetDisplayState.UNAVAILABLE -> QuickChatContent(
            text(R.string.widget_quick_chat_label), text(R.string.widget_chat_unavailable), text(R.string.common_open),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}

@Composable
private fun QuickChatWidgetContent(context: Context, state: WidgetUiState) {
    val layout = currentWidgetLayout()
    val colors = GlanceTheme.colors
    val content = state.quickChatContent(context, layout.narrow)
    WidgetCard(layout, actionStartActivity(content.intent)) {
        Box(
            modifier = GlanceModifier.size(if (layout.short) 32.dp else 40.dp)
                .cornerRadius(12.dp).background(colors.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            WidgetSymbol(R.drawable.widget_icon_chat, colors.onSecondaryContainer)
        }
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            if (layout.heightDp >= 104f && state.displayState != WidgetDisplayState.UNAVAILABLE) {
                Text(context.getString(R.string.widget_quick_chat_label),
                    style = TextStyle(color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 11.sp), maxLines = 1)
                Spacer(GlanceModifier.height(3.dp))
            }
            Text(content.title,
                style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp),
                maxLines = if (layout.short) 1 else 2)
            Spacer(GlanceModifier.height(2.dp))
            Text(content.subtitle,
                style = TextStyle(color = colors.onSurfaceVariant, fontSize = 11.sp), maxLines = if (layout.short) 1 else 2)
        }
        Spacer(GlanceModifier.width(6.dp))
        WidgetAction(content.actionLabel, showLabel = layout.quickActionLabel)
    }
}
