package com.ai.tinymodels.feature.chat.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.domain.voice.PhoneVoice
import com.ai.tinymodels.domain.voice.VoiceCatalog
import com.ai.tinymodels.domain.voice.VoiceGender
import com.ai.tinymodels.domain.voice.VoiceOption
import com.ai.tinymodels.domain.voice.VoicePreferences
import com.ai.tinymodels.feature.documents.AddOnControls
import com.ai.tinymodels.feature.imagegen.SettingSlider
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Lets a downloaded voice stay in memory while the calling screen is shown. Tabs keep their view models
 * after you leave them, so the screen itself has to say when it is gone.
 */
@Composable
internal fun KeepVoiceReady(voices: VoicesViewModel) = DisposableEffect(voices) {
    val screen = Any()
    voices.hold(screen)
    onDispose { voices.letGo(screen) }
}

/** "Woman 2", "Automatic"… */
@Composable
internal fun voiceName(id: String): String {
    val option = VoiceCatalog.natural.firstOrNull { it.id == id }
    return when {
        id.isEmpty() -> stringResource(R.string.voice_choice_auto)
        option != null -> stringResource(R.string.voice_natural_title) + " · " + option.label()
        else -> stringResource(R.string.voice_phone_title)
    }
}

@Composable
private fun VoiceOption.label(): String = stringResource(
    when (gender) {
        VoiceGender.WOMAN -> R.string.voice_name_woman
        VoiceGender.MAN -> R.string.voice_name_man
        VoiceGender.UNKNOWN -> R.string.voice_name_plain
    }, number
)

/** Pick a woman's or man's voice, hear it, and set speed and pitch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoicePickerSheet(voices: VoicesViewModel, onDismiss: () -> Unit) {
    KeepVoiceReady(voices)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences by voices.preferences.collectAsStateWithLifecycle()
    val download by voices.download.collectAsStateWithLifecycle()
    // The setting arrives a moment after the sheet opens.
    val language by voices.replyLanguage.collectAsStateWithLifecycle()
    val locale = remember(language) { voices.speechLocale() }
    var phoneVoices by remember { mutableStateOf<List<PhoneVoice>>(emptyList()) }
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    var showNatural by rememberSaveable { mutableStateOf(preferences.voiceId.startsWith("natural:")) }

    DisposableEffect(Unit) {
        var created: TextToSpeech? = null
        created = TextToSpeech(context) { status ->
            // The service can answer before the constructor has returned.
            scope.launch {
                val ready = created?.takeIf { status == TextToSpeech.SUCCESS } ?: return@launch
                ready.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    private fun ended(id: String?) { scope.launch { if (playing == id) playing = null } }
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = ended(utteranceId)
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = ended(utteranceId)
                })
                engine = ready
                phoneVoices = ready.phoneVoices()
            }
        }
        onDispose {
            voices.stopReader()
            runCatching { created.stop() }
            runCatching { created.shutdown() }
        }
    }

    fun stop() {
        playing = null
        voices.stopReader()
        runCatching { engine?.stop() }
    }

    fun play(id: String) {
        val again = playing == id
        stop()
        if (again) return
        playing = id
        val text = context.sampleText(locale)
        val natural = voices.naturalVoice(id)
        if (natural != null) voices.read(natural, text) { playing = null }
        else {
            engine?.use(preferences.copy(voiceId = id), locale)
            if (engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) playing = null
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.voice_choice_title), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(showNatural, { stop(); showNatural = true }, { Text(stringResource(R.string.voice_natural_title)) })
                FilterChip(!showNatural, { stop(); showNatural = false }, { Text(stringResource(R.string.voice_phone_title)) })
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val select: (String) -> Unit = { id -> voices.update { it.copy(voiceId = id) } }
                VoiceChip(stringResource(R.string.voice_choice_auto), "", preferences.voiceId, playing, select, ::play, Modifier.fillMaxWidth(), featured = true)
                if (showNatural) NaturalVoicesCard(voices, download, preferences, playing, locale, select, ::play)
                else PhoneVoicesCard(VoiceCatalog.phone(phoneVoices, locale), phoneVoices, preferences, playing, select, ::play) {
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                    }
                }
                Text(stringResource(R.string.voice_tone_explanation), style = MaterialTheme.typography.bodySmall)
                VoiceToneCards(preferences, voices::update)
                SettingSlider(R.string.voice_speed, null, preferences.speed, VoicePreferences.MIN_RATE..VoicePreferences.MAX_RATE, .1f, ::rate) { value ->
                    voices.update { it.copy(speed = value) }
                }
                SettingSlider(R.string.voice_pitch, null, preferences.pitch, VoicePreferences.MIN_RATE..VoicePreferences.MAX_RATE, .1f, ::rate) { value ->
                    voices.update { it.copy(pitch = value) }
                }
                AnimatedVisibility(preferences != VoicePreferences()) {
                    TextButton({ stop(); voices.update { VoicePreferences() } }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.voice_settings_reset))
                    }
                }
            }
        }
    }
}

private fun rate(value: Float) = String.format(Locale.getDefault(), "%.1f×", value)

/** The sample in the language that will be spoken, not the app's. */
private fun Context.sampleText(locale: Locale): String =
    createConfigurationContext(Configuration(resources.configuration).apply { setLocale(locale) }).getString(R.string.voice_sample)

