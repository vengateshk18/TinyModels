package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty

/** Original, locally bundled Lottie shapes. No network asset or loop on the chat screen. */
@Composable
internal fun ChatToolbarMotionIcon(icon: ChatToolbarIcon, color: Color) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(icon.raw))
    if (composition == null) {
        // Keep the action understandable while the asset is loading, or if it fails.
        StaticChatToolbarIcon(icon, color)
        return
    }
    val progress = animateLottieCompositionAsState(composition, iterations = 1)
    val properties = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(
            property = LottieProperty.STROKE_COLOR,
            value = color.toArgb(),
            keyPath = arrayOf("**")
        )
    )
    LottieAnimation(
        composition = composition,
        progress = { progress.progress },
        dynamicProperties = properties,
        modifier = Modifier.size(24.dp)
    )
}
