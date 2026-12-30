package com.ai.tinymodels.data.repository

import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.SavedReplyRow
import com.ai.tinymodels.domain.model.SavedReply
import io.mockk.every
import io.mockk.mockk
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedRepliesTest {
    @Test fun activityIsOpenedWithTheKeyOfItsOwnChatAndADamagedOneIsLeftOut() = runBlocking {
        val cipher = ChatActivityCipher { SecretKeySpec(ByteArray(32) { it.toByte() }, "AES") }
        val dao = mockk<ChatDao> {
            every { observeSavedReplies() } returns flowOf(listOf(
                SavedReplyRow("a", "m", 5, 40, cipher.seal("a", "steps")),
                SavedReplyRow("b", "m", 6, 10, "damaged"),
                SavedReplyRow("c", "n", 7, 0, null)
            ))
        }
        val dispatchers = mockk<DispatcherProvider> { every { io } returns Dispatchers.Unconfined }
        val replies = ChatRepositoryImpl(dao, dispatchers, cipher, mockk()).observeSavedReplies().first()
        assertEquals(listOf(SavedReply("m", 5, 40, "steps"), SavedReply("m", 6, 10, null), SavedReply("n", 7, 0, null)), replies)
    }
}
