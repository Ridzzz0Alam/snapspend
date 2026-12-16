package com.snapspend.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import java.util.concurrent.atomic.AtomicInteger

private val popSeq = AtomicInteger(0)

@Composable
fun Pop(
    trigger: Any?,
    modifier: Modifier = Modifier,
    enter: Boolean = false,
    onLayout: ((Float) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val scale = remember { Animatable(1f) }
    val appear = remember { Animatable(if (enter) 0f else 1f) }
    LaunchedEffect(trigger) {
        if (trigger == null) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        scale.snapTo(1f)
        scale.animateTo(1.04f, tween(180))
        scale.animateTo(1f, tween(320))
    }
    LaunchedEffect(enter) {
        if (enter) {
            appear.snapTo(0f)
            appear.animateTo(1f, tween(500))
        } else {
            appear.snapTo(1f)
        }
    }
    Box(
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = appear.value
                    translationY = (1f - appear.value) * -24f
                }.then(
                    if (onLayout != null) {
                        Modifier.onGloballyPositioned { coordinates ->
                            onLayout(coordinates.positionInParent().y)
                        }
                    } else {
                        Modifier
                    },
                ),
    ) {
        content()
    }
}

@Composable
fun Glow(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val strength = remember { Animatable(if (active) 1f else 0f) }
    LaunchedEffect(active) {
        if (!active) {
            strength.snapTo(0f)
            return@LaunchedEffect
        }
        strength.snapTo(1f)
        kotlinx.coroutines.delay(900)
        strength.animateTo(0f, tween(2200))
    }
    val background =
        if (active) {
            color.copy(alpha = color.alpha * strength.value)
        } else {
            Color.Transparent
        }
    Box(modifier = modifier.background(background)) {
        content()
    }
}
