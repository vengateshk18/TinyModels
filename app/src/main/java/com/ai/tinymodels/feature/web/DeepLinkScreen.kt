package com.ai.tinymodels.feature.web

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Intent
import android.net.http.SslError
import android.os.Bundle
import android.os.Parcel
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the browser's history when the phone turns, since Android then builds a new browser. */
private class PageHolder(val saved: Bundle?, val address: String? = null) {
    var view: WebView? = null

    /** The address that failed, if any. Restoring a failed page would bring back the browser's own error page. */
    var failed: String? = null
}

private const val FAILED_ADDRESS = "failed_address"
private const val MAX_SAVED_BYTES = 200_000

private val PageHolderSaver = Saver<PageHolder, Bundle>(
    save = { holder ->
        val state = Bundle()
        holder.failed?.let { return@Saver Bundle().apply { putString(FAILED_ADDRESS, it) } }
        holder.view?.saveState(state)
        // Android closes an app that saves too much; a very long history is not worth that.
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        val fits = parcel.dataSize() < MAX_SAVED_BYTES
        parcel.recycle()
        if (fits) state else Bundle()
    },
    restore = { saved ->
        val failed = saved.getString(FAILED_ADDRESS)
        if (failed != null) PageHolder(null, failed) else PageHolder(saved.takeUnless(Bundle::isEmpty))
    },
)

/**
 * The only screen that shows web pages. Every link in the app arrives here through [LocalLinkOpener],
 * so the title, loading, offline and error screens, file links and turning the phone are handled once.
 * A fixed [title] is used for the app's own pages; other pages show the name they give themselves.
 */
