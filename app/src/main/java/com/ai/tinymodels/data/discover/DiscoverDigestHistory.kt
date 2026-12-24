package com.ai.tinymodels.data.discover

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.domain.daily.ReminderPace
import com.ai.tinymodels.feature.discover.DigestPrompt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.digestStore by preferencesDataStore(name = "discover_digest")

@Singleton
class DiscoverDigestHistory @Inject constructor(@ApplicationContext private val context: Context) {
    private companion object {
        val LAST_SENT = stringPreferencesKey("last_sent")
        val SEEN = stringPreferencesKey("seen")
        val UNREAD = booleanPreferencesKey("unread")
        val PACE = stringPreferencesKey("pace")
        val PROMPT = stringPreferencesKey("prompt")
        const val MAX_SEEN = 256
    }

    val unread = context.digestStore.data.map { it[UNREAD] == true }
    /** Whether to offer the digest inside Discover. */
    val prompt = context.digestStore.data.map { prefs ->
        DigestPrompt.entries.firstOrNull { it.name == prefs[PROMPT] } ?: DigestPrompt.NOT_YET
    }
    private val deliveryMutex = Mutex()

    internal suspend fun seenUnlessSent(today: LocalDate): Set<String>? {
        val prefs = context.digestStore.data.first()
        return if (prefs[LAST_SENT] == today.toString() || !ReminderPace.decode(prefs[PACE]).allows(today)) null
        else prefs[SEEN]?.lineSequence()?.toSet().orEmpty()
    }

    internal suspend fun deliver(
        today: LocalDate,
        items: List<DiscoverDigestItem>,
        post: suspend () -> Boolean
    ) = deliveryMutex.withLock {
        if (!post()) return@withLock
        withContext(NonCancellable) {
            context.digestStore.edit { prefs ->
                val history = prefs[SEEN]?.lineSequence().orEmpty()
                prefs[SEEN] = (items.asSequence().map(DiscoverDigestItem::key) + history)
                    .distinct().take(MAX_SEEN).joinToString("\n")
                prefs[LAST_SENT] = today.toString()
                prefs[PACE] = ReminderPace.decode(prefs[PACE]).sent(today).encode()
                prefs[UNREAD] = true
            }
        }
    }

    internal suspend fun dismissNotification() = deliveryMutex.withLock {
        DiscoverDigestNotifier.channel.dismiss(context)
        markRead()
    }

    internal suspend fun clearHistory() {
        deliveryMutex.withLock {
            DiscoverDigestNotifier.channel.dismiss(context)
            context.digestStore.edit { it.clear() }
        }
    }

    suspend fun entryOpened() {
        context.digestStore.edit { if (it[PROMPT] == null) it[PROMPT] = DigestPrompt.READY.name }
    }

    suspend fun answerPrompt() {
        context.digestStore.edit { it[PROMPT] = DigestPrompt.ANSWERED.name }
    }

    /** Opening the notification or Discover both show the digest is wanted. */
    suspend fun markRead() {
        context.digestStore.edit { prefs ->
            prefs.remove(UNREAD)
            prefs[PACE]?.let { prefs[PACE] = ReminderPace.decode(it).opened().encode() }
        }
    }
}
