package com.ai.tinymodels.feature.onboarding

import androidx.annotation.StringRes
import com.ai.tinymodels.R

/**
 * Illustration shown on an intro page. Kept as an enum so pages cannot
 * reference an art variant that has no drawing.
 */
enum class OnboardingArt { PRIVACY, ASK, CREATE, PLAY, START }

/** One page of the first-run intro. Copy lives in `strings_home.xml`. */
data class OnboardingPage(
    val id: String,
    @param:StringRes @get:StringRes val titleRes: Int,
    @param:StringRes @get:StringRes val bodyRes: Int,
    val art: OnboardingArt
)

/**
 * The first-run tour: five pages at most. Copy rule: only describe features that actually ship.
 */
object OnboardingPages {
    val pages: List<OnboardingPage> = listOf(
        OnboardingPage("private", R.string.onboarding_privacy_title, R.string.onboarding_privacy_body, OnboardingArt.PRIVACY),
        OnboardingPage("ask", R.string.onboarding_ask_title, R.string.onboarding_ask_body, OnboardingArt.ASK),
        OnboardingPage("create", R.string.onboarding_create_title, R.string.onboarding_create_body, OnboardingArt.CREATE),
        OnboardingPage("play", R.string.onboarding_play_title, R.string.onboarding_play_body, OnboardingArt.PLAY),
        OnboardingPage("start", R.string.onboarding_start_title, R.string.onboarding_start_body, OnboardingArt.START)
    )

    /** Leaves out what this build does not have. */
    fun shown(imageStudio: Boolean): List<OnboardingPage> = pages.filter { imageStudio || it.art != OnboardingArt.CREATE }
}
