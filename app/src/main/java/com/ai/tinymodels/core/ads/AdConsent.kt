package com.ai.tinymodels.core.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ai.tinymodels.BuildConfig
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
internal fun rememberAdConsent(eligible: Boolean): Boolean = rememberAllowedAdGate(eligible) != null

@Composable
internal fun rememberAllowedAdGate(eligible: Boolean): AdConsentGate? {
    if (!rememberAdsEnabled()) return null
    val activity = LocalContext.current.findAdActivity() ?: return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session = activity.consentSession() ?: return null
    // A paused placement must still observe revocation and release its creative.
    val stage by session.gate.state.collectAsState()
    val lifecycleState by lifecycle.currentStateAsState()

    LaunchedEffect(activity, lifecycle, eligible, stage, lifecycleState) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            session.advance(activity, eligible, lifecycle.currentState == Lifecycle.State.RESUMED)
        }
    }

    return session.gate.takeIf { eligible && stage.canRequestAds }
}

@Composable
internal fun rememberAdPrivacyOptions(onUnavailable: () -> Unit): (() -> Unit)? {
    if (!rememberAdsEnabled()) return null
    val activity = LocalContext.current.findAdActivity() ?: return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session = activity.consentSession() ?: return null
    val required by session.privacyOptionsRequired.collectAsStateWithLifecycle()
    if (!required) return null

    return {
        if (!activity.isFinishing && !activity.isDestroyed &&
            lifecycle.currentState == Lifecycle.State.RESUMED
        ) {
            if (DebugAds.enabled(activity)) session.showPrivacyOptions(activity, onUnavailable)
        }
    }
}

// The activity's store survives configuration changes, not a new launch or process death.
// All destinations share this gate, but the session never holds the presenting Activity.
@Composable
private fun Activity.consentSession(): AdConsentSession? {
    val owner = this as? ViewModelStoreOwner ?: return null
    val app = applicationContext
    return viewModel(viewModelStoreOwner = owner) { AdConsentSession(app) }
}

internal tailrec fun Context.findAdActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findAdActivity()
    else -> null
}

private class AdConsentSession(private val appContext: Context) : ViewModel() {
    val gate = AdConsentGate { DebugAds.enabled(appContext) }
    val privacyOptionsRequired = MutableStateFlow(false)
    private val information by lazy { UserMessagingPlatform.getConsentInformation(appContext) }
    private var preparedForm: ConsentForm? = null

    fun advance(activity: Activity, eligible: Boolean, resumed: Boolean) {
        try {
            when (gate.nextAction(eligible, resumed)) {
                AdConsentAction.Update -> updateInformation(activity)
                AdConsentAction.LoadForm -> loadConsentForm()
                AdConsentAction.ShowForm -> showConsentForm(activity)
                null -> Unit
            }
        } catch (_: RuntimeException) {
            gate.failed()
        }
    }

    private fun updateInformation(activity: Activity) {
        information.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                // The response belongs to the launch, even if the initiating host rotated.
                updatePrivacyOptionsRequirement()
                gate.infoUpdated(
                    formRequired = information.consentStatus == ConsentInformation.ConsentStatus.REQUIRED,
                    canRequestAds = information.canRequestAds()
                )
                if (!gate.state.value.canRequestAds) clearCachedReplayAd()
            },
            { error ->
                if (BuildConfig.DEBUG) Log.d("TinyModelsAds", "Consent update failed: ${error.errorCode} ${error.message}")
                updatePrivacyOptionsRequirement()
                val retryMs = gate.updateFailed(
                    canRequestAds = information.canRequestAds(),
                    transient = error.errorCode == FormError.ErrorCode.INTERNET_ERROR ||
                        error.errorCode == FormError.ErrorCode.TIME_OUT ||
                        error.errorCode == FormError.ErrorCode.INTERNAL_ERROR
                )
                if (!gate.state.value.canRequestAds) clearCachedReplayAd()
                val pending = gate.state.value
                if (retryMs != null) viewModelScope.launch {
                    delay(retryMs)
                    // This only re-arms the gate. A resumed, eligible host starts the request.
                    if (gate.state.value === pending) gate.retryDue()
                }
            }
        )
        // UMP restores the prior session synchronously. Never use an app-cached flag.
        updatePrivacyOptionsRequirement()
        gate.previousSession(information.canRequestAds())
    }

    private fun loadConsentForm() {
        if (!information.isConsentFormAvailable) {
            gate.failed()
            return
        }
        UserMessagingPlatform.loadConsentForm(
            appContext,
            { form ->
                if (gate.state.value == AdConsentStage.LoadingForm) {
                    preparedForm = form
                    gate.formLoaded()
                }
            },
            {
                if (gate.state.value == AdConsentStage.LoadingForm) gate.failed()
            }
        )
    }

    private fun showConsentForm(activity: Activity) {
        val form = checkNotNull(preparedForm)
        preparedForm = null
        form.show(activity) { error ->
            finishForm(success = error == null)
        }
    }

    fun showPrivacyOptions(activity: Activity, onUnavailable: () -> Unit) {
        if (!gate.beginPrivacyOptions()) {
            onUnavailable()
            return
        }
        preparedForm = null
        clearCachedReplayAd()
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
                finishForm(success = error == null)
                if (error != null) onUnavailable()
            }
        } catch (_: RuntimeException) {
            finishForm(success = false)
            onUnavailable()
        }
    }

    private fun finishForm(success: Boolean) {
        if (success) updatePrivacyOptionsRequirement()
        gate.formFinished(canRequestAds = success && information.canRequestAds())
    }

    private fun updatePrivacyOptionsRequirement() {
        privacyOptionsRequired.value = information.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }
}
