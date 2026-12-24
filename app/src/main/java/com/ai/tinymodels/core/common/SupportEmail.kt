package com.ai.tinymodels.core.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Only prepares a subject-only email to support. The user decides whether to send it. */
internal fun supportEmailIntent(subject: String): Intent =
    Intent(Intent.ACTION_SENDTO, Uri.parse(TinyConstants.SUPPORT_EMAIL_ADDRESS))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** True means Android opened a composer, never that an email was delivered. */
internal fun openSupportEmail(context: Context, subject: String): Boolean = try {
    context.startActivity(supportEmailIntent(subject))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
