package com.ai.tinymodels.feature.chat.tools

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.inference.skills.Skill
import com.ai.tinymodels.core.inference.skills.SkillParseResult
import com.ai.tinymodels.core.inference.skills.SkillProblem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Imports and deletes skills for the Tools & skills screen. Per-chat choices stay with the chat. */
@HiltViewModel
class ChatToolsViewModel @Inject constructor(
    private val toolbox: ChatToolbox,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    sealed interface Notice {
        data class Imported(val skill: Skill) : Notice
        data class Failed(val problem: SkillProblem, val tokens: Int?) : Notice
    }

    private val notices = Channel<Notice>(Channel.BUFFERED)
    val events: Flow<Notice> = notices.receiveAsFlow()

    fun import(uri: Uri) {
        viewModelScope.launch {
            val result = toolbox.skills.import { context.contentResolver.openInputStream(uri) }
            notices.send(
                when (result) {
                    is SkillParseResult.Ok -> Notice.Imported(result.skill)
                    is SkillParseResult.Problem -> Notice.Failed(result.reason, result.tokens)
                }
            )
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { toolbox.skills.delete(id) }
    }
}
