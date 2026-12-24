package com.ai.tinymodels.feature.settings

import androidx.compose.material.icons.filled.SmartToy
import com.ai.tinymodels.feature.chat.voice.voiceName
import com.ai.tinymodels.feature.chat.voice.VoicePickerSheet
import androidx.compose.material.icons.filled.RecordVoiceOver
import com.ai.tinymodels.feature.chat.components.replyLanguageName
import com.ai.tinymodels.feature.chat.components.ReplyLanguageSheet
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Description
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.wallpaper.labelRes
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.ads.DebugAds
import com.ai.tinymodels.core.ads.rememberAdsEnabled
import com.ai.tinymodels.core.ads.rememberAdPrivacyOptions
import com.ai.tinymodels.core.common.AppLocale
import com.ai.tinymodels.core.common.DailyChallengeNotifier
import com.ai.tinymodels.core.common.DailyChannel
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.domain.daily.DigestTime
import com.ai.tinymodels.feature.daily.openNotificationSettings
import com.ai.tinymodels.feature.daily.rememberDailyOptIn
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.common.openSupportEmail
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.domain.model.AppLanguage
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.model.webSearchMode
import com.ai.tinymodels.feature.models.components.ModelImportDialog
import com.ai.tinymodels.feature.widget.HomeScreenWidget
import java.text.NumberFormat
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onManageModels: () -> Unit,
    onDownloadedModels: () -> Unit,
    onDeviceInfo: () -> Unit,
    onBenchmark: () -> Unit = {},
    onAppServer: () -> Unit = {},
    onDocuments: () -> Unit = {},
    onTiny: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onChatBackground: () -> Unit = {},
    onFont: () -> Unit = {},
    onChatThinking: () -> Unit = {},
    onChatSearch: () -> Unit = {},
    onChatPerformance: () -> Unit = {},
    onViewIntro: () -> Unit = {},
    onStorage: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onSecurity: () -> Unit = {},
    appLockEnabled: Boolean = false,
    onAppLock: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val clearResult by viewModel.clearResult.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val canCancelImport by viewModel.canCancelImport.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val importToast by viewModel.importToast.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val context = LocalContext.current
    val resources = LocalResources.current
    val updateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { /* Play handles the update flow UI/result; availability is refreshed on next check. */ }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let(viewModel::importModel)
    }

    LaunchedEffect(clearResult) {
        clearResult?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            viewModel.consumeClearResult()
        }
    }

    LaunchedEffect(importToast) {
        importToast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeImportToast()
        }
    }

    val settingsInsets = WindowInsets.safeDrawing.only(
        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = settingsInsets,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !isImporting) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                availableUpdate?.let {
                    UpdateAvailableSection(
                        onUpdate = {
                            val activity = context as? Activity
                            val launched = activity != null && viewModel.startFlexibleUpdate(activity, updateLauncher)
                            if (!launched) {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(com.ai.tinymodels.core.play.PlayStoreLinks.listingUrl(context.packageName))
                                    )
                                )
                            }
                        }
                    )
                }
                AppearancePreferences(settings, viewModel, onTiny, onAppearance, onChatBackground, onFont)
                ChatInferenceSection(settings, viewModel, onChatThinking, onChatSearch, onChatPerformance)
                DailySection(
                    settings = settings,
                    viewModel = viewModel,
                    onNotificationsUnavailable = { channel ->
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = resources.getString(
                                    if (channel == DailyChallengeNotifier.channel) R.string.daily_permission
                                    else R.string.discover_digest_permission
                                ),
                                actionLabel = resources.getString(R.string.discover_digest_open_settings),
                                withDismissAction = true
                            )
                            if (result == SnackbarResult.ActionPerformed) openNotificationSettings(context, channel)
                        }
                    }
                )
                DownloadsModelsSection(
                    settings = settings,
                    viewModel = viewModel,
                    onImportClick = { importLauncher.launch(arrayOf("*/*")) },
                    onStorage = onStorage
                )
                AccountsSection(viewModel)
                HomeScreenSection(
                    onAddWidget = { widget ->
                        val appWidgetManager = context.getSystemService(AppWidgetManager::class.java)
                        val provider = ComponentName(context, widget.receiver)
                        val accepted = appWidgetManager?.isRequestPinAppWidgetSupported == true &&
                            appWidgetManager.requestPinAppWidget(provider, null, null)
                        if (!accepted) {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    resources.getString(R.string.settings_add_widget_not_supported)
                                )
                            }
                        }
                    }
                )
                ToolsSection(onAppServer, onDocuments)
                ToolsAboutSection(
                    onBenchmark = onBenchmark,
                    onDeviceInfo = onDeviceInfo,
                    onViewIntro = onViewIntro
                )
                PrivacySecuritySection(
                    onPrivacy = onPrivacy,
                    onSecurity = onSecurity,
                    appLockEnabled = appLockEnabled,
                    onAppLock = onAppLock,
                    onAdPrivacyUnavailable = {
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                resources.getString(R.string.settings_ad_privacy_unavailable)
                            )
                        }
                    }
                )
                if (BuildConfig.DEBUG) {
                    val adsEnabled = rememberAdsEnabled()
                    SettingsSection(title = stringResource(R.string.settings_debug), icon = Icons.Filled.BugReport) {
                        SettingsSwitchItem(
                            icon = Icons.Filled.BugReport,
                            label = stringResource(R.string.settings_debug_ads),
                            subtitle = stringResource(R.string.settings_debug_ads_description),
                            checked = adsEnabled,
                            onCheckedChange = { DebugAds.setEnabled(context, it) },
                        )
                    }
                }
                SupportSection()
            }
        }

        // Android reports a tappable bottom strip for buttons, but not for gesture navigation.
        Spacer(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsBottomHeight(WindowInsets.tappableElement)
                .background(MaterialTheme.colorScheme.surfaceContainer)
        )

        if (isImporting) {
            ModelImportDialog(progress = importProgress, onCancel = if (canCancelImport) viewModel::cancelImport else null)
        }
    }
}

