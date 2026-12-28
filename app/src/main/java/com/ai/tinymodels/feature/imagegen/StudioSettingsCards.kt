package com.ai.tinymodels.feature.imagegen

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageGpuNotice
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.samplers
import com.ai.tinymodels.core.imagegen.schedulers
import com.ai.tinymodels.core.imagegen.stepRange
import com.ai.tinymodels.core.imagegen.supportsStartImage
import java.util.Locale
import kotlin.math.roundToInt

private val StudioShape.title: Int
    get() = when (this) {
        StudioShape.SQUARE -> R.string.studio_shape_square
        StudioShape.PORTRAIT -> R.string.studio_shape_portrait
        StudioShape.LANDSCAPE -> R.string.studio_shape_landscape
        StudioShape.TALL -> R.string.studio_shape_tall
        StudioShape.WIDE -> R.string.studio_shape_wide
    }

@Composable
internal fun StudioShapeCard(vm: ImageGenerationViewModel, model: ImageModelManifest, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val settings = vm.settings
    StudioCard(modifier) {
        CardTitle(Icons.Outlined.AspectRatio, R.string.studio_shape_title)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            remember(model, vm.deviceRamMb) { studioShapes(model, vm.deviceRamMb) }.forEach { shape ->
                val chosen = shape == settings.shape
                val container by animateColorAsState(if (chosen) colors.secondaryContainer else colors.surfaceContainer, label = "Shape")
                Surface(shape = RoundedCornerShape(18.dp), color = container,
                    border = BorderStroke(if (chosen) 1.5.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant),
                    modifier = Modifier.selectable(chosen, role = Role.RadioButton) { vm.updateSettings { it.copy(shape = shape) } }) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size((shape.widthQuarters * 5.6f).dp, (shape.heightQuarters * 5.6f).dp)
                                .border(2.dp, if (chosen) colors.primary else colors.onSurfaceVariant, RoundedCornerShape(4.dp)))
                        }
                        Text(stringResource(shape.title), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(shape.label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.studio_count_label), style = MaterialTheme.typography.labelLarge)
            Choices((1..MAX_IMAGES).toList(), settings.count, { "$it" }, Modifier.weight(1f)) { count ->
                vm.updateSettings { it.copy(count = count) }
            }
        }
        AnimatedVisibility(settings.count > 1) { Help(R.string.studio_count_help) }
    }
}

@Composable
internal fun StudioStartCard(vm: ImageGenerationViewModel, model: ImageModelManifest, onPick: () -> Unit, modifier: Modifier = Modifier) {
    val start = vm.startPicture
    StudioCard(modifier) {
        CardTitle(Icons.Outlined.Image, R.string.studio_start_title,
            if (model.supportsStartImage) R.string.studio_start_help else R.string.studio_start_unsupported)
        if (vm.startPictureFailed) Text(stringResource(R.string.studio_start_failed), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        if (start == null) {
            if (model.supportsStartImage) FilledTonalButton(onPick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.padding(end = 8.dp).size(20.dp))
                Text(stringResource(R.string.studio_start_pick))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StartThumbnail(start)
                TextButton(onPick, Modifier.weight(1f)) { Text(stringResource(R.string.studio_start_pick)) }
                IconButton(vm::removeStartPicture) { Icon(Icons.Outlined.Close, stringResource(R.string.studio_start_remove)) }
            }
            if (model.supportsStartImage) SettingSlider(R.string.studio_strength, R.string.studio_strength_help, vm.settings.strength,
                .1f..1f, .05f, { "${(it * 100).roundToInt()}%" }) { value -> vm.updateSettings { it.copy(strength = value) } }
        }
    }
}

@Composable
private fun StartThumbnail(bitmap: Bitmap) = Image(bitmap.asImageBitmap(), stringResource(R.string.studio_start_title),
    Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)