@Composable
fun DeepLinkScreen(url: String, onBack: () -> Unit, title: String? = null, viewModel: DeepLinkViewModel = hiltViewModel()) {
    val online by viewModel.online.collectAsStateWithLifecycle()
    val holder = rememberSaveable(url, saver = PageHolderSaver) { PageHolder(null) }
    var savedTitle by rememberSaveable(url) { mutableStateOf("") }
    var page by remember(url) { mutableStateOf(PageState(holder.address ?: url, savedTitle)) }
    var canGoBack by remember(url) { mutableStateOf(false) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    var saving by remember(page.file) { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(page.title) { savedTitle = page.title }
    SideEffect { holder.failed = page.url.takeIf { page.failure != null } }
    fun reload() {
        val view = holder.view
        val target = page.url
        page = page.retried()
        if (view == null) attempt++ else view.loadUrl(target)
    }
    // The bar may already show the file's address, so it goes back to the page that is really open.
    fun leaveFile() { page = page.backToPage().copy(url = holder.view?.url ?: page.url) }
    LaunchedEffect(online, page.failure) {
        if (page.retriesWhen(online)) {
            delay(page.retryDelayMs)
            reload()
        }
    }
    BackHandler(enabled = canGoBack || (page.file != null && page.shown)) {
        if (page.file != null && page.shown) leaveFile() else holder.view?.goBack()
    }
    LifecycleResumeEffect(holder) {
        holder.view?.onResume()
        onPauseOrDispose { holder.view?.onPause() }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { PageBar(title ?: page.title, page.url, onClose = onBack, onReload = ::reload) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (page.failure != PageFailure.CRASHED) key(url, attempt) {
                WebPage(
                    url = page.url, holder = holder, restore = attempt == 0, online = online,
                    page = { page }, onPage = { page = it }, onHistory = { canGoBack = it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val file = page.file
            val failure = page.failure
            when {
                file != null -> PageMessage(TinyMood.POINTING, stringResource(R.string.link_file_title), file.name +
                    file.bytes?.let { "\n" + Formatters.formatBytes(it, LocalResources.current) }.orEmpty()) {
                    when (saving) {
                        null -> Button(onClick = { viewModel.save(file) { saving = it } }) { Text(stringResource(R.string.link_file_save)) }
                        true -> Text(stringResource(R.string.link_file_saving), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        false -> Text(stringResource(R.string.link_file_failed), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    }
                    if (page.shown) TextButton(onClick = { leaveFile() }) { Text(stringResource(R.string.link_back_to_page)) }
                }
                failure != null -> PageMessage(failure.mood, stringResource(failure.title), stringResource(failure.message)) {
                    Button(onClick = ::reload) { Text(stringResource(R.string.state_error_retry)) }
                }
                !page.shown -> PageMessage(TinyMood.CURIOUS, stringResource(R.string.link_opening, linkHost(page.url)), null)
            }
            AnimatedVisibility(page.loading, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxWidth()) {
                LinearProgressIndicator(progress = { page.progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private val PageFailure.mood: TinyMood
    get() = when (this) {
        PageFailure.OFFLINE -> TinyMood.SLEEPY
        PageFailure.UNSAFE -> TinyMood.WORRIED
        else -> TinyMood.CONFUSED
    }

@get:StringRes
private val PageFailure.title: Int
    get() = when (this) {
        PageFailure.OFFLINE -> R.string.state_offline_title
        PageFailure.UNREACHABLE -> R.string.link_unreachable_title
        PageFailure.NOT_FOUND -> R.string.link_not_found_title
        PageFailure.SERVER -> R.string.link_server_title
        PageFailure.UNSAFE -> R.string.link_unsafe_title
        PageFailure.CRASHED -> R.string.state_error_title
    }

@get:StringRes
private val PageFailure.message: Int
    get() = when (this) {
        PageFailure.OFFLINE -> R.string.link_offline_message
        PageFailure.UNREACHABLE -> R.string.link_unreachable_message
        PageFailure.NOT_FOUND -> R.string.link_not_found_message
        PageFailure.SERVER -> R.string.link_server_message
        PageFailure.UNSAFE -> R.string.link_unsafe_message
        PageFailure.CRASHED -> R.string.link_crashed_message
    }

/** The page's name and site. On a phone held sideways both share one short line. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageBar(title: String, url: String, onClose: () -> Unit, onReload: () -> Unit) {
    val low = LocalConfiguration.current.screenHeightDp < 480
    val site = linkHost(url)
    val name = title.ifBlank { site }
    TopAppBar(
        expandedHeight = if (low) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.common_close)) } },
        title = {
            if (low) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PageName(name, Modifier.weight(1f, fill = false))
                SiteName(site)
            } else Column {
                PageName(name)
                SiteName(site)
            }
        },
        actions = {
            IconButton(onClick = onReload) { Icon(Icons.Filled.Refresh, stringResource(R.string.link_reload)) }
            PageMenu(url, name)
        },
    )
}

@Composable
private fun PageName(name: String, modifier: Modifier = Modifier) =
    Text(name, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun SiteName(site: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Icon(Icons.Filled.Lock, null, Modifier.size(12.dp), tint = color)
    Text(site, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PageMenu(url: String, name: String) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    @Composable
    fun Item(icon: ImageVector, @StringRes label: Int, action: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null) }, onClick = { open = false; action() },
    )
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.link_more)) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            Item(Icons.Filled.Share, R.string.link_share) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, name)
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
            }
            Item(Icons.Filled.ContentCopy, R.string.link_copy) {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(name, url))) }
            }
            // Some sites, such as Google sign-in, refuse to work inside another app.
            Item(Icons.AutoMirrored.Filled.OpenInNew, R.string.link_browser) { openInBrowser(context, url) }
        }
    }
}

/** Tiny with a message, side by side when there is little height. It covers the page under it. */
@Composable
private fun PageMessage(mood: TinyMood, title: String, message: String?, actions: @Composable ColumnScope.() -> Unit = {}) {
    val words: @Composable ColumnScope.() -> Unit = {
        Text(title, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        actions()
    }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (maxHeight < 380.dp && maxWidth > maxHeight) Row(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Tiny(mood, Modifier.size(120.dp))
                Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally, words)
            } else Column(
                Modifier.verticalScroll(rememberScrollState()).widthIn(max = 460.dp).heightIn(min = 0.dp).padding(24.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                Tiny(mood, Modifier.size(140.dp))
                words()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPage(
    url: String, holder: PageHolder, restore: Boolean, online: Boolean,
    page: () -> PageState, onPage: (PageState) -> Unit, onHistory: (Boolean) -> Unit, modifier: Modifier,
) {
    val connected by rememberUpdatedState(online)
    val background = MaterialTheme.colorScheme.surface.toArgb()
    val context = LocalContext.current
    AndroidView(
        modifier = modifier,
        factory = {
            WebView(it).apply {
                holder.view = this
                setBackgroundColor(background)
                settings.apply {
                    // Most sites need scripts. They run in the browser's own box, with no way into the app or its files.
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    builtInZoomControls = true
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        val link = request.url.toString()
                        return when (val target = linkTarget(link)) {
                            is LinkTarget.Page -> (target.url != link && !link.startsWith("https:", ignoreCase = true)).also { if (it) view.loadUrl(target.url) }
                            // Only a tap may start another app, never the page itself.
                            is LinkTarget.App -> { if (request.hasGesture()) openOutside(context, target.url); true }
                            LinkTarget.Blocked -> true
                        }
                    }
                    override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) = onPage(page().started(url))
                    override fun onPageCommitVisible(view: WebView, url: String) = onPage(page().drawn())
                    override fun onPageFinished(view: WebView, url: String) = onPage(page().finished())
                    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = onHistory(view.canGoBack())
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) onPage(page().failed(pageFailure(error.errorCode, connected)))
                    }
                    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                        if (request.isForMainFrame) onPage(page().answered(response.statusCode, request.url.toString()))
                    }
                    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                        handler.cancel()
                        if (!page().shown || error.url.trimEnd('/') == page().url.trimEnd('/')) onPage(page().failed(PageFailure.UNSAFE))
                    }
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        // Without this answer Android would close the whole app with the page.
                        holder.view = null
                        onHistory(false)
                        onPage(page().failed(PageFailure.CRASHED))
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) = onPage(page().progressed(newProgress))
                    override fun onReceivedTitle(view: WebView, title: String?) = onPage(page().titled(title))
                }
                setDownloadListener { link, _, disposition, type, bytes ->
                    if (linkTarget(link) is LinkTarget.Page) {
                        onPage(page().offered(LinkFile(link, URLUtil.guessFileName(link, disposition, type), bytes.takeIf { it > 0 })))
                    }
                }
                val restored = restore && holder.saved?.let(::restoreState) != null
                if (!restored) loadUrl(url)
            }
        },
        onRelease = { view ->
            if (holder.view === view) holder.view = null
            view.destroy()
        },
    )
}
