package com.ai.tinymodels.feature.server

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.ai.tinymodels.R

@Composable
internal fun serverAwareModelPicker(locked: Boolean, onOpen: () -> Unit): () -> Unit {
    val context = LocalContext.current
    return {
        if (locked) {
            Toast.makeText(context, R.string.server_model_switch_locked, Toast.LENGTH_SHORT).show()
        } else {
            onOpen()
        }
    }
}