// ---- Sections ----

@Composable
private fun DailySection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onNotificationsUnavailable: (DailyChannel) -> Unit
) {
    var showFollows by rememberSaveable { mutableStateOf(false) }
    val enableDigest = rememberDailyOptIn(DiscoverDigestNotifier.channel,
        onEnabled = { viewModel.setDiscoverDigestEnabled(true) },
        onBlocked = { onNotificationsUnavailable(DiscoverDigestNotifier.channel) })
    val enableChallenge = rememberDailyOptIn(DailyChallengeNotifier.channel,
        onEnabled = { viewModel.setChallengeReminderEnabled(true) },
        onBlocked = { onNotificationsUnavailable(DailyChallengeNotifier.channel) })

    SettingsSection(title = stringResource(R.string.daily_settings_title), icon = Icons.Filled.Notifications) {
        SettingsSwitchItem(
            icon = Icons.Filled.TravelExplore,
            label = stringResource(R.string.discover_digest_title),
            subtitle = stringResource(R.string.discover_digest_description),
            checked = settings.discoverDigestEnabled,
            onCheckedChange = { enabled -> if (enabled) enableDigest() else viewModel.setDiscoverDigestEnabled(false) }
        )
        AnimatedVisibility(settings.discoverDigestEnabled) {
            FlowRow(Modifier.fillMaxWidth().padding(start = 66.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DigestTime.entries.forEach { time ->
                    FilterChip(settings.digestTime == time, { viewModel.setDigestTime(time) }, { Text(stringResource(time.label)) })
                }
            }
        }
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Tag,
            label = stringResource(R.string.discover_digest_follows),
            subtitle = stringResource(R.string.discover_digest_follows_description),
            onClick = { showFollows = true }
        )
        SettingsDivider()
        SettingsSwitchItem(
            icon = Icons.Filled.SportsEsports,
            label = stringResource(R.string.daily_reminder_setting),
            subtitle = stringResource(R.string.daily_reminder_setting_body),
            checked = settings.challengeReminderEnabled,
            onCheckedChange = { enabled -> if (enabled) enableChallenge() else viewModel.setChallengeReminderEnabled(false) }
        )
    }

    if (showFollows) {
        var tags by rememberSaveable {
            mutableStateOf(settings.discoverFollows.tagsAndTopics.sorted().joinToString(", "))
        }
        var authors by rememberSaveable {
            mutableStateOf(settings.discoverFollows.authors.sorted().joinToString(", "))
        }
        AlertDialog(
            onDismissRequest = { showFollows = false },
            title = { Text(stringResource(R.string.discover_digest_follows)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(R.string.discover_digest_follows_hint))
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.discover_digest_tags)) }
                    )
                    OutlinedTextField(
                        value = authors,
                        onValueChange = { authors = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.discover_digest_authors)) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setDiscoverFollows(tags, authors)
                    showFollows = false
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showFollows = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

