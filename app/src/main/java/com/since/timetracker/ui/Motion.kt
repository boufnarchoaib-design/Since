package com.since.timetracker.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.since.timetracker.ui.theme.SinceTheme

// Compose shortens all of these to nothing when animations are off in the phone's settings.

/** Clips to [shape], gives in a little while pressed, and runs [onClick]. Put the background after it. */
@Composable
internal fun Modifier.pressable(shape: Shape, onClick: () -> Unit): Modifier {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .clickable(
            interactionSource = touches,
            indication = LocalIndication.current,
            role = Role.Button,
            onClick = onClick
        )
}

private fun <S> AnimatedContentTransitionScope<S>.slide(forward: Boolean): ContentTransform {
    val side = if (forward) SlideDirection.Start else SlideDirection.End
    return (slideIntoContainer(side, tween(300)) { it / 5 } + fadeIn(tween(260, delayMillis = 40)))
        .togetherWith(slideOutOfContainer(side, tween(300)) { it / 5 } + fadeOut(tween(160)))
        .using(SizeTransform(clip = false))
}

/**
 * Slides between full screens. [depth] tells which way: deeper screens come from the end side.
 * A screen on its way out ignores touches, so a second tap can't save or delete twice.
 */
@Composable
internal fun <S> ScreenSlide(
    current: S,
    key: (S) -> String,
    depth: (S) -> Int,
    content: @Composable (S) -> Unit
) {
    AnimatedContent(
        targetState = current,
        contentKey = key,
        transitionSpec = { slide(forward = depth(targetState) >= depth(initialState)) },
        label = "screen",
        modifier = Modifier.fillMaxSize()
    ) { shown ->
        val leaving = key(shown) != key(current)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(leaving) {
                    if (!leaving) return@pointerInput
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
        ) { content(shown) }
    }
}

/** Slides between the tabs of one screen. */
@Composable
internal fun TabSlide(tab: Int, content: @Composable (Int) -> Unit) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = { slide(forward = targetState > initialState) },
        contentAlignment = Alignment.TopCenter,
        label = "tab",
        modifier = Modifier.fillMaxWidth()
    ) { content(it) }
}

@Composable
internal fun SinceTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = SinceTheme.colors
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.border, shape)
            .padding(4.dp)
    ) {
        val tabWidth = maxWidth / labels.size
        val start by animateDpAsState(
            targetValue = tabWidth * selected,
            animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
            label = "tab"
        )
        Box(
            Modifier
                .offset { IntOffset(start.roundToPx(), 0) }
                .width(tabWidth)
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(c.accent.copy(alpha = 0.18f))
        )
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, label ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(tabWidth)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(selected = index == selected, role = Role.Tab) { onSelect(index) }
                ) {
                    Text(
                        text = label,
                        color = if (index == selected) c.accent else c.muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
