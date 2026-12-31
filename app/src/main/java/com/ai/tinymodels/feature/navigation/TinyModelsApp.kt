package com.ai.tinymodels.feature.navigation

import com.ai.tinymodels.feature.settings.LanguageScreen
import com.ai.tinymodels.feature.models.downloaded.LibraryRoutes
import com.ai.tinymodels.feature.models.downloaded.EssentialDetailScreen
import com.ai.tinymodels.feature.models.downloaded.Essential
import com.ai.tinymodels.feature.daily.DailyChessScreen
import com.ai.tinymodels.feature.tiny.TinyScreen
import com.ai.tinymodels.feature.documents.DocumentsScreen
import com.ai.tinymodels.domain.model.ChatWallpaper
import android.content.Intent
import java.time.LocalDate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.feature.home.usesSideMenu
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.feature.applock.AppLockManager
import com.ai.tinymodels.feature.applock.AppLockSettingsScreen
import com.ai.tinymodels.feature.benchmark.BenchmarkScreen
import com.ai.tinymodels.feature.chat.ChatListViewModel
import com.ai.tinymodels.feature.chat.ChatRoomScreen
import com.ai.tinymodels.feature.chat.ChatViewModel
import com.ai.tinymodels.feature.chat.ChatTabScreen
import com.ai.tinymodels.feature.chat.voice.VoiceModeScreen
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.feature.discover.PaperPdfScreen
import com.ai.tinymodels.feature.discover.ArticleReaderScreen
import com.ai.tinymodels.feature.discover.DiscoverScreen
import com.ai.tinymodels.feature.discover.PaperDetailScreen
import com.ai.tinymodels.domain.games.DailyWord
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.feature.daily.DailyChallengeScreen
import com.ai.tinymodels.feature.games.ChessScreen
import com.ai.tinymodels.feature.games.ConnectFourScreen
import com.ai.tinymodels.feature.games.GameActivityScreen
import com.ai.tinymodels.feature.games.GameActivityTab
import com.ai.tinymodels.feature.games.GamesScreen
import com.ai.tinymodels.feature.games.PaperQuizScreen
import com.ai.tinymodels.feature.games.RiddlesScreen
import com.ai.tinymodels.feature.games.TwentyQuestionsScreen
import com.ai.tinymodels.feature.games.WordsScreen
import com.ai.tinymodels.feature.games.route
import com.ai.tinymodels.feature.games.XoScreen
import com.ai.tinymodels.feature.models.screens.DownloadedFileDetailScreen
import com.ai.tinymodels.feature.models.screens.DownloadedModelsScreen
import com.ai.tinymodels.feature.models.screens.CollectionDetailScreen
import com.ai.tinymodels.feature.models.ImageBrowseModelDetailScreen
import com.ai.tinymodels.feature.models.screens.ModelDetailsScreen
import com.ai.tinymodels.feature.models.screens.ModelListScreen
import com.ai.tinymodels.feature.models.screens.ModelsTab
import com.ai.tinymodels.feature.models.screens.ModelsTabScreen
import com.ai.tinymodels.feature.onboarding.OnboardingScreen
import com.ai.tinymodels.feature.home.DeviceInfoScreen
import com.ai.tinymodels.feature.home.HomeScreen
import com.ai.tinymodels.feature.settings.AppearanceDetailScreen
import com.ai.tinymodels.feature.settings.ChatThinkingScreen
import com.ai.tinymodels.feature.settings.ChatWallpaperScreen
import com.ai.tinymodels.feature.imagegen.ImageGalleryScreen
import com.ai.tinymodels.feature.imagegen.ImageStudioScreen
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelDetailScreen
import com.ai.tinymodels.feature.settings.ChatSearchScreen
import com.ai.tinymodels.feature.settings.ChatPerformanceScreen
import com.ai.tinymodels.feature.settings.FontDetailScreen
import com.ai.tinymodels.feature.settings.SettingsScreen
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerState
import com.ai.tinymodels.feature.server.ServerGuideScreen
import com.ai.tinymodels.feature.server.AppServerScreen
import com.ai.tinymodels.feature.storage.StorageScreen
import com.ai.tinymodels.feature.web.AppLinkOpener
import com.ai.tinymodels.feature.web.AppPage
import com.ai.tinymodels.feature.web.LinkEntryActivity
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.imagegen.collections.ImageCollectionRepository
import com.ai.tinymodels.feature.web.DeepLinkScreen
import com.ai.tinymodels.feature.web.LocalLinkOpener
import com.ai.tinymodels.feature.devnotes.DevNotesScreen
import com.ai.tinymodels.feature.models.screens.ImageCollectionScreen
import com.ai.tinymodels.feature.models.screens.ImageCollectionsScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.ai.tinymodels.feature.widget.WidgetDestination
import com.ai.tinymodels.feature.widget.WidgetNavigation

private const val MODELS_TAB_KEY = "models_tab"
private const val SERVER_OPEN_CLIENT_SETUP = "server_open_client_setup"
private const val STUDIO_REPEAT = "image_studio_repeat"
private const val STUDIO_ATTACH = "image_studio_attach"
private const val STUDIO_WALLPAPER = "image_studio_wallpaper"
private const val CHAT_IMAGE = "chat_generated_image"
private const val CHAT_DOCUMENT = "chat_document"
private const val CHAT_QUESTION = "chat_question"
private const val CHAT_WALLPAPER_IMAGE = "chat_generated_wallpaper"
private const val STUDIO_CAN_SET_WALLPAPER = "image_studio_can_set_wallpaper"

/**
 * Top-level app scaffold with a [NavigationBar] for its primary destinations.
 * Pushed routes such as model details and chat rooms hide the bottom bar.
 */
