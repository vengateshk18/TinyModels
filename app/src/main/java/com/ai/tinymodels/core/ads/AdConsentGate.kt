package com.ai.tinymodels.core.ads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AdConsentAction { Update, LoadForm, ShowForm }

internal sealed class AdConsentStage(val canRequestAds: Boolean = false) {
    class Initial(cached: Boolean = false) : AdConsentStage(cached)
    class Updating(cached: Boolean) : AdConsentStage(cached)
    class RetryPending(cached: Boolean) : AdConsentStage(cached)
    object NeedsForm : AdConsentStage()
    object LoadingForm : AdConsentStage()
    object FormReady : AdConsentStage()
    object ShowingForm : AdConsentStage()
    object ShowingPrivacyOptions : AdConsentStage()
    object ShowingPrivacyOptionsBeforeUpdate : AdConsentStage()
    object Allowed : AdConsentStage(true)
    object Blocked : AdConsentStage()
}

internal class AdConsentGate(private val adsEnabled: () -> Boolean = { true }) {
    private val stage = MutableStateFlow<AdConsentStage>(AdConsentStage.Initial())
    val state = stage.asStateFlow()
    private var retries = 0
    private val revision = MutableStateFlow(0L)
    val generation = revision.asStateFlow()

    fun isCurrent(token: Long) = adsEnabled() && stage.value.canRequestAds && token == revision.value

    fun nextAction(eligible: Boolean, resumed: Boolean): AdConsentAction? {
        if (!eligible || !resumed || !adsEnabled()) return null
        return when (val current = stage.value) {
            is AdConsentStage.Initial -> {
                stage.value = AdConsentStage.Updating(current.canRequestAds)
                AdConsentAction.Update
            }
            AdConsentStage.NeedsForm -> {
                stage.value = AdConsentStage.LoadingForm
                AdConsentAction.LoadForm
            }
            AdConsentStage.FormReady -> {
                stage.value = AdConsentStage.ShowingForm
                AdConsentAction.ShowForm
            }
            else -> null
        }
    }

    // UMP restores its own previous decision synchronously when the update starts.
    fun previousSession(canRequestAds: Boolean) {
        if (stage.value is AdConsentStage.Updating) {
            if (!canRequestAds && stage.value.canRequestAds) revision.value++
            stage.value = AdConsentStage.Updating(canRequestAds)
        }
    }

    fun updateFailed(canRequestAds: Boolean, transient: Boolean): Long? {
        if (stage.value !is AdConsentStage.Updating) return null
        if ((!canRequestAds || !transient) && stage.value.canRequestAds) revision.value++
        val delayMs = if (transient) RETRY_DELAYS_MS.getOrNull(retries) else null
        if (delayMs == null) {
            stage.value = permission(transient && canRequestAds)
        } else {
            retries++
            stage.value = AdConsentStage.RetryPending(canRequestAds)
        }
        return delayMs
    }

    fun retryDue() {
        val pending = stage.value as? AdConsentStage.RetryPending ?: return
        stage.value = AdConsentStage.Initial(pending.canRequestAds)
    }

    fun infoUpdated(formRequired: Boolean, canRequestAds: Boolean) {
        if (stage.value !is AdConsentStage.Updating) return
        if (formRequired || !canRequestAds) revision.value++
        stage.value = if (formRequired) AdConsentStage.NeedsForm else permission(canRequestAds)
    }

    fun formLoaded() {
        stage.value = AdConsentStage.FormReady
    }

    fun formFinished(canRequestAds: Boolean) {
        stage.value = if (stage.value == AdConsentStage.ShowingPrivacyOptionsBeforeUpdate) {
            AdConsentStage.Initial()
        } else {
            permission(canRequestAds)
        }
    }

    fun failed() {
        stage.value = AdConsentStage.Blocked
    }

    fun beginPrivacyOptions(): Boolean {
        stage.value = when (stage.value) {
            is AdConsentStage.Initial,
            is AdConsentStage.RetryPending -> AdConsentStage.ShowingPrivacyOptionsBeforeUpdate
            is AdConsentStage.Updating,
            AdConsentStage.ShowingForm,
            AdConsentStage.ShowingPrivacyOptions,
            AdConsentStage.ShowingPrivacyOptionsBeforeUpdate -> return false
            else -> AdConsentStage.ShowingPrivacyOptions
        }
        revision.value++
        return true
    }

    private fun permission(canRequestAds: Boolean) =
        if (canRequestAds) AdConsentStage.Allowed else AdConsentStage.Blocked

    private companion object {
        val RETRY_DELAYS_MS = longArrayOf(30_000L, 120_000L)
    }
}
