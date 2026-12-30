package com.ai.tinymodels.feature.web

/** Why a page is not on screen. */
internal enum class PageFailure { OFFLINE, UNREACHABLE, NOT_FOUND, SERVER, UNSAFE, CRASHED }
/** A link that leads to a file, not a page. */
internal data class LinkFile(val url: String, val name: String, val bytes: Long?)

/** One web page as pure state, so loading, offline and error screens can be tested without a browser. */
internal data class PageState(
    val url: String,
    val title: String = "",
    val progress: Int = 0,
    val loading: Boolean = true,
    /** A page has been drawn and can be looked at. */
    val shown: Boolean = false,
    val failure: PageFailure? = null,
    val file: LinkFile? = null,
    /** An error answer for an address whose start has not been reported yet. */
    private val answer: Pair<String, PageFailure>? = null,
    /** Tries left after being offline. A phone says it is online some seconds before the internet works. */
    private val triesLeft: Int = 0,
) {
    /** Android reports an error answer before the start of the page it belongs to, so that answer is kept. */
    fun started(url: String): PageState {
        val failed = answer?.takeIf { it.first == url }?.second
        return copy(url = url, progress = 0, loading = failed == null, failure = failed, file = null, answer = null)
    }

    /** The same address again, forgetting why it failed. */
    fun retried() = copy(answer = null).started(url)
    fun progressed(percent: Int) = copy(progress = percent.coerceIn(0, 100))
    fun drawn() = if (failure == null && file == null) copy(shown = true) else this
    fun finished() = copy(loading = false, progress = 100, shown = shown || (failure == null && file == null),
        triesLeft = if (failure == null) 0 else triesLeft)

    /** Until a page names itself, the browser reports its address; that is no title. */
    fun titled(text: String?): PageState {
        val name = text?.trim().orEmpty()
        val address = "://" in name || (linkHost(url).isNotEmpty() && name.removePrefix("www.").startsWith(linkHost(url)))
        return if (name.isEmpty() || address || failure != null) this else copy(title = name)
    }

    fun failed(kind: PageFailure): PageState {
        val stillWaiting = kind == PageFailure.UNREACHABLE && triesLeft > 0
        return copy(
            loading = false, failure = if (stillWaiting) PageFailure.OFFLINE else kind, file = null,
            triesLeft = if (kind == PageFailure.OFFLINE) TRIES_ONLINE else if (stillWaiting) triesLeft - 1 else 0,
        )
    }

    /** 401, 403, 429 and 503 often carry a sign-in or "are you human" page, so those stay visible. */
    fun answered(status: Int, address: String = url) = when (status) {
        404, 410 -> failed(PageFailure.NOT_FOUND).copy(answer = address to PageFailure.NOT_FOUND)
        503 -> this
        in 500..599 -> failed(PageFailure.SERVER).copy(answer = address to PageFailure.SERVER)
        else -> this
    }

    fun offered(file: LinkFile) = copy(loading = false, failure = null, file = file)
    fun backToPage() = copy(file = null)
    val retryDelayMs: Long get() = if (triesLeft == TRIES_ONLINE) 0 else 3_000
    fun retriesWhen(online: Boolean) = online && failure == PageFailure.OFFLINE
}

/** [errorCode] is one of WebViewClient's ERROR_ numbers. */
internal fun pageFailure(errorCode: Int, online: Boolean): PageFailure = when {
    errorCode == FAILED_SSL || errorCode == UNSAFE -> PageFailure.UNSAFE
    !online -> PageFailure.OFFLINE
    else -> PageFailure.UNREACHABLE
}

private const val TRIES_ONLINE = 5
private const val FAILED_SSL = -11
private const val UNSAFE = -16