private val DigestTime.label: Int
    get() = when (this) {
        DigestTime.MORNING -> R.string.discover_digest_morning
        DigestTime.AFTERNOON -> R.string.discover_digest_afternoon
        DigestTime.EVENING -> R.string.discover_digest_evening
    }

@Composable
private fun UpdateAvailableSection(onUpdate: () -> Unit) {
    SettingsSection(
        title = stringResource(R.string.settings_update_available_title),
        icon = Icons.Filled.SystemUpdate
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LeadingIcon(Icons.Filled.SystemUpdate, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_update_available_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onUpdate) {
                Text(stringResource(R.string.settings_update_action))
            }
        }
    }
}

@Composable
private fun AppearancePreferences(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onTiny: () -> Unit,
    onAppearance: () -> Unit,
    onChatBackground: () -> Unit,
    onFont: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val fontSize = remember(locale, settings.fontScale) {
        NumberFormat.getPercentInstance(locale).format(settings.fontScale.toDouble())
    }
    var showLanguageSheet by remember { mutableStateOf(false) }
    val storedLanguage by viewModel.language.collectAsStateWithLifecycle()
    val selectedLanguage = remember(storedLanguage, context) {
        AppLocale.currentLanguage(context, storedLanguage)
    }

    SettingsSection(
        title = stringResource(R.string.settings_section_appearance),
        icon = Icons.Filled.Palette
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.SmartToy,
            label = stringResource(R.string.tiny_title),
            subtitle = stringResource(R.string.tiny_subtitle),
            onClick = onTiny
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.ColorLens,
            label = stringResource(R.string.settings_appearance_themes_title),
            subtitle = stringResource(R.string.settings_appearance_summary),
            onClick = onAppearance
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Wallpaper,
            label = stringResource(R.string.settings_chat_background_title),
            subtitle = stringResource(settings.chatWallpaper.labelRes),
            onClick = onChatBackground
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Language,
            label = stringResource(R.string.settings_language),
            subtitle = selectedLanguage.displayLabel(),
            onClick = { showLanguageSheet = true }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.FontDownload,
            label = stringResource(R.string.settings_font),
            subtitle = stringResource(
                R.string.settings_font_summary,
                stringResource(
                    if (settings.fontChoice == FontChoice.SYSTEM) R.string.settings_font_system_summary_name
                    else settings.fontChoice.labelRes
                ),
                fontSize
            ),
            onClick = onFont
        )
    }

    if (showLanguageSheet) {
        LanguageBottomSheet(
            selected = selectedLanguage,
            onSelect = { language ->
                viewModel.setLanguage(language)
                showLanguageSheet = false
                (context as? Activity)?.let { AppLocale.apply(it, language) }
            },
            onDismiss = { showLanguageSheet = false }
        )
    }
}

@Composable
private fun ChatInferenceSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onThinking: () -> Unit,
    onWebSearch: () -> Unit,
    onPerformance: () -> Unit
) {
    var choosingVoice by rememberSaveable { mutableStateOf(false) }
    if (choosingVoice) VoicePickerSheet(hiltViewModel(), onDismiss = { choosingVoice = false })
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    if (choosingLanguage) ReplyLanguageSheet(settings.replyLanguage, onSelect = {
        viewModel.setReplyLanguage(it)
        choosingLanguage = false
    }, onDismiss = { choosingLanguage = false })
    SettingsSection(
        title = stringResource(R.string.settings_section_chat),
        icon = Icons.Filled.AutoAwesome
    ) {
        SettingsSwitchItem(
            icon = Icons.Filled.AutoAwesome,
            label = stringResource(R.string.settings_auto_load_last_model),
            subtitle = stringResource(R.string.settings_auto_load_last_model_subtitle),
            checked = settings.autoLoadLastModel,
            onCheckedChange = { viewModel.setAutoLoadLastModel(it) }
        )
        SettingsDivider()
        SettingsSwitchItem(
            icon = Icons.Filled.Lightbulb,
            label = stringResource(R.string.settings_keep_screen_on),
            subtitle = stringResource(R.string.settings_keep_screen_on_subtitle),
            checked = settings.keepScreenOn,
            onCheckedChange = { viewModel.setKeepScreenOn(it) }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Psychology,
            label = stringResource(R.string.settings_chat_thinking_display),
            subtitle = stringResource(
                R.string.settings_chat_thinking_summary,
                stringResource(if (settings.thinkingMode == ThinkingMode.THINKING) R.string.thinking_first else R.string.thinking_direct),
                stringResource(if (settings.showTokenCounts) R.string.settings_chat_tokens_on else R.string.settings_chat_tokens_off)
            ),
            onClick = onThinking
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Translate,
            label = stringResource(R.string.reply_language_title),
            subtitle = replyLanguageName(settings.replyLanguage),
            onClick = { choosingLanguage = true }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.RecordVoiceOver,
            label = stringResource(R.string.voice_choice_title),
            subtitle = voiceName(settings.voice.voiceId),
            onClick = { choosingVoice = true }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.TravelExplore,
            label = stringResource(R.string.settings_web_search),
            subtitle = stringResource(settings.webSearchMode.titleRes),
            onClick = onWebSearch
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Memory,
            label = stringResource(R.string.settings_chat_performance),
            subtitle = stringResource(backendLabel(settings.defaultBackend)),
            onClick = onPerformance
        )
    }
}

