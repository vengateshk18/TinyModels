package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.feature.chat.model.ChatLayoutPolicy
import kotlin.math.roundToInt

/**
 * Gives the chat list the full screen width on phones and a centered,
 * readable column on large tablets.
 */
@Composable
fun ChatContentWidth(
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val width = ChatLayoutPolicy.contentWidthDp(maxWidth.value.roundToInt())
        val contentModifier = if (width != null) {
            Modifier
                .width(width.dp)
                .fillMaxHeight()
                .align(Alignment.TopCenter)
        } else {
            Modifier.fillMaxSize()
        }
        content(contentModifier)
    }
}
