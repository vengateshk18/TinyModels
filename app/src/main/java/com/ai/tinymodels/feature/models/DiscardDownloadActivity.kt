package com.ai.tinymodels.feature.models

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkManager
import androidx.work.await
import androidx.compose.ui.res.stringResource
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DownloadNotifier
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.theme.resolveColorScheme
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import com.ai.tinymodels.feature.applock.AppLockManager
import com.ai.tinymodels.feature.applock.AppUnlockScreen
import com.ai.tinymodels.feature.startup.AppEntryViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject

/**
 * Confirmation shown when the user taps **Cancel** on a download notification.
 *
 * The Cancel action is launched straight from the shade, before any code in
 * the app can run — a notification cannot host a dialog. This transparent,
 * windowless activity is the bridge: it confirms, then discards. Nothing —
 * not a byte — is thrown away until the user says so.
 */
@AndroidEntryPoint
class DiscardDownloadActivity : ComponentActivity() {

    @Inject lateinit var downloadModel: DownloadModelUseCase
    @Inject lateinit var modelRepository: ModelRepository
    @Inject lateinit var appLockManager: AppLockManager
    @Inject lateinit var settingsRepository: SettingsRepository

    private val entry by viewModels<AppEntryViewModel>()

    override fun onStop() {
        entry.session = entry.session.stopped(isChangingConfigurations, SystemClock.elapsedRealtime())
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val workId = intent.getStringExtra(DownloadNotifier.EXTRA_WORK_ID)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val modelId = intent.getStringExtra(DownloadNotifier.EXTRA_MODEL_ID)
        val fileName = intent.getStringExtra(DownloadNotifier.EXTRA_FILE_NAME)

        // Nothing to act on — never leave a stale window up.
        if (workId == null && modelId == null) {
            finish()
            return
        }

        val initiallyLocked = appLockManager.enabled.value
        protectWindow(initiallyLocked)
        val initialSettings = runBlocking { settingsRepository.getSettings() }
        if (initiallyLocked) {
            val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = initialSettings.themeMode.isDark(systemDark)
            val scheme = resolveColorScheme(this, dark, initialSettings.useDynamicColor, initialSettings.appTheme)
            applyLockSystemBars(dark, scheme.surfaceContainer.toArgb())
        }
        setContent {
            val lockEnabled by appLockManager.enabled.collectAsStateWithLifecycle()
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = initialSettings)
            val session = entry.session
            val dark = settings.themeMode.isDark(isSystemInDarkTheme())
            SideEffect { protectWindow(lockEnabled) }
            TinyModelsTheme(
                themeMode = settings.themeMode,
                appTheme = settings.appTheme,
                dynamicColor = settings.useDynamicColor,
                fontChoice = settings.fontChoice,
                fontScale = settings.fontScale
            ) {
                val navColor = MaterialTheme.colorScheme.surfaceContainer.toArgb()
                LaunchedEffect(lockEnabled, dark, navColor) {
                    if (lockEnabled) applyLockSystemBars(dark, navColor)
                }
                if (!session.canShowContent(lockEnabled)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        key(session.generation) {
                            AppUnlockScreen(
                                manager = appLockManager,
                                onUnlocked = { entry.session = entry.session.unlocked(session.generation) }
                            )
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AlertDialog(
                            onDismissRequest = { finish() },
                            icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
                            title = { Text(stringResource(R.string.model_details_discard_title)) },
                            text = {
                                Text(
                                    buildString {
                                        fileName?.let { append(it.substringAfterLast("/")) }
                                            ?: append(modelId)
                                        append("\n\n")
                                        append(stringResource(R.string.model_details_discard_body_notification))
                                    }
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { discard(workId, modelId, fileName) }) {
                                    Text(
                                        stringResource(R.string.model_details_discard),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { finish() }) { Text(stringResource(R.string.model_details_keep)) }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    private fun applyLockSystemBars(dark: Boolean, navColor: Int) {
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { dark },
            navigationBarStyle = if (dark) SystemBarStyle.dark(navColor) else SystemBarStyle.light(navColor, navColor)
        )
    }

    private fun protectWindow(lockEnabled: Boolean) {
        if (lockEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(lockEnabled)
    }

    private fun discard(workId: UUID?, modelId: String?, fileName: String?) {
        if (!entry.session.canShowContent(appLockManager.enabled.value)) return
        lifecycleScope.launch(Dispatchers.IO) {
            // Cancel first and wait for the worker to settle — its unwind
            // writes PAUSED, and we then overwrite it with NOT_DOWNLOADED.
            if (workId != null) {
                withTimeoutOrNull(5_000) {
                    WorkManager.getInstance(applicationContext)
                        .cancelWorkById(workId)
                        .await()
                }
                DownloadNotifier.cancelProgress(applicationContext, workId)
            }

            if (modelId != null) {
                if (fileName != null) {
                    downloadModel.discardPartial(modelId, fileName)
                    modelRepository.updateFileStatus(
                        modelId, fileName, FileDownloadStatus.NOT_DOWNLOADED
                    )
                } else {
                    // Whole-model job: drop every partial, reset the rows.
                    DownloadPaths.modelDirectory(filesDir, modelId)
                        .walkTopDown()
                        .filter { it.name.endsWith(".part") }
                        .forEach { it.delete() }
                    modelRepository.observeModelFiles(modelId).first()
                        .filter { it.status == FileDownloadStatus.PAUSED || it.status == FileDownloadStatus.DOWNLOADING }
                        .forEach { file ->
                            modelRepository.updateFileStatus(
                                modelId, file.fileName, FileDownloadStatus.NOT_DOWNLOADED
                            )
                        }
                }
            }

            finish()
        }
    }
}