@Composable
private fun NaturalVoicesCard(
    voices: VoicesViewModel, download: AddOnState, preferences: VoicePreferences, playing: String?, locale: Locale,
    onSelect: (String) -> Unit, onPlay: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    VoiceCard(Icons.Filled.AutoAwesome, R.string.voice_natural_title) {
        if (!VoiceCatalog.speaksNaturally(locale)) Note(stringResource(R.string.voice_natural_language, locale.getDisplayLanguage(LocalConfiguration.current.locales[0])))
        if (download != AddOnState.Ready) {
            Text(stringResource(R.string.voice_natural_body, Formatters.formatBytes(AddOn.NATURAL_VOICES.bytes, LocalResources.current)),
                style = MaterialTheme.typography.bodyMedium)
            Note(stringResource(R.string.voice_natural_licence))
            Note(stringResource(R.string.voice_quality_note))
            AddOnControls(download, { voices.downloadNatural() }, voices::pauseNatural, voices::discardNatural)
        } else {
            GenderGroups(VoiceCatalog.natural, preferences.voiceId, playing, onSelect, onPlay)
            Note(stringResource(R.string.voice_natural_licence))
            TextButton({ voices.removeNatural() }) { Text(stringResource(R.string.voice_natural_remove), color = colors.error) }
        }
    }
}

@Composable
private fun PhoneVoicesCard(
    options: List<VoiceOption>, phoneVoices: List<PhoneVoice>, preferences: VoicePreferences, playing: String?,
    onSelect: (String) -> Unit, onPlay: (String) -> Unit, onMore: () -> Unit
) {
    VoiceCard(Icons.Filled.PhoneAndroid, R.string.voice_phone_title) {
        if (options.isEmpty()) Note(stringResource(R.string.voice_none_found))
        val offline = stringResource(R.string.voice_phone_works_offline)
        val displayLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val details = options.mapNotNull { option ->
            phoneVoices.firstOrNull { it.name == option.phoneName }?.let { phone ->
                option.id to "${phone.locale.getDisplayName(displayLocale)} · $offline"
            }
        }.toMap()
        GenderGroups(options, preferences.voiceId, playing, onSelect, onPlay, details)
        TextButton(onMore) { Text(stringResource(R.string.voice_more_from_phone)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenderGroups(
    options: List<VoiceOption>, selected: String, playing: String?, onSelect: (String) -> Unit,
    onPlay: (String) -> Unit, details: Map<String, String> = emptyMap()
) {
    val ordered = options.sortedByDescending { it.id == selected }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 520.dp
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val active = ordered.firstOrNull()?.takeIf { it.id == selected }
            if (active != null) VoiceChip(active.label(), active.id, selected, playing, onSelect, onPlay, Modifier.fillMaxWidth(), featured = true, detail = details[active.id])
            ordered.filterNot { it.id == selected }.chunked(if (wide) 2 else 1).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { option ->
                        VoiceChip(option.label(), option.id, selected, playing, onSelect, onPlay, Modifier.weight(1f), detail = details[option.id])
                    }
                    if (wide && row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Every voice has its own Tiny. Only the head is shown, so it wears nothing that sits on the body. */
internal fun voiceLook(id: String, own: TinyLook): TinyLook {
    if (id.isEmpty()) return own
    val index = VoiceCatalog.speaker(id) ?: (id.hashCode() and Int.MAX_VALUE)
    val outfits = listOf(TinyOutfit.HEADPHONES, TinyOutfit.SPROUT, TinyOutfit.GLASSES, TinyOutfit.BEANIE, TinyOutfit.ARTIST)
    val shells = listOf(TinyShell.THEME, TinyShell.MINT, TinyShell.CORAL, TinyShell.SKY, TinyShell.SUN, TinyShell.BLOSSOM)
    return own.copy(shell = shells[index % shells.size], outfit = outfits[index % outfits.size])
}

/** Tap the name to use the voice, the button to hear it. */
@Composable
private fun VoiceChip(
    label: String, id: String, selected: String, playing: String?, onSelect: (String) -> Unit, onPlay: (String) -> Unit,
    modifier: Modifier = Modifier, featured: Boolean = false, detail: String? = null
) {
    val colors = MaterialTheme.colorScheme
    val chosen = id == selected
    val container by animateColorAsState(if (chosen) colors.primaryContainer else colors.surfaceContainerHighest, label = "Voice")
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = container,
        border = BorderStroke(if (chosen) 1.5.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = if (featured) 82.dp else 64.dp).selectable(chosen, role = Role.RadioButton) { onSelect(id) }
                .padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tiny(if (playing == id) TinyMood.TALKING else TinyMood.IDLE, Modifier.size(if (featured) 52.dp else 40.dp),
                    voiceLook(id, LocalTinyLook.current),
                    energy = { if (playing == id) .55f else 0f }, headOnly = true, moving = playing == id)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text((if (chosen) "✓  " else "") + label, style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
                    if (detail != null) Note(detail)
                }
            }
            IconButton({ onPlay(id) }) {
                Icon(if (playing == id) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    stringResource(R.string.voice_play_sample) + ": " + label, Modifier.size(20.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
private fun VoiceCard(icon: ImageVector, title: Int, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
