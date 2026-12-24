package com.ai.tinymodels.feature.imagegen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.common.openSupportEmail
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared by the Studio result and Gallery detail. No content URI or prompt crosses this API. */
@Composable
internal fun ImageReportButton(
    modelId: String,
    modifier: Modifier = Modifier,
    transport: ImageReportTransport? = null,
    openEmailComposer: ((String) -> Boolean)? = null,
) {
    val context = LocalContext.current
    val reports = remember(transport, context.applicationContext) {
        transport ?: configuredImageReportTransport(context.applicationContext)
    }
    // Debug preview uses email; Play-enabled production and injected tests use the in-app form.
    val emailOnly = reports == null
    val emailSubject = stringResource(R.string.image_report_email_subject)
    val scope = rememberCoroutineScope()
    var open by rememberSaveable(modelId) { mutableStateOf(false) }
    var selected by rememberSaveable(modelId) { mutableStateOf<String?>(null) }
    var sent by rememberSaveable(modelId) { mutableStateOf(false) }
    var failed by rememberSaveable(modelId) { mutableStateOf(false) }
    var emailUnavailable by rememberSaveable(modelId) { mutableStateOf(false) }
    var token by rememberSaveable(modelId) { mutableStateOf("") }
    var sending by remember(modelId) { mutableStateOf(false) }
    val composeEmail = {
        val opened = openEmailComposer?.invoke(emailSubject) ?: openSupportEmail(context, emailSubject)
        // Opening an email draft does not send it.
        emailUnavailable = !opened
    }
    TextButton(modifier = modifier.testTag("image-report-open"), onClick = {
        if (emailOnly) {
            composeEmail()
            return@TextButton
        }
        selected = null
        sent = false
        failed = false
        emailUnavailable = false
        token = UUID.randomUUID().toString()
        open = true
    }) {
        Icon(Icons.Outlined.Flag, contentDescription = null)
        Text(stringResource(R.string.image_report_title), Modifier.padding(start = 6.dp))
    }
    if (emailOnly) {
        if (emailUnavailable) ImageReportEmailUnavailable()
        return
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { if (!sending) open = false },
        title = { Text(stringResource(R.string.image_report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    sent -> Text(stringResource(R.string.image_report_sent), Modifier.testTag("image-report-received"))
                    else -> {
                        Text(stringResource(R.string.image_report_privacy))
                        Column(Modifier.selectableGroup()) {
                            ImageReportCategory.entries.forEach { reason ->
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .testTag("image-report-category-" + reason.wireName).selectable(
                                        selected = selected == reason.name, enabled = !sending,
                                        role = Role.RadioButton, onClick = {
                                            if (selected != reason.name) {
                                                token = UUID.randomUUID().toString()
                                                selected = reason.name
                                                failed = false
                                                emailUnavailable = false
                                            }
                                        },
                                    ), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = selected == reason.name, onClick = null, enabled = !sending)
                                    val label = when (reason) {
                                        ImageReportCategory.SEXUAL -> R.string.image_report_sexual
                                        ImageReportCategory.VIOLENT -> R.string.image_report_violent
                                        ImageReportCategory.HARMFUL -> R.string.image_report_harmful
                                        ImageReportCategory.OTHER -> R.string.image_report_other
                                    }
                                    Text(stringResource(label), Modifier.padding(start = 12.dp))
                                }
                            }
                        }
                        if (failed) Text(
                            stringResource(R.string.image_report_failed),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (!sent && !sending && failed) {
                    Text(
                        stringResource(R.string.image_report_email_hint),
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        modifier = Modifier.testTag("image-report-email"),
                        onClick = composeEmail,
                    ) { Text(stringResource(R.string.image_report_email_action)) }
                    if (emailUnavailable) ImageReportEmailUnavailable()
                }
            }
        },
        confirmButton = {
            if (sent) {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.common_close)) }
            } else {
                TextButton(
                    modifier = Modifier.testTag("image-report-confirm"),
                    enabled = selected != null && !sending,
                    onClick = {
                        if (sending) return@TextButton
                        val reason = ImageReportCategory.entries.firstOrNull { it.name == selected } ?: return@TextButton
                        sending = true
                        failed = false
                        val id = UUID.fromString(token)
                        val publicModelId = ImageModelCatalog.find(modelId)?.id ?: "unknown"
                        scope.launch {
                            try {
                                sent = withContext(Dispatchers.IO) {
                                    reports?.submit(ImageContentReport(id, reason, publicModelId, BuildConfig.VERSION_NAME)) == true
                                }
                                failed = !sent
                            } finally {
                                sending = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(if (sending) R.string.image_report_sending else if (failed)
                        R.string.common_retry else R.string.image_report_send))
                }
            }
        },
        dismissButton = {
            if (!sent) TextButton(enabled = !sending, onClick = { open = false }) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun ImageReportEmailUnavailable() {
    SelectionContainer {
        Text(
            stringResource(R.string.support_email_no_app, TinyConstants.SUPPORT_EMAIL),
            modifier = Modifier.testTag("image-report-email-unavailable")
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
