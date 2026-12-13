package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState

@Preview(widthDp = 390)
@Composable
private fun VoiceComposerPortraitPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        ComposerExamples()
    }
}

@Preview(widthDp = 720, heightDp = 224)
@Composable
private fun VoiceComposerLandscapePreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
        ComposerExamples()
    }
}

@Preview(widthDp = 320, locale = "de", fontScale = 1.5f)
@Composable
private fun VoiceComposerAccessiblePreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        ComposerExamples()
    }
}

@Composable
private fun ComposerExamples() {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Column {
            for (index in 0..2) {
                val sample = if (index == 2) "What should I read next?" else ""
                ChatInputBar(
                    generation = GenerationState.IDLE, canSend = true,
                    onSend = { _, _ -> }, onStop = {},
                    model = ModelChipState.Ready("google/gemma", "GPU", "Gemma-4-E2B-it.litertlm"),
                    onChooseModel = {}, onOpenVoiceMode = {}, onStartDictation = {}, onFinishDictation = {},
                    isListening = index == 1, webSearchEnabled = index == 2,
                    voiceSpectrum = listOf(
                        .12f, .25f, .43f, .28f, .69f, .92f, .66f, .3f, .5f, .26f, .64f, .43f,
                        .85f, .65f, .23f, .49f, .17f, .23f, .44f, .29f, .16f, .24f, .08f, .1f
                    ),
                    draft = remember { mutableStateOf(TextFieldValue(sample)) }
                )
            }
        }
    }
}
