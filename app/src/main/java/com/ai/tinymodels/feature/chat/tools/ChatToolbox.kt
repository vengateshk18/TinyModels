package com.ai.tinymodels.feature.chat.tools

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.calculator.CalculatorTool
import com.ai.tinymodels.core.inference.tools.device.AndroidDeviceSnapshotReader
import com.ai.tinymodels.core.inference.tools.device.DeviceSnapshotTool
import com.ai.tinymodels.data.skills.SkillRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The on-device tools a chat can turn on, plus the skill library. Web search lives with the chat. */
@Singleton
class ChatToolbox @Inject constructor(
    val skills: SkillRepository,
    deviceReader: AndroidDeviceSnapshotReader,
) {
    val catalog: List<ChatTool> = listOf(
        CalculatorTool(),
        DeviceSnapshotTool { withContext(Dispatchers.IO) { deviceReader.read() } },
    )

    companion object {
        val CATALOG_NAMES: Set<String> = setOf(CalculatorTool.NAME, DeviceSnapshotTool.NAME)
    }
}
