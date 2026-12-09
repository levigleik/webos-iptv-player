package com.lennylxx.iptv.tv.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lennylxx.iptv.tv.core.designsystem.theme.LocalAnimationMode
import com.lennylxx.iptv.tv.core.designsystem.theme.wdp
import com.lennylxx.iptv.tv.core.model.AnimationMode

// The CSS timing keywords the webOS stylesheets use.
val CssEase: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
val CssEaseOut: Easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** `essential` turns motion off, as `html[data-animation="essential"]` does. */
@Composable
fun motionEnabled(): Boolean = LocalAnimationMode.current != AnimationMode.ESSENTIAL

/** Full-screen fades only run in `full` (`html[data-animation="full"] .tab-bar-scrim`). */
@Composable
fun fullMotion(): Boolean = LocalAnimationMode.current == AnimationMode.FULL

/**
 * A one-shot entrance, the `@keyframes` the webOS overlays play when they
 * appear: `catalog-fade-in` (opacity only) or `catalog-panel-in`
 * (`translateY(-10px) scale(0.98)` to rest).
 */
@Composable
fun Modifier.webEnter(
    durationMs: Int,
    offsetY: Dp = 0.dp,
    fromScale: Float = 1f,
    easing: Easing = CssEaseOut,
): Modifier {
    if (!motionEnabled()) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMs, easing = easing)) }
    val dy = with(LocalDensity.current) { offsetY.toPx() }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = dy * (1f - p)
        val s = fromScale + (1f - fromScale) * p
        scaleX = s
        scaleY = s
    }
}

/** `catalog-panel-in`: a dialog drops 10 px and grows from 98 % as it fades in. */
@Composable
fun Modifier.webPanelIn(): Modifier = webEnter(170, offsetY = (-10).wdp, fromScale = 0.98f)

/** `catalog-fade-in` for a scrim. */
@Composable
fun Modifier.webFadeIn(durationMs: Int = 150): Modifier = webEnter(durationMs)

/**
 * A side panel that slides in from its edge and back out, as `.player-menu`,
 * `.player-sidebar` (`transform 0.25s ease`) and `.tab-bar-inner` (220 ms) do.
 */
@Composable
fun WebSlideVisibility(
    visible: Boolean,
    fromStart: Boolean,
    modifier: Modifier = Modifier,
    durationMs: Int = 250,
    content: @Composable () -> Unit,
) {
    val motion = motionEnabled()
    val enter: EnterTransition = if (motion) {
        slideInHorizontally(tween(durationMs, easing = CssEase)) { w -> if (fromStart) -w else w }
    } else {
        EnterTransition.None
    }
    val exit: ExitTransition = if (motion) {
        slideOutHorizontally(tween(durationMs, easing = CssEase)) { w -> if (fromStart) -w else w }
    } else {
        ExitTransition.None
    }
    AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit) { content() }
}

/** Fades content in and out (the player's info bar). */
@Composable
fun WebFadeVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    durationMs: Int = 200,
    content: @Composable () -> Unit,
) {
    val motion = motionEnabled()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (motion) fadeIn(tween(durationMs, easing = CssEase)) else EnterTransition.None,
        exit = if (motion) fadeOut(tween(durationMs, easing = CssEase)) else ExitTransition.None,
    ) { content() }
}
