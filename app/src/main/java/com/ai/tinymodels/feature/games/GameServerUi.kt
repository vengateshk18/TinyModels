package com.ai.tinymodels.feature.games

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.data.games.managesGameModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerDispatch

internal data class GameServerUi(val managed: Boolean, val file: DownloadedModelFile?)

@Composable
internal fun currentGameServer(): GameServerUi {
    val server by AppServerController.state.collectAsStateWithLifecycle()
    val route by ServerDispatch.state.collectAsStateWithLifecycle()
    return GameServerUi(server.managesGameModel() || route != null, route?.model?.file)
}

@Composable
internal fun GameScreenTitle(title: Int) {
    Text(stringResource(title), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun GameQueueNotice(onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.games_server_waiting),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
        }
    }
}
