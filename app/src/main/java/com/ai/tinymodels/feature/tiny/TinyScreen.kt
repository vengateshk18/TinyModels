package com.ai.tinymodels.feature.tiny

import com.ai.tinymodels.core.ads.NativeAdSlot
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.PlayArrow
import com.ai.tinymodels.feature.settings.openUntilText
import com.ai.tinymodels.core.ads.rememberRewardAction
import com.ai.tinymodels.core.ads.TopAd
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ads.RewardTag
import com.ai.tinymodels.core.ads.RewardNote
import com.ai.tinymodels.core.ads.RewardAction
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.feature.settings.sideBySide
import com.ai.tinymodels.feature.settings.lookColumns
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.tinyReaction
import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyMotion
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import com.ai.tinymodels.domain.tiny.TinyWardrobe
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

/** Tiny's place: colours, outfits and how lively it is. Every choice shows on Tiny at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TinyScreen(onBack: () -> Unit, viewModel: TinyViewModel = hiltViewModel()) {
    val look by viewModel.look.collectAsStateWithLifecycle()
    val memory by viewModel.memory.collectAsStateWithLifecycle()
    val until by viewModel.openUntil.collectAsStateWithLifecycle()
    val ad = rememberRewardAction(RewardUnit.TinyLook)
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tiny_title), fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } }
            )
        }
    ) { padding ->
        val chosen = look ?: return@Scaffold
        val progress = memory?.progress
        val choices: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TopAd(AdPlacement.Tiny)
                if (progress != null) Outfits(chosen, TinyWardrobe.unlocked(progress, LocalDate.now()), { TinyWardrobe.progress(it, progress) }) { outfit ->
                    viewModel.update { it.copy(outfit = outfit) }
                }
                Colours(chosen, until, ad) { shell ->
                    if (chosen.locked(shell, until)) ad.start { viewModel.unlock { it.copy(shell = shell) } }
                    else viewModel.update { it.copy(shell = shell) }
                }
                Movement(chosen, until, ad, { motion ->
                    if (chosen.locked(motion, until)) ad.start { viewModel.unlock { it.copy(motion = motion) } }
                    else viewModel.update { it.copy(motion = motion) }
                }, viewModel::update)
                NativeAdSlot(AdPlacement.Tiny, verticalSpacing = 0.dp)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val stageHeight = (maxHeight * .3f).coerceIn(180.dp, 340.dp)
            // Tiny stays in view while its look is chosen: above the choices, or beside them on wide screens.
            if (sideBySide(maxWidth.value, maxHeight.value)) Row(Modifier.fillMaxSize()) {
                Stage(chosen, Modifier.weight(.4f).fillMaxHeight().padding(start = 16.dp, bottom = 16.dp))
                choices(Modifier.weight(.6f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize()) {
                Stage(chosen, Modifier.fillMaxWidth().height(stageHeight).padding(horizontal = 16.dp))
                choices(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Stage(look: TinyLook, modifier: Modifier) {
    val haptics = rememberHaptics()
    var touches by remember { mutableIntStateOf(0) }
    var mood by remember { mutableStateOf(TinyMood.IDLE) }
    // A new colour or hat makes Tiny happy for a moment.
    LaunchedEffect(look.shell, look.outfit, touches) {
        mood = if (touches == 0) TinyMood.HAPPY else tinyReaction(touches)
        delay(2_200)
        mood = TinyMood.IDLE
    }
    val sky = remember { SkyColors.at(LocalTime.now().hour) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(26.dp)), contentAlignment = Alignment.BottomCenter) {
        val size = minOf(maxHeight - 14.dp, maxWidth, 320.dp)
        Canvas(Modifier.fillMaxSize()) { drawSky(sky) }
        val name = stringResource(R.string.tiny_name)
        Tiny(mood, Modifier.padding(bottom = 6.dp).size(size).clickable(remember { MutableInteractionSource() }, null,
            onClickLabel = stringResource(R.string.tiny_touch), role = Role.Button) {
            haptics.tick()
            touches++
        }.semantics { contentDescription = name }, look)
    }
}

@Composable
private fun Section(title: Int, help: String? = null, content: @Composable (width: Float) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BoxWithConstraints { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content(this@BoxWithConstraints.maxWidth.value) } }
        }
    }
}

@Composable
private fun Colours(look: TinyLook, until: Long, ad: RewardAction, onSelect: (TinyShell) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val fontScale = LocalDensity.current.fontScale
    Section(R.string.tiny_color, openUntilText(until)) { width ->
        RewardNote(ad)
        // Eight colours: two rows of four or one of eight, never a few left over.
        TinyShell.entries.chunked(if (lookColumns(width, fontScale, 72f, 8) == 8) 8 else 4).forEach { row ->
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { shell ->
                    val selected = shell == look.shell
                    val fill = if (shell == TinyShell.THEME) listOf(scheme.primary, scheme.tertiary) else listOf(Color(shell.top), Color(shell.bottom))
                    val name = stringResource(shell.title)
                    val locked = look.locked(shell, until)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(selected, enabled = !ad.waiting, role = Role.RadioButton) {
                        haptics.tick()
                        onSelect(shell)
                    }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(44.dp).then(if (selected) Modifier.border(2.5.dp, scheme.primary, CircleShape) else Modifier).padding(5.dp)
                            .background(Brush.verticalGradient(fill), CircleShape), contentAlignment = Alignment.Center) {
                            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = if (fill.last().luminance() > .45f) Color(0xFF23263A) else Color.White)
                        }
                        Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (locked) RewardTag(ad.price)
                    }
                }
            }
        }
    }
}

@Composable
private fun Outfits(look: TinyLook, unlocked: Set<TinyOutfit>, progress: (TinyOutfit) -> Pair<Int, Int>?, onSelect: (TinyOutfit) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val fontScale = LocalDensity.current.fontScale
    Section(R.string.tiny_outfit, stringResource(R.string.tiny_outfit_help)) { width ->
        val columns = lookColumns(width, fontScale, 112f, most = 8, least = if (fontScale >= 1.5f) 2 else 3)
        // What can be worn comes first. A piece already worn stays, even when its season is over.
        TinyOutfit.entries.sortedBy { it !in unlocked }.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { outfit ->
                    val open = outfit in unlocked || outfit == look.outfit
                    val selected = outfit == look.outfit
                    val container by animateColorAsState(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, label = "Outfit")
                    Surface(
                        Modifier.weight(1f).selectable(selected, enabled = open, role = Role.RadioButton) {
                            haptics.tick()
                            onSelect(outfit)
                        },
                        shape = RoundedCornerShape(20.dp), color = container, border = if (selected) BorderStroke(2.dp, scheme.primary) else null
                    ) {
                        Column(Modifier.padding(8.dp).heightIn(min = 126.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                Tiny(TinyMood.IDLE, Modifier.fillMaxWidth(.9f).aspectRatio(1f).alpha(if (open) 1f else .38f), look.copy(outfit = outfit, motion = TinyMotion.OFF))
                                if (!open) Icon(Icons.Filled.Lock, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                            }
                            Text(stringResource(outfit.title), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
                            if (!open) {
                                outfit.goal?.let { Text(stringResource(it), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center) }
                                progress(outfit)?.takeIf { it.second > 1 }?.let { (have, want) ->
                                    val said = stringResource(R.string.tiny_goal_progress, have, want)
                                    LinearProgressIndicator({ have.toFloat() / want }, Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { contentDescription = said }, drawStopIndicator = {})
                                    Text(said, style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                                }
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Movement(look: TinyLook, until: Long, ad: RewardAction, onMotion: (TinyMotion) -> Unit, update: ((TinyLook) -> TinyLook) -> Unit) {
    Section(R.string.tiny_motion, stringResource(R.string.tiny_motion_help) + "\n" + openUntilText(until)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TinyMotion.entries.forEachIndexed { index, motion ->
                val locked = look.locked(motion, until)
                val said = stringResource(R.string.native_ad_label)
                SegmentedButton(
                    look.motion == motion, { onMotion(motion) }, SegmentedButtonDefaults.itemShape(index, TinyMotion.entries.size),
                    Modifier.semantics { if (locked) stateDescription = said }, enabled = !ad.waiting,
                    icon = { if (locked) Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)) else SegmentedButtonDefaults.Icon(look.motion == motion) }
                ) {
                    Text(stringResource(motion.title), maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(look.onHome, role = Role.Switch) { on -> update { it.copy(onHome = on) } },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tiny_show_home), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.tiny_show_home_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(look.onHome, null)
        }
    }
}

private val TinyShell.title: Int
    get() = when (this) {
        TinyShell.THEME -> R.string.tiny_color_theme
        TinyShell.MINT -> R.string.tiny_color_mint
        TinyShell.CORAL -> R.string.tiny_color_coral
        TinyShell.SKY -> R.string.tiny_color_sky
        TinyShell.SUN -> R.string.tiny_color_sun
        TinyShell.BLOSSOM -> R.string.tiny_color_blossom
        TinyShell.CLOUD -> R.string.tiny_color_cloud
        TinyShell.NIGHT -> R.string.tiny_color_night
    }

private val TinyOutfit.title: Int
    get() = when (this) {
        TinyOutfit.NONE -> R.string.tiny_outfit_none
        TinyOutfit.SPROUT -> R.string.tiny_outfit_sprout
        TinyOutfit.SCARF -> R.string.tiny_outfit_scarf
        TinyOutfit.GLASSES -> R.string.tiny_outfit_glasses
        TinyOutfit.HEADPHONES -> R.string.tiny_outfit_headphones
        TinyOutfit.BOW -> R.string.tiny_outfit_bow
        TinyOutfit.BEANIE -> R.string.tiny_outfit_beanie
        TinyOutfit.PARTY -> R.string.tiny_outfit_party
        TinyOutfit.ARTIST -> R.string.tiny_outfit_artist
        TinyOutfit.CROWN -> R.string.tiny_outfit_crown
        TinyOutfit.SANTA -> R.string.tiny_outfit_santa
    }

private val TinyOutfit.goal: Int?
    get() = when (this) {
        TinyOutfit.GLASSES -> R.string.tiny_goal_glasses
        TinyOutfit.ARTIST -> R.string.tiny_goal_artist
        TinyOutfit.PARTY -> R.string.tiny_goal_party
        TinyOutfit.BOW -> R.string.tiny_goal_bow
        TinyOutfit.BEANIE -> R.string.tiny_goal_beanie
        TinyOutfit.HEADPHONES -> R.string.tiny_goal_headphones
        TinyOutfit.CROWN -> R.string.tiny_goal_crown
        TinyOutfit.SANTA -> R.string.tiny_goal_santa
        TinyOutfit.NONE, TinyOutfit.SPROUT, TinyOutfit.SCARF -> null
    }

private val TinyMotion.title: Int
    get() = when (this) {
        TinyMotion.FULL -> R.string.tiny_motion_full
        TinyMotion.CALM -> R.string.tiny_motion_calm
        TinyMotion.OFF -> R.string.tiny_motion_off
    }
