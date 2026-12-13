package com.ai.tinymodels.feature.applock

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class AppLockManager @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private val security by lazy {
        AppLockSecurity(
            root = context.noBackupFilesDir,
            key = ::loadKey,
            deleteKey = { keyStore().deleteEntry(ALIAS) },
            clock = {
                val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
                check(boot >= 0)
                LockClock(boot, SystemClock.elapsedRealtime())
            }
        )
    }

    // Only check the lock marker synchronously. Never show protected content first
    // while asynchronously loading settings, even when the marker is unreadable.
    private val _enabled = MutableStateFlow(readEnabled())
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    suspend fun enable(pin: String, hint: String?): Boolean =
        serialized(false) { enable(pin, hint) }

    suspend fun verify(pin: String): AppLockResult =
        serialized(AppLockResult.Unavailable) { verify(pin) }

    suspend fun disable(pin: String): AppLockResult =
        serialized(AppLockResult.Unavailable) { disable(pin) }

    suspend fun status(): AppLockStatus =
        serialized(AppLockStatus(0, 0, false)) { status() }

    suspend fun revealHint(): String? = serialized(null) { revealHint() }

    private fun readEnabled(): Boolean = try { security.enabled } catch (_: Exception) { true }

    private suspend fun <T> serialized(fallback: T, action: AppLockSecurity.() -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    security.action()
                } catch (_: Exception) {
                    fallback
                } finally {
                    _enabled.value = readEnabled()
                }
            }
        }

    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun loadKey(create: Boolean): SecretKey {
        // Never replace a missing/invalidated key while an active record exists.
        if (!create) return checkNotNull(keyStore().getKey(ALIAS, null) as? SecretKey)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "com.ai.tinymodels.app_lock.v1"
    }
}
