package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlowLilac
import com.example.ui.theme.NeonBorderPurple
import com.example.ui.theme.NeonPurple

@Composable
fun GlowingKeyIcon(
    selected: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    containerSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    val transition = rememberInfiniteTransition(label = "glow_key_pulse")
    val glowAlpha by transition.animateFloat(
        initialValue = if (selected) 0.45f else 0.22f,
        targetValue = if (selected) 0.85f else 0.48f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_alpha",
    )
    val pulseScale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (selected) 1.08f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_scale",
    )
    val rotation by transition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "key_sway",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(containerSize)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NeonPurple.copy(alpha = glowAlpha),
                            GlowLilac.copy(alpha = glowAlpha * 0.4f),
                            Color.Transparent,
                        )
                    ),
                    radius = size.maxDimension * 0.82f * pulseScale,
                )
            }
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = if (selected) {
                        listOf(NeonPurple, GlowLilac)
                    } else {
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            NeonPurple.copy(alpha = 0.30f),
                        )
                    }
                )
            )
            .border(
                width = 1.dp,
                color = if (selected) GlowLilac else NeonBorderPurple.copy(alpha = 0.8f),
                shape = RoundedCornerShape(10.dp),
            ),
    ) {
        Icon(
            imageVector = Icons.Rounded.Key,
            contentDescription = contentDescription,
            tint = if (selected) Color.White else MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(iconSize)
                .scale(pulseScale)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}
