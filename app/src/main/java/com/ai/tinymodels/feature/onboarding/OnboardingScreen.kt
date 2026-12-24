package com.ai.tinymodels.feature.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.TinyModelsLogo
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * First-run tour. Five pages at most, swipeable, dismissible at any time. Beside each other on wide
 * screens, picture above text on upright ones.
 *
 * The same composable serves both entry points:
 *  - first launch (`isReplay = false`) — finishing or skipping records the
 *    visit and opens the app;
 *  - Settings → "View intro" (`isReplay = true`) — the labels say Close/Done
 *    and the caller closes the screen.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    isReplay: Boolean = false
) {
    val pages = remember { OnboardingPages.shown(imageStudio = BuildConfig.IMAGE_STUDIO_PREVIEW) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val lastPage = pagerState.currentPage == pages.lastIndex

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.background, colors.surfaceContainerLowest, colors.background)
                )
            )
    ) {
        val wide = maxWidth > maxHeight && maxWidth >= 560.dp
        val short = maxHeight < 480.dp
        val large = maxWidth >= 600.dp && maxHeight >= 600.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
        ) {
            // ---- Header: brand + escape hatch ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TinyModelsLogo(size = 31.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSkip) {
                    Text(stringResource(if (isReplay) R.string.common_close else R.string.onboarding_skip))
                }
            }

            // ---- Pages ----
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { index ->
                val page = pages[index]
                // Read while drawing, so a swipe moves the picture without building the page again.
                val swipe = { (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction }
                val art: @Composable (Modifier) -> Unit = { place ->
                    OnboardingScene(page.art, swipe, place.graphicsLayer {
                        val near = 1f - abs(swipe()).coerceIn(0f, 1f)
                        scaleX = .88f + .12f * near
                        scaleY = scaleX
                        alpha = .35f + .65f * near
                    })
                }
                if (wide) Row(
                    Modifier.fillMaxSize().padding(horizontal = 36.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)
                ) {
                    art(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp))
                    PageText(page, large, TextAlign.Start, Modifier.weight(1f).widthIn(max = 520.dp).verticalScroll(rememberScrollState()))
                } else Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    art(Modifier.weight(1f).widthIn(max = 620.dp).fillMaxWidth())
                    PageText(page, large, TextAlign.Center, Modifier.widthIn(max = 560.dp).padding(top = 14.dp, bottom = 24.dp))
                }
            }

            // ---- Dots ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(pages.size) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 26.dp else 8.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "dotWidth$index"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(
                                if (selected) colors.primary
                                else colors.primary.copy(alpha = 0.20f)
                            )
                    )
                }
            }

            // ---- Primary action ----
            Spacer(Modifier.height(if (short) 8.dp else 20.dp))
            Button(
                onClick = {
                    if (lastPage) {
                        onFinish()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .heightIn(min = if (short) 46.dp else 54.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                val ctaRes = when {
                    lastPage && isReplay -> R.string.onboarding_done
                    lastPage -> R.string.onboarding_get_started
                    else -> R.string.onboarding_next
                }
                AnimatedContent(
                    targetState = ctaRes,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "onboardingCta"
                ) { label ->
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(if (short) 8.dp else 24.dp))
        }
    }
}

@Composable
private fun PageText(page: OnboardingPage, large: Boolean, align: TextAlign, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(page.titleRes), Modifier.fillMaxWidth().semantics { heading() }, style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold, letterSpacing = (-.4).sp, textAlign = align, color = colors.onSurface
        )
        Text(
            stringResource(page.bodyRes), Modifier.fillMaxWidth(), style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Normal, lineHeight = if (large) 30.sp else 24.sp,
            textAlign = align, color = colors.onSurfaceVariant
        )
    }
}
