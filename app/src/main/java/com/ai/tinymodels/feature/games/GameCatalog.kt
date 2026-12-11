package com.ai.tinymodels.feature.games

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.feature.navigation.Routes

/** How each game is presented in the Games tab. */
internal enum class GameTile(val kind: GameKind, val title: Int, val description: Int, val icon: ImageVector) {
    XO(GameKind.XO, R.string.xo_game_name, R.string.xo_description, Icons.Filled.Tag),
    CONNECT_FOUR(GameKind.CONNECT_FOUR, R.string.c4_name, R.string.c4_description, Icons.Filled.ViewColumn),
    WORDS(GameKind.WORDS, R.string.words_name, R.string.words_description, Icons.Filled.Abc),
    RIDDLES(GameKind.RIDDLES, R.string.riddles_name, R.string.riddles_description, Icons.Filled.Psychology),
    TWENTY_QUESTIONS(GameKind.TWENTY_QUESTIONS, R.string.twenty_name, R.string.twenty_description, Icons.Filled.QuestionAnswer),
    PAPER_QUIZ(GameKind.PAPER_QUIZ, R.string.quiz_name, R.string.quiz_description, Icons.Filled.Quiz);

    companion object {
        fun of(kind: GameKind): GameTile = entries.first { it.kind == kind }
    }
}

internal fun GameKind.route(id: String = "new"): String = when (this) {
    GameKind.XO -> Routes.xoGame(id)
    else -> Routes.game(key, id)
}

private val PosterShape = CutCornerShape(topEnd = 24.dp, bottomStart = 12.dp)

/** Dark poster with the game's icon drifting on the right; XO keeps its drawn artwork. */
@Composable
internal fun GamePoster(tile: GameTile, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().clip(PosterShape).background(colors.inverseSurface)) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            if (tile == GameTile.XO) {
                XoPoster(Modifier.fillMaxHeight().fillMaxWidth(.42f).clipToBounds())
            } else {
                val drift = rememberInfiniteTransition(label = "Poster")
                val float by drift.animateFloat(-6f, 6f, infiniteRepeatable(tween(2_400, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse), label = "Poster float")
                val tilt by drift.animateFloat(-8f, 8f, infiniteRepeatable(tween(3_100, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse), label = "Poster tilt")
                Icon(tile.icon, null, Modifier.padding(end = 18.dp).size(96.dp)
                    .graphicsLayer { translationY = float * density; rotationZ = tilt },
                    tint = colors.inversePrimary.copy(alpha = .85f))
            }
        }
        Column(Modifier.fillMaxWidth(.62f).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(tile.title), color = colors.inverseOnSurface, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
            Text(stringResource(tile.description), color = colors.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
