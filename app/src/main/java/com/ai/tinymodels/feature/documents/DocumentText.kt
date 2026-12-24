package com.ai.tinymodels.feature.documents

import android.content.res.Resources
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.documents.DocumentProblem

/** What went wrong and what the user can do about it. */
internal val DocumentProblem.message: Int
    get() = when (this) {
        DocumentProblem.UNSUPPORTED -> R.string.documents_error_unsupported
        DocumentProblem.OLD_OFFICE -> R.string.documents_error_old_office
        DocumentProblem.PROTECTED -> R.string.documents_error_protected
        DocumentProblem.DAMAGED -> R.string.documents_error_damaged
        DocumentProblem.EMPTY -> R.string.documents_error_empty
        DocumentProblem.NO_TEXT_LAYER -> R.string.documents_error_scan
        DocumentProblem.NOT_TEXT -> R.string.documents_error_not_text
        DocumentProblem.TOO_LARGE -> R.string.documents_error_too_large
        DocumentProblem.NO_SPACE -> R.string.documents_error_no_space
        DocumentProblem.FAILED -> R.string.documents_error_failed
    }

/** "page:3" in the user's language. */
internal fun Resources.documentPlace(place: String?): String {
    val value = place?.substringAfter(':') ?: return ""
    return when (place.substringBefore(':')) {
        "page" -> getString(R.string.documents_place_page, value)
        "slide" -> getString(R.string.documents_place_slide, value)
        "sheet" -> getString(R.string.documents_place_sheet, value)
        else -> value
    }
}
