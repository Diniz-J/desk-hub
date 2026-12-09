package com.deskhub.app.features.voice

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.deskhub.app.core.design.DeskHubTheme

/**
 * Botao de voz tap-to-talk. Repouso = circulo neutro; durante a escuta pulsa; ao
 * pensar/falar fica aceso em accent. So aceita toque em repouso (o ViewModel
 * ignora toques concorrentes de qualquer forma).
 */
@Composable
fun VoiceMicButton(
    state: VoiceState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val listening = state == VoiceState.LISTENING

    val transition = rememberInfiniteTransition(label = "mic")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (listening) 0.4f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "micPulse",
    )

    val background = if (state == VoiceState.IDLE) colors.surface else colors.accent
    val tint = if (state == VoiceState.IDLE) colors.textPrimary else colors.surface

    Box(
        modifier = modifier
            .size(64.dp)
            .alpha(if (listening) pulse else 1f)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = state == VoiceState.IDLE, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Mic,
            contentDescription = "Falar",
            tint = tint,
            modifier = Modifier.size(28.dp),
        )
    }
}
