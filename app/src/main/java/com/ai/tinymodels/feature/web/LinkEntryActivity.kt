package com.ai.tinymodels.feature.web

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.startup.appEntryIntent

/**
 * Receives links and shared text from other apps and passes them to the one running app. It shows nothing
 * itself: opening the main screen directly would put a second copy of the app inside the other app.
 */
class LinkEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.dataString ?: linkIn(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
        if (link == null || appPage(link) == null) {
            Toast.makeText(this, R.string.links_none, Toast.LENGTH_SHORT).show()
        } else {
            startActivity(
                appEntryIntent(this).setAction(ACTION).putExtra(LINK, link)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
        finish()
    }

    internal companion object {
        private const val ACTION = "com.ai.tinymodels.action.OPEN_LINK"
        private const val LINK = "link"

        /** Checked again here, because any app can start the main screen. */
        fun page(intent: Intent?): AppPage? = intent?.takeIf { it.action == ACTION }?.getStringExtra(LINK)?.let(::appPage)
    }
}
