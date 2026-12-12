package com.ai.tinymodels.core.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.BuildConfig
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow

private val activitySessions = WeakHashMap<Activity, AdConsentSession>()
private val privacyOptionsRequired = MutableStateFlow(false)

@Composable
internal fun rememberAdConsent(eligible: Boolean): Boolean {
    val activity = LocalContext.current.findAdActivity() ?: return false
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session = remember(activity) { consentSession(activity) }
    val stage by session.gate.state.collectAsStateWithLifecycle()
    val lifecycleState by lifecycle.currentStateAsState()

    LaunchedEffect(activity, lifecycle, eligible, stage, lifecycleState) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            session.advance(activity, eligible, lifecycle.currentState == Lifecycle.State.RESUMED)
        }
    }

    return eligible && stage.canRequestAds
}

@Composable
internal fun rememberAdPrivacyOptions(onUnavailable: () -> Unit): (() -> Unit)? {
    val activity = LocalContext.current.findAdActivity() ?: return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val required by privacyOptionsRequired.collectAsStateWithLifecycle()
    if (!required) return null

    return {
        if (!activity.isFinishing && !activity.isDestroyed &&
            lifecycle.currentState == Lifecycle.State.RESUMED
        ) {
            consentSession(activity).showPrivacyOptions(activity, onUnavailable)
        }
    }
}

private fun consentSession(activity: Activity): AdConsentSession =
    activitySessions.getOrPut(activity) { AdConsentSession(activity.applicationContext) }

internal tailrec fun Context.findAdActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findAdActivity()
    else -> null
}

private class AdConsentSession(private val appContext: Context) {
    val gate = AdConsentGate()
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
                if (!activity.isDestroyed) {
                    updatePrivacyOptionsRequirement()
                    if (BuildConfig.DEBUG) Log.d("TinyModelsAds", "Consent updated: status=${information.consentStatus}, canRequestAds=${information.canRequestAds()}")
                    gate.infoUpdated(
                        formRequired = information.consentStatus == ConsentInformation.ConsentStatus.REQUIRED,
                        canRequestAds = information.canRequestAds()
                    )
                }
            },
            { error ->
                if (BuildConfig.DEBUG) Log.d("TinyModelsAds", "Consent update failed: ${error.errorCode} ${error.message}")
                gate.failed()
            }
        )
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
