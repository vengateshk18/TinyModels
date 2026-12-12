package com.ai.tinymodels.core.ads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AdConsentAction { Update, LoadForm, ShowForm }

internal enum class AdConsentStage {
    Initial,
    Updating,
    NeedsForm,
    LoadingForm,
    FormReady,
    ShowingForm,
    ShowingPrivacyOptions,
    ShowingPrivacyOptionsBeforeUpdate,
    Allowed,
    Blocked;

    val canRequestAds get() = this == Allowed
}

internal class AdConsentGate {
    private val stage = MutableStateFlow(AdConsentStage.Initial)
    val state = stage.asStateFlow()

    fun nextAction(eligible: Boolean, resumed: Boolean): AdConsentAction? {
        if (!eligible || !resumed) return null
        return when (stage.value) {
            AdConsentStage.Initial -> {
                stage.value = AdConsentStage.Updating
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

    fun infoUpdated(formRequired: Boolean, canRequestAds: Boolean) {
        stage.value = if (formRequired) AdConsentStage.NeedsForm else permission(canRequestAds)
    }

    fun formLoaded() {
        stage.value = AdConsentStage.FormReady
    }

    fun formFinished(canRequestAds: Boolean) {
        stage.value = if (stage.value == AdConsentStage.ShowingPrivacyOptionsBeforeUpdate) {
            AdConsentStage.Initial
        } else {
            permission(canRequestAds)
        }
    }

    fun failed() {
        stage.value = AdConsentStage.Blocked
    }

    fun beginPrivacyOptions(): Boolean {
        stage.value = when (stage.value) {
            AdConsentStage.Initial -> AdConsentStage.ShowingPrivacyOptionsBeforeUpdate
            AdConsentStage.Updating,
            AdConsentStage.ShowingForm,
            AdConsentStage.ShowingPrivacyOptions,
            AdConsentStage.ShowingPrivacyOptionsBeforeUpdate -> return false
            else -> AdConsentStage.ShowingPrivacyOptions
        }
        return true
    }

    private fun permission(canRequestAds: Boolean) =
        if (canRequestAds) AdConsentStage.Allowed else AdConsentStage.Blocked
}