/** Shown inside the advanced card, below the seed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioAdvancedSettings(vm: ImageGenerationViewModel, model: ImageModelManifest) {
    val settings = vm.settings
    val guidance = settings.guidanceFor(model)
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (com.ai.tinymodels.BuildConfig.IMAGE_STUDIO_VULKAN) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.studio_processor), style = MaterialTheme.typography.titleSmall)
                val autoLabel = stringResource(R.string.settings_backend_auto)
                val cpuLabel = stringResource(R.string.settings_backend_cpu)
                val preferVulkan by vm.imagePreferVulkan.collectAsStateWithLifecycle(false)
                Choices(listOf(true, false), preferVulkan,
                    { if (it) autoLabel else cpuLabel },
                    Modifier.fillMaxWidth()) { auto -> vm.setImagePreferVulkan(auto) }
                Help(R.string.studio_processor_help)
                val gpuNotice by vm.gpuNotice.collectAsStateWithLifecycle()
                gpuNotice?.let { reason ->
                    Text(
                        stringResource(if (reason == ImageGpuNotice.CRASHED) R.string.studio_gpu_crashed else R.string.studio_gpu_failed),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        val negativeWorks = usesNegative(model, guidance)
        OutlinedTextField(
            settings.negative, vm::updateNegative, Modifier.fillMaxWidth(), enabled = negativeWorks, minLines = 2, maxLines = 5,
            label = { Text(stringResource(R.string.studio_negative)) }, shape = RoundedCornerShape(16.dp),
            supportingText = { Text(stringResource(if (negativeWorks) R.string.studio_negative_help else R.string.studio_negative_off)) }
        )
        if (model.stepRange.first < model.stepRange.last) SettingSlider(
            R.string.studio_steps, R.string.studio_steps_help, (settings.steps ?: studioSteps(model, vm.quality)).coerceIn(model.stepRange).toFloat(),
            model.stepRange.first.toFloat()..model.stepRange.last.toFloat(), 1f, { "${it.roundToInt()}" }
        ) { value -> vm.updateSettings { it.copy(steps = value.roundToInt()) } }
        if (!model.requiresGuidanceOne) {
            SettingSlider(R.string.studio_guidance, R.string.studio_guidance_help, guidance, 1f..MAX_GUIDANCE, .5f,
                { String.format(Locale.getDefault(), "%.1f", it) }) { value -> vm.updateSettings { it.copy(guidance = value) } }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.studio_sampler), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.samplers.forEach { sampler ->
                        FilterChip((settings.sampler ?: model.defaultSampler) == sampler,
                            { vm.updateSettings { it.copy(sampler = sampler) } }, { Text(samplerName(sampler)) })
                    }
                }
            }
        }
        if ("karras" in model.schedulers) SettingSwitch(R.string.studio_karras, R.string.studio_karras_help, settings.karras) { on ->
            vm.updateSettings { it.copy(karras = on) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.studio_clip), style = MaterialTheme.typography.titleSmall)
            val auto = stringResource(R.string.studio_auto)
            Choices(listOf(0, 1, 2), settings.clipSkip, { if (it == 0) auto else "$it" }, Modifier.fillMaxWidth()) { value ->
                vm.updateSettings { it.copy(clipSkip = value) }
            }
            Help(R.string.studio_clip_help)
        }
        SettingSwitch(R.string.studio_low_memory, R.string.studio_low_memory_help, settings.lowMemory || settings.shape.large,
            enabled = !settings.shape.large) { on -> vm.updateSettings { it.copy(lowMemory = on) } }
        AnimatedVisibility(settings.changes(model) > 0, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            TextButton(vm::useModelSettings, Modifier.fillMaxWidth()) { Text(stringResource(R.string.studio_defaults)) }
        }
    }
}

/** Method names are the same everywhere, so people can follow a recipe they found. */
internal fun samplerName(sampler: String): String = when (sampler) {
    "euler_a" -> "Euler A"
    "euler" -> "Euler"
    "dpm++2m" -> "DPM++ 2M"
    "dpm++2m_sde" -> "DPM++ 2M SDE"
    "lcm" -> "LCM"
    else -> sampler
}

@Composable
private fun Help(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { index, option ->
            SegmentedButton(option == selected, { onSelect(option) }, SegmentedButtonDefaults.itemShape(index, options.size)) {
                Text(label(option), maxLines = 1)
            }
        }
    }
}

/** Moves freely under the finger and reports only the value the user lets go of. */
@Composable
internal fun SettingSlider(
    title: Int, help: Int?, value: Float, range: ClosedFloatingPointRange<Float>, step: Float,
    label: (Float) -> String, onCommit: (Float) -> Unit
) {
    var moving by remember(value) { mutableFloatStateOf(value) }
    fun snap(raw: Float) = ((raw - range.start) / step).roundToInt() * step + range.start
    val name = stringResource(title)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(label(moving), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(moving, { moving = snap(it).coerceIn(range) }, Modifier.semantics { contentDescription = name },
            valueRange = range, onValueChangeFinished = { onCommit(moving) })
        if (help != null) Help(help)
    }
}

@Composable
internal fun SettingSwitch(title: Int, help: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Help(help)
        }
        Switch(checked, null, enabled = enabled)
    }
}