@Composable
fun TinyModelsApp(
    navController: NavHostController = rememberNavController(),
    networkMonitor: NetworkMonitor,
    digestDetailRoute: String? = null,
    onDigestDetailOpened: (String) -> Unit = {},
    widgetIntent: Intent? = null,
    onWidgetIntentOpened: (Intent) -> Unit = {},
    savedChatExists: suspend (String) -> Boolean = { false },
    unreadDigest: Boolean = false,
    markDigestRead: suspend () -> Unit = {},
    /** Called once Home has real data on screen (used to end the launch splash). */
    onHomeReady: () -> Unit = {},
    appLockManager: AppLockManager,
    onPinSetupVisible: (Boolean) -> Unit,
    chatWallpaper: ChatWallpaper = ChatWallpaper.PLAIN
) {
    val liveChatWallpaper = rememberUpdatedState(chatWallpaper)
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val graphReady = currentRoute != null

    LaunchedEffect(digestDetailRoute, graphReady) {
        if (!graphReady || digestDetailRoute == null) return@LaunchedEffect
        navController.openTabRoot(Routes.DISCOVER)
        navController.navigate(digestDetailRoute) { launchSingleTop = true }
        onDigestDetailOpened(digestDetailRoute)
    }

    LaunchedEffect(widgetIntent, graphReady) {
        if (!graphReady || widgetIntent == null) return@LaunchedEffect
        if (widgetIntent.action == AppServerController.OPEN_ACTION) {
            navController.navigate(Routes.APP_SERVER) { launchSingleTop = true }
            onWidgetIntentOpened(widgetIntent)
            return@LaunchedEffect
        }
        // Pushed on top of what is open, so Back returns to it. Not single top: another model is another page.
        LinkEntryActivity.page(widgetIntent)?.let { page ->
            when (page) {
                AppPage.Models -> navController.openTabRoot(Routes.MODELS)
                AppPage.Discover -> navController.openTabRoot(Routes.DISCOVER)
                is AppPage.Model -> navController.navigate(Routes.modelDetails(page.id))
                is AppPage.Paper -> navController.navigate(Routes.discoverDetail(DiscoverFeed.PAPERS.name, page.id))
                is AppPage.PaperPdf -> navController.navigate(Routes.paperPdf(page.id))
                is AppPage.Blog -> navController.navigate(Routes.discoverDetail(DiscoverFeed.BLOG.name, page.id))
                is AppPage.Collection -> navController.navigate(
                    if (BuildConfig.IMAGE_STUDIO_PREVIEW && page.slug in ImageCollectionRepository.SLUGS) Routes.imageCollection(page.slug)
                    else Routes.collectionDetail(page.slug)
                )
                is AppPage.Web -> navController.navigate(Routes.deepLink(page.url))
            }
        }
        when (val destination = WidgetNavigation.target(widgetIntent)) {
            WidgetDestination.Models -> navController.openTabRoot(Routes.MODELS)
            WidgetDestination.Discover -> navController.openTabRoot(Routes.DISCOVER)
            WidgetDestination.Challenge -> {
                navController.openTabRoot(Routes.GAMES)
                navController.navigate(Routes.DAILY_CHALLENGE) { launchSingleTop = true }
            }
            WidgetDestination.DailyChess -> {
                navController.openTabRoot(Routes.GAMES)
                navController.navigate(Routes.DAILY_CHESS) { launchSingleTop = true }
            }
            WidgetDestination.DailyWord -> {
                navController.openTabRoot(Routes.GAMES)
                navController.navigate(GameKind.WORDS.route(DailyWord.id(LocalDate.now()))) { launchSingleTop = true }
            }
            WidgetDestination.NewChat -> {
                navController.openTabRoot(Routes.CHAT)
                navController.navigate(Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL))
            }
            is WidgetDestination.OpenChat -> {
                val exists = savedChatExists(destination.id)
                navController.openTabRoot(Routes.CHAT)
                if (exists) navController.navigate(Routes.chatRoom(destination.id))
            }
            null -> Unit
        }
        onWidgetIntentOpened(widgetIntent)
    }

    val discoverVisible = currentRoute == Routes.DISCOVER || currentRoute == Routes.DISCOVER_DETAIL
    LaunchedEffect(discoverVisible, unreadDigest) {
        if (discoverVisible && unreadDigest) markDigestRead()
    }

    val showBottomBar = TabNavigator.showsBottomBar(currentRoute)
    val sideMenu = usesSideMenu(LocalConfiguration.current.screenWidthDp)
    val openTab: (String) -> Unit = { route ->
        // Tapping the tab you are already on must do nothing: popUpTo would remove
        // the current entry before launchSingleTop could notice, and rebuild the screen.
        if (TabNavigator.shouldNavigate(currentRoute, route)) navController.navigateToTab(route)
    }
    val tabIcon: @Composable (BottomNavItem, Boolean) -> Unit = { item, selected ->
        BadgedBox(
            badge = {
                if (item.route == Routes.DISCOVER && unreadDigest) {
                    val description = stringResource(R.string.discover_digest_unread)
                    Badge(Modifier.semantics { contentDescription = description })
                }
            }
        ) {
            AnimatedNavIcon(
                selected = selected,
                selectedIcon = item.selectedIcon,
                unselectedIcon = item.icon,
                label = stringResource(item.labelRes)
            )
        }
    }
    val openSettings: () -> Unit = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } }
    val openImageModels: (() -> Unit)? = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
        { navController.navigate(Routes.IMAGE_MODELS) { launchSingleTop = true } }
    } else null
    val openCatalogModel: ((String) -> Unit)? = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
        { id -> navController.navigate(Routes.imageCatalogDetail(id)) { launchSingleTop = true } }
    } else null
    val useCatalogModel: ((String) -> Unit)? = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
        { id -> navController.navigate(Routes.imageStudioWithModel(id)) { launchSingleTop = true } }
    } else null

    val appContext = LocalContext.current
    val links = remember(navController, appContext) {
        AppLinkOpener(appContext) { url -> navController.navigate(Routes.deepLink(url)) { launchSingleTop = true } }
    }

    val downloadedRoutes = remember(navController) {
        LibraryRoutes(
            text = { modelId, fileName -> navController.navigate(Routes.downloadedFileDetail(modelId, fileName)) },
            picture = { id -> navController.navigate(Routes.downloadedImageModelDetail(id)) { launchSingleTop = true } },
            essential = { which -> navController.navigate(Routes.essentialModel(which.name)) { launchSingleTop = true } },
            modelPage = { modelId -> navController.navigate(Routes.modelDetails(modelId)) },
            chat = { modelId -> navController.navigate(Routes.chatRoomWithPreference(modelId)) },
            serve = { path -> navController.navigate(Routes.serveModel(path)) },
            generate = { id -> navController.navigate(Routes.imageStudioWithModel(id)) { launchSingleTop = true } },
            feature = { which ->
                navController.navigate(when (which) {
                    Essential.VOICES -> Routes.VOICE_MODE
                    Essential.SEARCH -> Routes.DOCUMENTS
                    Essential.IMAGE_CHECK -> Routes.IMAGE_STUDIO
                    Essential.CHESS -> GameKind.CHESS.route()
                }) { launchSingleTop = true }
            },
        )
    }

    // Links inside text use Compose's handler; everything else asks the link opener. Both lead to one screen.
    CompositionLocalProvider(LocalLinkOpener provides links, LocalUriHandler provides links) { Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar && !sideMenu) {
                NavigationBar {
                    bottomNavItems.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { openTab(item.route) },
                            icon = { tabIcon(item, selected) },
                            label = { Text(stringResource(item.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        // The row leaves room for the camera once, for the menu and the content together.
        val besideMenu = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start)
        Row(
            if (showBottomBar && sideMenu) Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.surfaceContainer)
                .windowInsetsPadding(besideMenu)
            else Modifier.fillMaxSize().padding(padding)
        ) {
            if (showBottomBar && sideMenu) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer, windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Vertical)) {
                    Column(
                        Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                    ) {
                        bottomNavItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { openTab(item.route) },
                                icon = { tabIcon(item, selected) },
                                label = { Text(stringResource(item.labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
            Column(
                if (showBottomBar && sideMenu) Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                else Modifier.fillMaxSize()
            ) { NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.fillMaxSize()
            ) {
                // --- Tab destinations ---

                composable(Routes.HOME) {
                    HomeScreen(
                        onBrowseModels = { navController.navigateToTab(Routes.MODELS) },
                        onOpenServer = { navController.navigate(Routes.APP_SERVER) { launchSingleTop = true } },
                        onNewChat = { modelId ->
                            navController.navigate(
                                if (modelId != null) {
                                    Routes.chatRoomWithPreference(modelId)
                                } else {
                                    Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL)
                                }
                            )
                        },
                        onManageModels = { navController.navigate(Routes.DOWNLOADED_MODELS) },
                        onOpenSettings = openSettings,
                        onVoiceMode = { navController.navigate(Routes.VOICE_MODE) },
                        onWebSearchChat = { modelId ->
                            navController.navigate(Routes.chatRoomWithWebSearch(modelId))
                        },
                        onOpenPaper = { id -> navController.navigate(Routes.discoverDetail("PAPERS", id)) },
                        onOpenGames = { navController.navigateToTab(Routes.GAMES) },
                        onOpenChallenge = { navController.navigate(Routes.DAILY_CHALLENGE) { launchSingleTop = true } },
                        onAsk = { question ->
                            navController.navigate(Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL))
                            navController.currentBackStackEntry?.savedStateHandle?.set(CHAT_QUESTION, question)
                        },
                        onOpenModel = { modelId -> navController.navigate(Routes.modelDetails(modelId)) },
                        onUseImageModel = { id -> useCatalogModel?.invoke(id) },
                        onOpenImageModel = { id -> openCatalogModel?.invoke(id) },
                        onBrowseImageModels = openImageModels,
                        onDocuments = { navController.navigate(Routes.DOCUMENTS) { launchSingleTop = true } },
                        onOpenTiny = { navController.navigate(Routes.TINY) { launchSingleTop = true } },
                        onCreateImage = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
                            { navController.navigate(Routes.IMAGE_STUDIO) { launchSingleTop = true } }
                        } else null,
                        onContentReady = onHomeReady
                    )
                }

                composable(Routes.CHAT) {
                    ChatTabScreen(
                        onOpenChat = { chatId -> navController.navigate(Routes.chatRoom(chatId)) },
                        onNavigateToModels = { navController.navigateToTab(Routes.MODELS) },
                        onNavigateToVoiceMode = { navController.navigate(Routes.VOICE_MODE) },
                        onOpenSettings = openSettings
                    )
                }

                composable(Routes.VOICE_MODE) {
                    VoiceModeScreen(
                        onBack = { navController.popBackStack() },
                        onNavigateToModels = { navController.navigateToTab(Routes.MODELS) }
                    )
                }

                composable(Routes.VOICE_MODE_IN_CHAT) { voiceEntry ->
                    // The room entry owns the model session, including the native context.
                    // Keep the owner across recomposition and resolve it again after state restore.
                    val roomEntry = remember(voiceEntry) {
                        navController.previousBackStackEntry?.takeIf {
                            Routes.isVoiceRoomOwner(it.destination.route)
                        }
                    }
                    if (roomEntry == null) {
                        LaunchedEffect(voiceEntry) {
                            if (navController.currentBackStackEntry == voiceEntry) navController.popBackStack()
                        }
                    } else {
                        val roomViewModel: ChatViewModel = hiltViewModel(roomEntry)
                        VoiceModeScreen(
                            onBack = { navController.popBackStack() },
                            onNavigateToModels = { navController.navigateToTab(Routes.MODELS) },
                            sharedRoom = true,
                            viewModel = roomViewModel
                        )
                    }
                }

                composable(Routes.CHAT_TOOLS_IN_CHAT) { toolsEntry ->
                    // Same ownership rule as voice mode: the room entry owns the chat state.
                    val roomEntry = remember(toolsEntry) {
                        navController.previousBackStackEntry?.takeIf {
                            Routes.isVoiceRoomOwner(it.destination.route)
                        }
                    }
                    if (roomEntry == null) {
                        LaunchedEffect(toolsEntry) {
                            if (navController.currentBackStackEntry == toolsEntry) navController.popBackStack()
                        }
                    } else {
                        val roomViewModel: ChatViewModel = hiltViewModel(roomEntry)
                        com.ai.tinymodels.feature.chat.tools.ChatToolsScreen(
                            roomViewModel = roomViewModel,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }

                composable(Routes.MODELS) { modelsEntry ->
                    val selectedTab by remember(modelsEntry) {
                        modelsEntry.savedStateHandle.getStateFlow(MODELS_TAB_KEY, ModelsTab.BROWSE)
                    }.collectAsStateWithLifecycle()
                    ModelsTabScreen(
                        selectedTab = selectedTab,
                        onTabSelected = { modelsEntry.savedStateHandle[MODELS_TAB_KEY] = it },
                        onModelClick = { modelId -> navController.navigate(Routes.modelDetails(modelId)) },
                        onOpenCollections = { navController.navigate(Routes.COLLECTIONS) { launchSingleTop = true } },
                        downloadedRoutes = downloadedRoutes,
                        onOpenSettings = openSettings,
                        onImageCatalogDetail = openCatalogModel,
                        onOpenImageCollections = { navController.navigate(Routes.IMAGE_COLLECTIONS) { launchSingleTop = true } },
                    )
                }

                composable(Routes.DISCOVER) {
                    DiscoverScreen(onEntry = { feed, entry ->
                        navController.navigate(Routes.discoverDetail(feed.name, entry.id))
                    }, onOpenSettings = openSettings)
                }

                composable(
                    Routes.DISCOVER_DETAIL,
                    arguments = listOf(
                        navArgument("feed") { type = NavType.StringType },
                        navArgument("id") { type = NavType.StringType }
                    )
                ) { entry ->
                    val ask = { id: String ->
                        navController.navigate(Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL))
                        navController.currentBackStackEntry?.savedStateHandle?.set(CHAT_DOCUMENT, id)
                        Unit
                    }
                    // A post opens straight into its text.
                    if (DiscoverFeed.restore(entry.arguments?.getString("feed")) == DiscoverFeed.BLOG) ArticleReaderScreen(
                        onBack = { navController.popBackStack() },
                        onWeb = links::open,
                        onPost = { navController.navigate(Routes.discoverDetail(DiscoverFeed.BLOG.name, it)) },
                        onChat = ask
                    ) else PaperDetailScreen(
                        onBack = { navController.popBackStack() },
                        onModel = { navController.navigate(Routes.modelDetails(it)) },
                        onPdf = { navController.navigate(Routes.paperPdf(it)) },
                        onPaper = { navController.navigate(Routes.discoverDetail(DiscoverFeed.PAPERS.name, it)) },
                        onChat = ask
                    )
                }

                composable(Routes.PAPER_PDF, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                    PaperPdfScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.DEEP_LINK, arguments = listOf(navArgument("url") { type = NavType.StringType })) { entry ->
                    DeepLinkScreen(url = entry.arguments?.getString("url").orEmpty(), onBack = { navController.popBackStack() })
                }

                composable(Routes.DEV_NOTES) { DevNotesScreen(onBack = { navController.popBackStack() }) }

                composable(Routes.GAMES) {
                    GamesScreen(
                        onPlay = { kind -> navController.navigate(kind.route()) },
                        onOpenActivity = { tab -> navController.navigate(Routes.gameActivity(tab.route)) { launchSingleTop = true } },
                        onOpenSettings = openSettings,
                        onOpenChallenge = { navController.navigate(Routes.DAILY_CHALLENGE) { launchSingleTop = true } },
                        onOpenChess = { navController.navigate(Routes.DAILY_CHESS) { launchSingleTop = true } },
                        onOpenWord = { navController.navigate(GameKind.WORDS.route(DailyWord.id(LocalDate.now()))) }
                    )
                }

                composable(
                    Routes.GAME_ACTIVITY,
                    arguments = listOf(navArgument("tab") { type = NavType.StringType })
                ) { entry ->
                    GameActivityScreen(
                        initialTab = GameActivityTab.fromRoute(entry.arguments?.getString("tab")),
                        onBack = { navController.popBackStack() },
                        onOpenGame = { record -> navController.navigate(record.kind.route(record.id)) }
                    )
                }

                composable(Routes.TINY) { TinyScreen(onBack = { navController.popBackStack() }) }

                composable(Routes.DOCUMENTS) {
                    DocumentsScreen(
                        onBack = { navController.popBackStack() },
                        onAsk = { id ->
                            navController.navigate(Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL))
                            navController.currentBackStackEntry?.savedStateHandle?.set(CHAT_DOCUMENT, id)
                        }
                    )
                }

                composable(Routes.DAILY_CHALLENGE) {
                    DailyChallengeScreen(
                        onBack = { navController.popBackStack() },
                        onPlayMore = { kind ->
                            navController.navigate(
                                if (kind == GameKind.WORDS) kind.route(DailyWord.id(LocalDate.now())) else kind.route()
                            )
                        },
                        onOpenChess = { navController.navigate(Routes.DAILY_CHESS) { popUpTo(Routes.DAILY_CHALLENGE) { inclusive = true } } }
                    )
                }

                composable(Routes.DAILY_CHESS) {
                    DailyChessScreen(
                        onBack = { navController.popBackStack() },
                        onOpenChallenge = { navController.navigate(Routes.DAILY_CHALLENGE) { popUpTo(Routes.DAILY_CHESS) { inclusive = true } } }
                    )
                }

                composable(
                    Routes.GAME,
                    arguments = listOf(
                        navArgument("kind") { type = NavType.StringType },
                        navArgument("gameId") { type = NavType.StringType }
                    )
                ) { entry ->
                    val kind = GameKind.from(entry.arguments?.getString("kind").orEmpty()) ?: return@composable
                    val back: () -> Unit = { navController.popBackStack() }
                    val browse: () -> Unit = { navController.navigateToTab(Routes.MODELS) }
                    val again: () -> Unit = {
                        navController.navigate(kind.route()) { popUpTo(Routes.GAME) { inclusive = true } }
                    }
                    when (kind) {
                        GameKind.CONNECT_FOUR -> ConnectFourScreen(back, browse, again)
                        GameKind.WORDS -> WordsScreen(back, browse, again)
                        GameKind.CHESS -> ChessScreen(back, browse, again)
                        GameKind.RIDDLES -> RiddlesScreen(back, browse, again)
                        GameKind.TWENTY_QUESTIONS -> TwentyQuestionsScreen(back, browse, again)
                        GameKind.PAPER_QUIZ -> PaperQuizScreen(back, browse, again,
                            onOpenPaper = { id -> navController.navigate(Routes.discoverDetail("PAPERS", id)) })
                        GameKind.XO -> Unit
                    }
                }

                composable(
                    Routes.XO_GAME,
                    arguments = listOf(navArgument("gameId") { type = NavType.StringType })
                ) {
                    XoScreen(
                        onBack = { navController.popBackStack() },
                        onBrowseModels = { navController.navigateToTab(Routes.MODELS) },
                        onPlayAgain = {
                            navController.navigate(Routes.xoGame()) {
                                popUpTo(Routes.XO_GAME) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    val appLockEnabled by appLockManager.enabled.collectAsStateWithLifecycle()
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onManageModels = { navController.navigateToTab(Routes.MODELS) },
                        onDownloadedModels = { navController.navigate(Routes.DOWNLOADED_MODELS) },
                        onDeviceInfo = { navController.navigate(Routes.DEVICE_INFO) },
                        onBenchmark = { navController.navigate(Routes.BENCHMARK) },
                        onAppServer = { navController.navigate(Routes.APP_SERVER) { launchSingleTop = true } },
                        onDocuments = { navController.navigate(Routes.DOCUMENTS) { launchSingleTop = true } },
                        onTiny = { navController.navigate(Routes.TINY) { launchSingleTop = true } },
                        onAppearance = { navController.navigate(Routes.APPEARANCE) { launchSingleTop = true } },
                        onChatBackground = { navController.navigate(Routes.CHAT_BACKGROUND) { launchSingleTop = true } },
                        onFont = { navController.navigate(Routes.FONT) { launchSingleTop = true } },
                        onLanguage = { navController.navigate(Routes.LANGUAGE) { launchSingleTop = true } },
                        onChatThinking = { navController.navigate(Routes.CHAT_THINKING) { launchSingleTop = true } },
                        onChatSearch = { navController.navigate(Routes.CHAT_SEARCH) { launchSingleTop = true } },
                        onChatPerformance = { navController.navigate(Routes.CHAT_PERFORMANCE) { launchSingleTop = true } },
                        onViewIntro = { navController.navigate(Routes.ONBOARDING) },
                        onStorage = { navController.navigate(Routes.STORAGE) },
                        onPrivacy = { navController.navigate(Routes.PRIVACY) },
                        onSecurity = { navController.navigate(Routes.SECURITY) },
                        appLockEnabled = appLockEnabled,
                        onAppLock = { navController.navigate(Routes.APP_LOCK) { launchSingleTop = true } },
                        onDevNotes = { navController.navigate(Routes.DEV_NOTES) { launchSingleTop = true } }
                    )
                }

                composable(Routes.APPEARANCE) {
                    AppearanceDetailScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.FONT) {
                    FontDetailScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.LANGUAGE) { entry ->
                    val settingsEntry = remember(entry) { navController.getBackStackEntry(Routes.SETTINGS) }
                    LanguageScreen(onBack = { navController.popBackStack() }, viewModel = hiltViewModel(settingsEntry))
                }

                composable(Routes.CHAT_THINKING) { entry ->
                    val settingsEntry = remember(entry) { navController.getBackStackEntry(Routes.SETTINGS) }
                    ChatThinkingScreen(
                        onBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(settingsEntry)
                    )
                }

                composable(Routes.CHAT_SEARCH) { entry ->
                    val settingsEntry = remember(entry) { navController.getBackStackEntry(Routes.SETTINGS) }
                    ChatSearchScreen(
                        onBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(settingsEntry)
                    )
                }

                composable(Routes.CHAT_PERFORMANCE) { entry ->
                    val settingsEntry = remember(entry) { navController.getBackStackEntry(Routes.SETTINGS) }
                    ChatPerformanceScreen(
                        onBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(settingsEntry)
                    )
                }

                composable(Routes.CHAT_BACKGROUND) { entry ->
                    val settingsEntry = remember(entry) { navController.getBackStackEntry(Routes.SETTINGS) }
                    ChatWallpaperScreen(
                        onBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(settingsEntry)
                    )
                }

                composable(Routes.APP_LOCK) {
                    DisposableEffect(Unit) {
                        onPinSetupVisible(true)
                        onDispose { onPinSetupVisible(false) }
                    }
                    AppLockSettingsScreen(
                        manager = appLockManager,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.ONBOARDING) {
                    OnboardingScreen(
                        onFinish = { navController.popBackStack() },
                        onSkip = { navController.popBackStack() },
                        isReplay = true
                    )
                }

                // --- Pushed routes ---

                composable(
                    route = Routes.MODEL_DETAILS,
                    arguments = listOf(navArgument("modelId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val modelId = backStackEntry.arguments?.getString("modelId") ?: return@composable
                    ModelDetailsScreen(
                        onOpenImageModel = { id -> openCatalogModel?.invoke(id) },
                        onOpenImageModels = { if (BuildConfig.IMAGE_HUB_BROWSE) openCatalogModel?.invoke("repo:$modelId") else openImageModels?.invoke() },
                        onBack = { navController.popBackStack() },
                        onDownloadedFileClick = { fileName ->
                            navController.navigate(Routes.downloadedFileDetail(modelId, fileName))
                        },
                        onOpenSettings = openSettings
                    )
                }

                composable(Routes.COLLECTIONS) {
                    com.ai.tinymodels.feature.models.screens.CollectionsScreen(
                        onBack = { navController.popBackStack() },
                        onCollectionClick = { slug -> navController.navigate(Routes.collectionDetail(slug)) }
                    )
                }

                composable(
                    route = Routes.COLLECTION_DETAIL,
                    arguments = listOf(navArgument("slug") { type = NavType.StringType })
                ) {
                    CollectionDetailScreen(
                        onBack = { navController.popBackStack() },
                        onModelClick = { modelId -> navController.navigate(Routes.modelDetails(modelId)) }
                    )
                }

                composable(
                    route = Routes.DOWNLOADED_FILE_DETAIL,
                    arguments = listOf(
                        navArgument("modelId") { type = NavType.StringType },
                        navArgument("fileName") { type = NavType.StringType }
                    )
                ) {
                    DownloadedFileDetailScreen(
                        onBack = { navController.popBackStack() },
                        onDeleted = {
                            if (!navController.popBackStack(Routes.MODELS, inclusive = false)) {
                                navController.popBackStack()
                                navController.navigateToTab(Routes.MODELS)
                                // A restored tab can have a detail screen above its root.
                                if (navController.currentDestination?.route != Routes.MODELS) {
                                    navController.popBackStack(Routes.MODELS, inclusive = false)
                                }
                            }
                            navController.getBackStackEntry(Routes.MODELS)
                                .savedStateHandle[MODELS_TAB_KEY] = ModelsTab.DOWNLOADED
                        },
                        onServeModel = { path -> navController.navigate(Routes.serveModel(path)) },
                        onStartChat = { preferredModelId ->
                            // Navigate directly to a new chat room with the preferred model.
                            // Model loading happens inside ChatViewModel — not here.
                            navController.navigate(Routes.chatRoomWithPreference(preferredModelId))
                        }
                    )
                }

                composable(Routes.DOWNLOADED_MODELS) {
                    DownloadedModelsScreen(
                        onBack = { navController.popBackStack() },
                        routes = downloadedRoutes,
                        onBrowse = { navController.navigateToTab(Routes.MODELS) },
                        onBrowsePictures = { openImageModels?.invoke() },
                    )
                }

                composable(Routes.ESSENTIAL_MODEL, arguments = listOf(navArgument("which") { type = NavType.StringType })) { entry ->
                    val which = Essential.entries.firstOrNull { it.name == entry.arguments?.getString("which") } ?: return@composable
                    EssentialDetailScreen(which, onBack = { navController.popBackStack() }, onOpenFeature = downloadedRoutes.feature)
                }

                composable(
                    route = Routes.CHAT_ROOM,
                    arguments = listOf(navArgument("chatId") { type = NavType.StringType })
                ) { roomEntry ->
                    ChatRoomImageEntry(navController, roomEntry, chatWallpaper = liveChatWallpaper.value)
                }

                composable(
                    route = Routes.CHAT_ROOM_WITH_PREF,
                    arguments = listOf(
                        navArgument("chatId") { type = NavType.StringType },
                        navArgument("preferredModelId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("preferredFileName") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("webSearch") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { roomEntry ->
                    ChatRoomImageEntry(navController, roomEntry, chatWallpaper = liveChatWallpaper.value)
                }

                if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
                    composable(
                        route = Routes.IMAGE_CATALOG_DETAIL,
                        arguments = listOf(navArgument("imageModelId") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("imageModelId") ?: return@composable
                        ImageBrowseModelDetailScreen(id = id, onBack = { navController.popBackStack() },
                            onUse = { modelId -> useCatalogModel?.invoke(modelId) })
                    }
                    composable(Routes.IMAGE_COLLECTIONS) {
                        ImageCollectionsScreen(
                            onBack = { navController.popBackStack() },
                            onCollectionClick = { slug -> navController.navigate(Routes.imageCollection(slug)) { launchSingleTop = true } },
                        )
                    }
                    composable(Routes.IMAGE_COLLECTION, arguments = listOf(navArgument("slug") { type = NavType.StringType })) {
                        ImageCollectionScreen(onBack = { navController.popBackStack() }, onModel = { route -> openCatalogModel?.invoke(route) })
                    }
                    composable(
                        route = Routes.DOWNLOADED_IMAGE_MODEL_DETAIL,
                        arguments = listOf(navArgument("imageModelId") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("imageModelId") ?: return@composable
                        DownloadedImageModelDetailScreen(
                            imageModelId = id,
                            onBack = { navController.popBackStack() },
                            onGenerate = { modelId ->
                                navController.navigate(Routes.imageStudioWithModel(modelId)) { launchSingleTop = true }
                            },
                        )
                    }
                    composable(Routes.IMAGE_STUDIO) { entry ->
                        val repeat by entry.savedStateHandle.getStateFlow<String?>(STUDIO_REPEAT, null)
                            .collectAsStateWithLifecycle()
                        ImageStudioScreen(
                            onBack = { navController.popBackStack() },
                            onOpenStorage = { navController.navigate(Routes.STORAGE) { launchSingleTop = true } },
                            onGallery = { navController.navigate(Routes.IMAGE_GALLERY) },
                            onUseInChat = navController::openChatWithImage,
                            initialImageId = repeat,
                            onRepeatConsumed = { entry.savedStateHandle.set<String?>(STUDIO_REPEAT, null) }
                        )
                    }

                    composable(Routes.IMAGE_MODELS) {
                        ImageStudioScreen(
                            onBack = { navController.popBackStack() },
                            onOpenStorage = { navController.navigate(Routes.STORAGE) { launchSingleTop = true } },
                            onGallery = { navController.navigate(Routes.IMAGE_GALLERY) },
                            onUseInChat = navController::openChatWithImage,
                            showModels = true
                        )
                    }

                    composable(
                        route = Routes.IMAGE_STUDIO_WITH_MODEL,
                        arguments = listOf(navArgument("imageModelId") { type = NavType.StringType }),
                    ) { entry ->
                        val preferred = entry.arguments?.getString("imageModelId")
                        val repeat by entry.savedStateHandle.getStateFlow<String?>(STUDIO_REPEAT, null)
                            .collectAsStateWithLifecycle()
                        ImageStudioScreen(
                            onBack = { navController.popBackStack() },
                            onOpenStorage = { navController.navigate(Routes.STORAGE) { launchSingleTop = true } },
                            onGallery = { navController.navigate(Routes.IMAGE_GALLERY) },
                            onUseInChat = navController::openChatWithImage,
                            initialImageId = repeat,
                            onRepeatConsumed = { entry.savedStateHandle.set<String?>(STUDIO_REPEAT, null) },
                            preferredModelId = preferred,
                        )
                    }

                    composable(Routes.IMAGE_BENCHMARK) {
                        ImageStudioScreen(
                            onBack = { navController.popBackStack() },
                            onOpenStorage = { navController.navigate(Routes.STORAGE) { launchSingleTop = true } },
                            onGallery = { navController.navigate(Routes.IMAGE_GALLERY) },
                            onUseInChat = navController::openChatWithImage,
                            benchmark = true
                        )
                    }

                    composable(Routes.IMAGE_STUDIO_IN_CHAT) { entry ->
                        val room = remember(entry) {
                            navController.previousBackStackEntry?.takeIf {
                                Routes.isVoiceRoomOwner(it.destination.route)
                            }
                        }
                        if (room == null) {
                            LaunchedEffect(entry) { navController.popBackStack() }
                        } else {
                            val repeat by entry.savedStateHandle.getStateFlow<String?>(STUDIO_REPEAT, null)
                                .collectAsStateWithLifecycle()
                            val attach by entry.savedStateHandle.getStateFlow<String?>(STUDIO_ATTACH, null)
                                .collectAsStateWithLifecycle()
                            val wallpaper by entry.savedStateHandle.getStateFlow<String?>(STUDIO_WALLPAPER, null)
                                .collectAsStateWithLifecycle()
                            val sendToRoom: (String, String) -> Unit = { key, id ->
                                if (navController.currentBackStackEntry == entry) {
                                    room.savedStateHandle[key] = id
                                    navController.popBackStack()
                                }
                            }
                            LaunchedEffect(attach, wallpaper) {
                                wallpaper?.let {
                                    entry.savedStateHandle.set<String?>(STUDIO_WALLPAPER, null)
                                    sendToRoom(CHAT_WALLPAPER_IMAGE, it)
                                } ?: attach?.let {
                                    entry.savedStateHandle.set<String?>(STUDIO_ATTACH, null)
                                    sendToRoom(CHAT_IMAGE, it)
                                }
                            }
                            val canSetWallpaper = room.savedStateHandle.get<Boolean>(STUDIO_CAN_SET_WALLPAPER) == true
                            ImageStudioScreen(
                                onBack = { navController.popBackStack() },
                                onOpenStorage = { navController.navigate(Routes.STORAGE) { launchSingleTop = true } },
                                onGallery = {
                                    entry.savedStateHandle[STUDIO_CAN_SET_WALLPAPER] = canSetWallpaper
                                    navController.navigate(Routes.IMAGE_GALLERY)
                                },
                                onUseInChat = { sendToRoom(CHAT_IMAGE, it) },
                                fromChat = true,
                                onSetAsBackground = if (canSetWallpaper) {
                                    { id -> sendToRoom(CHAT_WALLPAPER_IMAGE, id) }
                                } else null,
                                initialImageId = repeat,
                                onRepeatConsumed = { entry.savedStateHandle.set<String?>(STUDIO_REPEAT, null) }
                            )
                        }
                    }

                    composable(Routes.IMAGE_GALLERY) { entry ->
                        val owner = remember(entry) { navController.previousBackStackEntry }
                        val inChat = owner?.destination?.route == Routes.IMAGE_STUDIO_IN_CHAT
                        val canRepeat = owner?.destination?.route in setOf(Routes.IMAGE_STUDIO, Routes.IMAGE_STUDIO_WITH_MODEL) || inChat
                        val returnResult: (String, String) -> Unit = { key, id ->
                            if (navController.currentBackStackEntry == entry && owner != null) {
                                owner.savedStateHandle[key] = id
                                navController.popBackStack()
                            }
                        }
                        ImageGalleryScreen(
                            onBack = { navController.popBackStack() },
                            onRegenerate = { id ->
                                if (canRepeat) returnResult(STUDIO_REPEAT, id)
                                else {
                                    navController.navigate(Routes.IMAGE_STUDIO)
                                    navController.currentBackStackEntry?.savedStateHandle?.set(STUDIO_REPEAT, id)
                                }
                            },
                            onUseInChat = { id ->
                                if (inChat) returnResult(STUDIO_ATTACH, id)
                                else navController.openChatWithImage(id)
                            },
                            onSetAsBackground = if (inChat && owner?.savedStateHandle?.get<Boolean>(STUDIO_CAN_SET_WALLPAPER) == true) {
                                { id -> returnResult(STUDIO_WALLPAPER, id) }
                            } else null
                        )
                    }
                }

                composable(Routes.DEVICE_INFO) {
                    DeviceInfoScreen(
                        onBack = { navController.popBackStack() },
                        onBrowseModels = {
                            // Drop Device Info so returning to Settings doesn't restore
                            // this pushed screen (it was intentionally left).
                            navController.popBackStack(Routes.SETTINGS, inclusive = false)
                            navController.navigateToTab(Routes.MODELS)
                        }
                    )
                }

                composable(
                    route = Routes.APP_SERVER_WITH_PREF,
                    arguments = listOf(navArgument("preferredFile") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    })
                ) { entry ->
                    val appLockEnabled by appLockManager.enabled.collectAsStateWithLifecycle()
                    val openClientSetup by entry.savedStateHandle
                        .getStateFlow(SERVER_OPEN_CLIENT_SETUP, false).collectAsStateWithLifecycle()
                    AppServerScreen(
                        onOpenGuide = { navController.navigate(Routes.SERVER_GUIDE) { launchSingleTop = true } },
                        openClientSetupRequest = openClientSetup,
                        onClientSetupOpened = { entry.savedStateHandle[SERVER_OPEN_CLIENT_SETUP] = false },
                        allowStartAd = !appLockEnabled,
                        preferredPath = entry.arguments?.getString("preferredFile"),
                        onBack = { navController.popBackStack() },
                        onBrowseModels = {
                            navController.popBackStack()
                            navController.navigateToTab(Routes.MODELS)
                        }
                    )
                }

                composable(Routes.SERVER_GUIDE) {
                    val state by AppServerController.state.collectAsStateWithLifecycle()
                    val serving = state as? ServerState.Running
                    ServerGuideScreen(
                        onBack = { navController.popBackStack() },
                        baseUrl = serving?.baseUrl,
                        modelId = serving?.modelId,
                        access = serving?.access,
                        onOpenClientSetup = {
                            // Reuse the exact previous entry: no new session, no lost setup state.
                            navController.previousBackStackEntry
                                ?.takeIf { it.destination.route == Routes.APP_SERVER_WITH_PREF }
                                ?.savedStateHandle?.set(SERVER_OPEN_CLIENT_SETUP, true)
                            navController.popBackStack()
                        },
                    )
                }

                composable(Routes.BENCHMARK) {
                    BenchmarkScreen(
                        onBack = { navController.popBackStack() },
                        onImageBenchmark = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
                            { navController.navigate(Routes.IMAGE_BENCHMARK) }
                        } else null
                    )
                }

                composable(Routes.STORAGE) {
                    StorageScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.PRIVACY) {
                    DeepLinkScreen(
                        title = stringResource(R.string.settings_privacy),
                        url = "https://vengateshk18.github.io/TinyModels/privacy.html",
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.SECURITY) {
                    DeepLinkScreen(
                        title = stringResource(R.string.settings_security),
                        url = "https://vengateshk18.github.io/TinyModels/security.html",
                        onBack = { navController.popBackStack() }
                    )
                }
            } }
        }
    } }
}

/**
 * Switches to a bottom-nav tab the same way the bar does: pops the stack up to
 * the start destination (saving/restoring tab state) so cross-tab jumps never
 * leave a stray destination that breaks subsequent tab taps.
 */
private fun NavHostController.navigateToTab(route: String) {
    val startDest = graph.findStartDestination().id
    navigate(route) {
        popUpTo(startDest) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

private fun NavHostController.openTabRoot(route: String) {
    if (currentDestination?.route == route) return
    navigateToTab(route)
    if (currentDestination?.route != route) popBackStack(route, inclusive = false)
}

private data class BottomNavItem(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

private val bottomNavItems = listOf(
    BottomNavItem(Routes.HOME, R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    BottomNavItem(Routes.CHAT, R.string.nav_chat, Icons.Outlined.Chat, Icons.Filled.Chat),
    BottomNavItem(Routes.MODELS, R.string.nav_models, Icons.Outlined.Download, Icons.Filled.Download),
    BottomNavItem(Routes.GAMES, R.string.games_title, Icons.Outlined.SportsEsports, Icons.Filled.SportsEsports),
    BottomNavItem(Routes.DISCOVER, R.string.discover_title, Icons.Outlined.Explore, Icons.Filled.Explore)
)

/**
 * Bottom-bar tab icon with a selection animation: the icon cross-fades between
 * its outlined and filled variants while doing a small springy pop, so tab
 * switches feel alive instead of snapping between static glyphs.
 */
@Composable
private fun AnimatedNavIcon(
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    label: String
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.18f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "navIconScale"
    )
    // Unmistakable swing every time a tab is selected: snap tilted, spring back.
    val wiggle = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        if (selected) {
            wiggle.snapTo(-16f)
            wiggle.animateTo(
                0f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
    }
    AnimatedContent(
        targetState = selected,
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
        label = "navIconSwap"
    ) { isSelected ->
        Icon(
            imageVector = if (isSelected) selectedIcon else unselectedIcon,
            contentDescription = label,
            modifier = Modifier
                .scale(scale)
                .rotate(wiggle.value)
        )
    }
}


private fun NavHostController.openChatWithImage(id: String) {
    navigate(Routes.chatRoom(ChatListViewModel.NEW_CHAT_SENTINEL))
    currentBackStackEntry?.savedStateHandle?.set(CHAT_IMAGE, id)
}

@Composable
private fun ChatRoomImageEntry(navController: NavHostController, entry: NavBackStackEntry, chatWallpaper: ChatWallpaper) {
    val image by entry.savedStateHandle.getStateFlow<String?>(CHAT_IMAGE, null).collectAsStateWithLifecycle()
    val custom by entry.savedStateHandle.getStateFlow<String?>(CHAT_WALLPAPER_IMAGE, null).collectAsStateWithLifecycle()
    val document by entry.savedStateHandle.getStateFlow<String?>(CHAT_DOCUMENT, null).collectAsStateWithLifecycle()
    val question by entry.savedStateHandle.getStateFlow<String?>(CHAT_QUESTION, null).collectAsStateWithLifecycle()
    ChatRoomScreen(
        documentId = document,
        onDocumentConsumed = { entry.savedStateHandle.set<String?>(CHAT_DOCUMENT, null) },
        question = question,
        onQuestionConsumed = { entry.savedStateHandle.set<String?>(CHAT_QUESTION, null) },
        chatWallpaper = chatWallpaper,
        onBack = { navController.popBackStack() },
        onVoiceMode = { navController.navigate(Routes.VOICE_MODE_IN_CHAT) { launchSingleTop = true } },
        onBrowseModels = { navController.navigateToTab(Routes.MODELS) },
        onOpenTools = { navController.navigate(Routes.CHAT_TOOLS_IN_CHAT) { launchSingleTop = true } },
        onImageStudio = if (BuildConfig.IMAGE_STUDIO_PREVIEW) {
            { savedRoom ->
                entry.savedStateHandle[STUDIO_CAN_SET_WALLPAPER] = savedRoom
                navController.navigate(Routes.IMAGE_STUDIO_IN_CHAT) { launchSingleTop = true }
            }
        } else null,
        generatedImageId = image,
        generatedWallpaperId = custom,
        onGeneratedImageConsumed = { entry.savedStateHandle.set<String?>(CHAT_IMAGE, null) },
        onGeneratedWallpaperConsumed = { entry.savedStateHandle.set<String?>(CHAT_WALLPAPER_IMAGE, null) }
    )
}
