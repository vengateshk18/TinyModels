package com.ai.tinymodels.feature.applock

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Purpose { Unlock, Create, Disable }

@Composable
fun AppUnlockScreen(manager: AppLockManager, onUnlocked: () -> Unit) {
    LockSession(manager, Purpose.Unlock, onUnlocked)
}

@Composable
fun AppLockSettingsScreen(manager: AppLockManager, onBack: () -> Unit) {
    val purpose = remember(manager) {
        if (manager.enabled.value) Purpose.Disable else Purpose.Create
    }
    LockSession(manager, purpose, onBack)
}

@Composable
private fun LockSession(manager: AppLockManager, purpose: Purpose, onComplete: () -> Unit) {
    // Discard PIN input, revealed hints and running effects on pause. Never save secrets.
    var epoch by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { epoch++ }
    key(epoch, manager, purpose) { LockContent(manager, purpose, onComplete) }
}

@Composable
private fun LockContent(manager: AppLockManager, purpose: Purpose, onComplete: () -> Unit) {
    val complete by rememberUpdatedState(onComplete)
    val creating = purpose == Purpose.Create
    val initial = when (purpose) {
        Purpose.Create -> PinStep.Intro
        Purpose.Disable -> PinStep.DisablePrompt
        Purpose.Unlock -> PinStep.Enter
    }
    var entry by remember { mutableStateOf(PinEntry(initial)) }
    var status by remember { mutableStateOf<AppLockStatus?>(null) }
    var deadline by remember { mutableLongStateOf(0L) }
    var displayMillis by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var revealed by remember { mutableStateOf<String?>(null) }
    var shake by remember { mutableIntStateOf(0) }
    var unlocked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun refreshStatus() {
        val fresh = manager.status()
        status = fresh
        displayMillis = fresh.remainingMillis
        deadline = if (displayMillis > 0) SystemClock.elapsedRealtime() + displayMillis else 0L
    }

    LaunchedEffect(Unit) { if (!creating) refreshStatus() }
    LaunchedEffect(deadline) {
        // Display only: the manager enforces cooldowns independently of UI state.
        val expiresAt = deadline
        while (expiresAt > 0L) {
            val left = expiresAt - SystemClock.elapsedRealtime()
            if (left <= 0L) {
                refreshStatus()
                break
            }
            displayMillis = left
            delay(left.coerceAtMost(1000L))
        }
    }
    val active = !busy && (creating || status != null) && displayMillis <= 0
    val canShowHint = status?.let { canRequestHint(it.failures, it.hintAvailable) } == true
    fun goTo(step: PinStep) {
        entry = PinEntry(step)
        message = null
        revealed = null
        shake = 0
    }
    fun back() {
        if (busy) return
        when (entry.step) {
            PinStep.Create -> goTo(PinStep.Intro)
            PinStep.Confirm, PinStep.Hint -> goTo(PinStep.Create)
            PinStep.Enter -> if (purpose == Purpose.Disable) goTo(PinStep.DisablePrompt)
            PinStep.Intro, PinStep.DisablePrompt -> complete()
        }
    }
    BackHandler(enabled = purpose != Purpose.Unlock) { back() }

    fun digit(key: Char) {
        if (!active || busy) return
        message = null
        entry = entry.digit(key)
        if (entry.mismatch) shake++
        if (!entry.ready) return
        busy = true
        revealed = null
        scope.launch {
            val result = if (purpose == Purpose.Disable) manager.disable(entry.digits)
                else manager.verify(entry.digits)
            entry = PinEntry(PinStep.Enter)
            if (result == AppLockResult.Success) {
                if (purpose == Purpose.Unlock) {
                    unlocked = true
                    // Respect the platform animator duration scale, including reduced motion.
                    Animatable(0f).animateTo(1f, tween(280))
                }
                complete()
            } else {
                refreshStatus()
                message = when (result) {
                    AppLockResult.Incorrect -> R.string.app_lock_wrong
                    AppLockResult.Unavailable -> R.string.app_lock_failed
                    else -> null
                }
                shake++
                busy = false
            }
        }
    }

    LockDesign(
        entry, purpose, active = active, busy = busy, unlocked = unlocked,
        error = if (entry.mismatch) R.string.app_lock_mismatch else message,
        shake = shake, failures = status?.failures ?: 0, remainingMillis = displayMillis,
        offerHint = canShowHint, revealed = revealed,
        actions = LockActions(
            back = ::back,
            start = { entry = entry.startSetup() },
            disable = { entry = entry.requestDisable() },
            digit = ::digit,
            erase = { if (!busy) entry = entry.erase() },
            reveal = {
                if (canShowHint && !busy) scope.launch {
                    revealed = manager.revealHint()
                    if (revealed == null) message = R.string.app_lock_failed
                }
            },
            enable = { hint ->
                if (!busy && entry.step == PinStep.Hint) {
                    busy = true
                    scope.launch {
                        // Enabling switches MainActivity to the entrance challenge.
                        if (manager.enable(entry.original, hint)) goTo(initial)
                        else {
                            message = R.string.app_lock_failed
                            busy = false
                        }
                    }
                }
            }
        )
    )
}