@Composable
private fun DownloadsModelsSection(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    onImportClick: () -> Unit,
    onStorage: () -> Unit
) {
    SettingsSection(
        title = stringResource(R.string.settings_section_downloads),
        icon = Icons.Filled.FileUpload
    ) {
        SettingsSwitchItem(
            icon = Icons.Filled.Wifi,
            label = stringResource(R.string.settings_wifi_only_downloads),
            subtitle = stringResource(R.string.settings_wifi_only_downloads_subtitle),
            checked = settings.wifiOnlyDownloads,
            onCheckedChange = { viewModel.setWifiOnlyDownloads(it) }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.FileUpload,
            label = stringResource(R.string.settings_import_model),
            subtitle = stringResource(if (BuildConfig.IMAGE_STUDIO_PREVIEW) R.string.settings_import_image_or_chat else R.string.settings_import_model_subtitle),
            onClick = onImportClick
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Storage,
            label = stringResource(R.string.settings_storage),
            subtitle = stringResource(R.string.settings_storage_subtitle),
            onClick = onStorage
        )
    }
}

@Composable
private fun AccountsSection(viewModel: SettingsViewModel) {
    val token by viewModel.huggingFaceToken.collectAsStateWithLifecycle()
    var showTokenDialog by remember { mutableStateOf(false) }

    SettingsSection(
        title = stringResource(R.string.settings_section_hugging_face),
        icon = Icons.Filled.Key
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.Key,
            label = stringResource(R.string.settings_access_token),
            subtitle = if (token.isNullOrBlank()) {
                stringResource(R.string.settings_token_not_set)
            } else {
                stringResource(R.string.settings_token_set, token!!.take(6), token!!.takeLast(4))
            },
            onClick = { showTokenDialog = true }
        )
    }

    if (showTokenDialog) {
        TokenDialog(
            current = token,
            onSave = { viewModel.setHuggingFaceToken(it); showTokenDialog = false },
            onRemove = { viewModel.setHuggingFaceToken(null); showTokenDialog = false },
            onDismiss = { showTokenDialog = false }
        )
    }
}

@Composable
private fun HomeScreenSection(onAddWidget: (HomeScreenWidget) -> Unit) {
    SettingsSection(
        title = stringResource(R.string.settings_section_home_screen),
        icon = Icons.Filled.Widgets
    ) {
        HomeScreenWidget.entries.forEachIndexed { index, widget ->
            if (index > 0) SettingsDivider()
            SettingsNavigationItem(
                icon = when (widget) {
                    HomeScreenWidget.QUICK_CHAT -> Icons.AutoMirrored.Filled.Chat
                    HomeScreenWidget.TODAY_PAPER -> Icons.Outlined.AutoStories
                    HomeScreenWidget.DAILY_CHALLENGE -> Icons.Filled.SportsEsports
                },
                label = stringResource(widget.label),
                subtitle = stringResource(widget.description),
                onClick = { onAddWidget(widget) }
            )
        }
    }
}

@Composable
private fun ToolsSection(onAppServer: () -> Unit, onDocuments: () -> Unit) {
    SettingsSection(
        title = stringResource(R.string.chat_options_tools_section),
        icon = Icons.Filled.Handyman
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.Dns,
            label = stringResource(R.string.server_title),
            subtitle = stringResource(R.string.server_subtitle),
            onClick = onAppServer
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Description,
            label = stringResource(R.string.documents_title),
            subtitle = stringResource(R.string.documents_menu_subtitle),
            onClick = onDocuments
        )
    }
}

