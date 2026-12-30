package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.feature.models.downloaded.friendlyPictureName
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ai.tinymodels.core.imagegen.ImageModelManifest

@Composable
internal fun studioModelDisplayName(model: ImageModelManifest): String =
    model.displayName?.let(::friendlyPictureName) ?: stringResource(model.displayNameRes)