private class LockActions(
    val back: () -> Unit = {},
    val start: () -> Unit = {},
    val disable: () -> Unit = {},
    val digit: (Char) -> Unit = {},
    val erase: () -> Unit = {},
    val reveal: () -> Unit = {},
    val enable: (String?) -> Unit = {}
)

/** A single stateless surface for the real flow and host-side previews. */
@Composable
private fun LockDesign(
    entry: PinEntry,
    purpose: Purpose,
    active: Boolean = true,
    busy: Boolean = false,
    unlocked: Boolean = false,
    error: Int? = null,
    shake: Int = 0,
    failures: Int = 0,
    remainingMillis: Long = 0,
    offerHint: Boolean = false,
    revealed: String? = null,
    actions: LockActions = LockActions()
) {
    val countdown = remainingMillis > 0L
    val setupIndex = entry.setupIndex
    val isEntry = entry.step == PinStep.Enter
    val showBack = purpose != Purpose.Unlock
    val inspection = LocalInspectionMode.current
    val palette = appLockPalette()
    val background = remember(palette) { Brush.verticalGradient(palette.background) }
    Box(Modifier.fillMaxSize().background(background)) {
        if (!isEntry || countdown) {
            LockRibbon(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(118.dp),
                animated = !inspection, bottom = true
            )
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center
        ) {
            val layout = PinLayout(maxWidth.value.toInt(), maxHeight.value.toInt(), LocalDensity.current.fontScale)
            val small = layout.compact
            val topSpace = if (showBack && !layout.split) 48.dp else 8.dp
            val bottomSpace = if (small || layout.split) 12.dp else if (showBack) 42.dp else 48.dp
            val pageScroll = key(entry.step, countdown) { rememberScrollState() }
            Column(
                Modifier.fillMaxWidth().verticalScroll(pageScroll).heightIn(min = maxHeight)
                    .padding(top = topSpace, bottom = bottomSpace),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                when {
                    countdown -> LockPanels(layout, title = {
                        LockBadge(Modifier.size(if (small) 76.dp else 97.dp))
                        Spacer(Modifier.height(if (small) 10.dp else 18.dp))
                        LockHeading(R.string.app_lock_too_many, small = true, announce = true)
                        Spacer(Modifier.height(12.dp))
                        LockNote(R.string.app_lock_temporary)
                    }, controls = {
                        val time = cooldownText(secondsLeft(remainingMillis))
                        val label = stringResource(R.string.app_lock_wait, time)
                        LockCountdownRing(
                            progress = cooldownProgress(failures, remainingMillis),
                            displayTime = time,
                            modifier = Modifier.size(if (small) 148.dp else 170.dp)
                                .clearAndSetSemantics { contentDescription = label }
                        )
                        Spacer(Modifier.height(if (small) 10.dp else 18.dp))
                        LockNote(R.string.app_lock_retry)
                        if (offerHint) {
                            Spacer(Modifier.height(18.dp))
                            HintAction(revealed, actions.reveal)
                        }
                        if (error != null) ErrorText(error)
                    })
                    entry.step == PinStep.Intro -> LockPanels(layout, title = {
                        LockBadge(Modifier.size(if (small) 78.dp else 96.dp), shield = true)
                        Spacer(Modifier.height(10.dp))
                        LockHeading(R.string.app_lock_intro)
                        Spacer(Modifier.height(9.dp))
                        LockNote(R.string.app_lock_intro_body)
                    }, controls = {
                        IntroFeatures(small)
                        Spacer(Modifier.height(if (small) 22.dp else 46.dp))
                        LockPrimary(R.string.app_lock_set, true, actions.start)
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = actions.back) {
                            Text(stringResource(R.string.app_lock_later), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                        }
                    })
                    entry.step == PinStep.DisablePrompt -> LockPanels(layout, title = {
                        LockBadge(Modifier.size(96.dp), shield = true)
                        Spacer(Modifier.height(18.dp))
                        LockHeading(R.string.app_lock_settings_on)
                    }, controls = {
                        LockPrimary(R.string.app_lock_turn_off, active, actions.disable)
                    })
                    entry.step == PinStep.Hint -> LockPanels(layout, title = {
                        SetupStepDots(checkNotNull(setupIndex))
                        Spacer(Modifier.height(if (small) 20.dp else 38.dp))
                        LockHeading(R.string.app_lock_hint)
                        Spacer(Modifier.height(16.dp))
                        LockNote(R.string.app_lock_warning)
                    }, controls = {
                        HintInput(entry, busy, actions.enable)
                        if (error != null) ErrorText(error)
                        RestartButton(busy, actions.back)
                    })
                    else -> LockPanels(layout, gap = 0, title = {
                        if (isEntry) {
                            Box(Modifier.fillMaxWidth().height(if (small) 115.dp else 154.dp)) {
                                LockRibbon(Modifier.fillMaxSize(), animated = !inspection)
                                LockBadge(
                                    Modifier.align(Alignment.BottomCenter).size(if (small) 68.dp else 86.dp),
                                    unlocked = unlocked
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            LockHeading(R.string.app_name, small = true)
                            Spacer(Modifier.height(if (small) 18.dp else 36.dp))
                            LockNote(if (purpose == Purpose.Disable) R.string.app_lock_disable
                                else R.string.app_lock_unlock, prominent = true)
                            Spacer(Modifier.height(if (small) 16.dp else 22.dp))
                        } else {
                            SetupStepDots(checkNotNull(setupIndex))
                            Spacer(Modifier.height(if (small) 28.dp else 46.dp))
                            LockHeading(if (entry.step == PinStep.Create) R.string.app_lock_create
                                else R.string.app_lock_confirm_title)
                            Spacer(Modifier.height(14.dp))
                            LockNote(if (entry.step == PinStep.Create) R.string.app_lock_enter_new
                                else R.string.app_lock_confirm, prominent = true)
                            Spacer(Modifier.height(if (small) 22.dp else 44.dp))
                        }
                        PinProgress(if (unlocked) 4 else entry.digits.length, shake, setup = !isEntry)
                        Box(Modifier.heightIn(min = if (small) 34.dp else if (isEntry) 46.dp else 58.dp),
                            contentAlignment = Alignment.Center) {
                            if (error != null) ErrorText(error)
                        }
                        if (offerHint && revealed != null) {
                            HintAction(revealed, actions.reveal)
                            Spacer(Modifier.height(12.dp))
                        }
                    }, controls = {
                        PinPad(
                            enabled = active, canErase = entry.digits.isNotEmpty(), compact = small,
                            onDigit = actions.digit, onErase = actions.erase,
                            onReveal = if (offerHint && revealed == null) actions.reveal else null
                        )
                        if (entry.step == PinStep.Confirm) RestartButton(busy, actions.back)
                    })
                }
            }
            if (showBack) {
                IconButton(
                    onClick = actions.back, enabled = !busy,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun LockPanels(
    layout: PinLayout,
    gap: Int = if (layout.compact) 16 else 30,
    title: @Composable ColumnScope.() -> Unit,
    controls: @Composable ColumnScope.() -> Unit
) {
    if (layout.split) {
        Row(Modifier.widthIn(max = 920.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, content = title)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, content = controls)
        }
    } else {
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            title()
            Spacer(Modifier.height(gap.dp))
            controls()
        }
    }
}

@Composable
private fun LockHeading(label: Int, small: Boolean = false, announce: Boolean = false) {
    Text(
        stringResource(label), Modifier.padding(horizontal = 20.dp).semantics {
            heading()
            if (announce) liveRegion = LiveRegionMode.Polite
        },
        color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
        fontSize = if (small) 24.sp else 28.sp, lineHeight = if (small) 31.sp else 35.sp
    )
}

@Composable
private fun LockNote(label: Int, prominent: Boolean = false) {
    Text(
        stringResource(label), Modifier.widthIn(max = 392.dp).padding(horizontal = 28.dp),
        color = if (prominent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        fontSize = if (prominent) 19.sp else 16.sp, lineHeight = if (prominent) 25.sp else 23.sp
    )
}

@Composable
private fun RestartButton(busy: Boolean, onClick: () -> Unit) {
    TextButton(enabled = !busy, onClick = onClick, modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.app_lock_restart), color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ErrorText(label: Int) {
    Text(
        stringResource(label),
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 20.sp
    )
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockIntroPreview() = LockDesign(PinEntry(PinStep.Intro), Purpose.Create)

@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockCreatePreview() = LockDesign(PinEntry(PinStep.Create, digits = "123"), Purpose.Create)

@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockUnlockPreview() = LockDesign(PinEntry(PinStep.Enter), Purpose.Unlock)

@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockCooldownPreview() = LockDesign(
    PinEntry(PinStep.Enter), Purpose.Unlock, failures = 5, remainingMillis = 599_000L, offerHint = true
)

@Preview(widthDp = 320, heightDp = 600)
@Composable
fun AppLockCompactPreview() = LockDesign(PinEntry(PinStep.Enter), Purpose.Unlock)

@Preview(widthDp = 800, heightDp = 360)
@Composable
fun AppLockLandscapePreview() = LockDesign(PinEntry(PinStep.Enter), Purpose.Unlock)



@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockNordLightPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, appTheme = AppTheme.NORD, dynamicColor = false) {
        LockDesign(PinEntry(PinStep.Enter), Purpose.Unlock)
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
fun AppLockNightOwlDarkPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, appTheme = AppTheme.NIGHT_OWL, dynamicColor = false) {
        LockDesign(PinEntry(PinStep.Enter), Purpose.Unlock)
    }
}