@Composable
private fun ToolsAboutSection(
    onBenchmark: () -> Unit,
    onDeviceInfo: () -> Unit,
    onViewIntro: () -> Unit
) {
    SettingsSection(
        title = stringResource(R.string.settings_section_about),
        icon = Icons.Filled.PhoneAndroid
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.Speed,
            label = stringResource(R.string.settings_benchmark),
            subtitle = stringResource(R.string.settings_benchmark_subtitle),
            onClick = onBenchmark
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.PhoneAndroid,
            label = stringResource(R.string.settings_device_information),
            subtitle = stringResource(R.string.settings_device_information_subtitle),
            onClick = onDeviceInfo
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Outlined.AutoStories,
            label = stringResource(R.string.settings_view_intro),
            subtitle = stringResource(R.string.settings_view_intro_subtitle),
            onClick = onViewIntro
        )
    }
}

@Composable
private fun PrivacySecuritySection(
    onPrivacy: () -> Unit,
    onSecurity: () -> Unit,
    appLockEnabled: Boolean,
    onAppLock: () -> Unit,
    onAdPrivacyUnavailable: () -> Unit
) {
    val openAdPrivacyOptions = rememberAdPrivacyOptions(onAdPrivacyUnavailable)
    SettingsSection(
        title = stringResource(R.string.settings_section_privacy_security),
        icon = Icons.Filled.Security
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.PrivacyTip,
            label = stringResource(R.string.settings_privacy),
            subtitle = stringResource(R.string.settings_privacy_subtitle),
            onClick = onPrivacy
        )
        if (openAdPrivacyOptions != null) {
            SettingsDivider()
            SettingsNavigationItem(
                icon = Icons.Filled.PrivacyTip,
                label = stringResource(R.string.settings_ad_privacy_options),
                onClick = openAdPrivacyOptions
            )
        }
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Security,
            label = stringResource(R.string.settings_security),
            subtitle = stringResource(R.string.settings_security_subtitle),
            onClick = onSecurity
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.Lock,
            label = stringResource(R.string.app_lock_title),
            subtitle = stringResource(
                if (appLockEnabled) R.string.app_lock_settings_on else R.string.app_lock_settings_off
            ),
            onClick = onAppLock
        )
    }
}

@Composable
private fun SupportSection() {
    val context = LocalContext.current
    SettingsSection(
        title = stringResource(R.string.settings_section_support),
        icon = Icons.Filled.Star
    ) {
        SettingsNavigationItem(
            icon = Icons.Filled.Star,
            label = stringResource(R.string.settings_star_on_github),
            subtitle = stringResource(R.string.settings_star_on_github_subtitle),
            onClick = { openUrl(context, "https://github.com/vengateshk18/TinyModels") }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.ThumbUp,
            label = stringResource(R.string.settings_rate_on_play),
            subtitle = stringResource(R.string.settings_rate_on_play_subtitle),
            onClick = {
                openUrl(context, com.ai.tinymodels.core.play.PlayStoreLinks.listingUrl(context.packageName))
            }
        )
        SettingsDivider()
        SettingsNavigationItem(
            icon = Icons.Filled.BugReport,
            label = stringResource(R.string.settings_report_bug),
            subtitle = stringResource(R.string.settings_report_bug_subtitle),
            onClick = { reportBug(context) }
        )
    }
}

// ---- Reusable building blocks ----

@Composable
internal fun SettingsSection(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 54.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun LeadingIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun SettingsNavigationItem(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeadingIcon(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SettingsSwitchItem(
    icon: ImageVector,
    label: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeadingIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}

// ---- Dialogs / Sheets / Helpers ----

@Composable
private fun TokenDialog(
    current: String?,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(current) { mutableStateOf(current ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_token_dialog_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.settings_token_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.settings_token_placeholder)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.settings_token_save))
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.settings_token_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    )
}

internal const val LANGUAGE_SHEET_CONTENT_TAG = "language_sheet_content"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguageBottomSheet(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        // Suppress the sheet's built-in inset handling so we control it precisely.
        contentWindowInsets = { WindowInsets(0) },
        // Keep the sheet below the status bar and let it anchor to the bottom
        // while growing to fit content (scrolls in landscape).
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LANGUAGE_SHEET_CONTENT_TAG)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                )
                .padding(bottom = 16.dp)
        ) {
            Text(stringResource(R.string.settings_language_sheet_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            AppLanguage.entries.forEach { language ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(language) }
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = language == selected, onClick = { onSelect(language) })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = language.displayLabel(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun reportBug(context: Context) {
    if (!openSupportEmail(context, context.getString(R.string.settings_bug_report_subject))) {
        Toast.makeText(
            context,
            context.getString(R.string.support_email_no_app, TinyConstants.SUPPORT_EMAIL),
            Toast.LENGTH_LONG,
        ).show()
    }
}
