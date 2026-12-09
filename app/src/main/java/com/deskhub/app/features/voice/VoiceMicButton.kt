package com.deskhub.app.features.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Simbolo do assistente de voz: tres contornos organicos finos, levemente
 * irregulares e sobrepostos, em tons de violeta/lavanda. O proprio simbolo e o
 * alvo de toque, sem moldura, preenchimento, texto ou icone de microfone.
 *
 * A animacao e continua e sutil (respiracao dos lobulos + rotacao lenta e
 * contra-rotacao entre contornos). O [state] apenas modula a intensidade (um
 * pouco mais de vida e brilho quando o assistente esta ativo), sem virar um
 * visualizador de audio.
 */
@Composable
fun VoiceMicButton(
    state: VoiceState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 0 = repouso (calmo); perto de 1 = ativo (mais movimento e brilho).
    val intensity = animateFloatAsState(
        targetValue = when (state) {
            VoiceState.IDLE -> 0f
            VoiceState.LISTENING -> 1f
            VoiceState.THINKING -> 0.55f
            VoiceState.SPEAKING -> 0.8f
        },
        animationSpec = tween(700),
        label = "voiceIntensity",
    )

    // Fase angular acumulada ao longo do tempo. Integrar por frame (em vez de um
    // tween que reinicia) deixa a velocidade mudar de forma suave com a
    // intensidade e mantem a rotacao continua, sem saltos.
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = (now - last) / 1_000_000_000f
                    phase += dt * BASE_SPEED * (1f + 1.4f * intensity.value)
                }
                last = now
            }
        }
    }

    val interaction = remember { MutableInteractionSource() }

    Canvas(
        modifier = modifier
            .size(84.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = state == VoiceState.IDLE,
                onClick = onClick,
            )
            .semantics { contentDescription = "Assistente de voz" },
    ) {
        val strokePx = 1.6.dp.toPx()
        val maxR = size.minDimension / 2f - strokePx
        val baseCx = size.width / 2f
        val baseCy = size.height / 2f
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)

        CONTOURS.forEach { c ->
            // Respiracao: amplitude dos lobulos oscila devagar; cresce um pouco
            // quando ativo. Rotacao propria por contorno (sinais/velocidades
            // diferentes) cria o movimento organico e independente.
            val breathe = 1f + 0.28f * sin(phase * c.breatheMul + c.phase)
            val amp = c.amplitude * breathe * (1f + 0.6f * intensity.value)
            val radius = maxR * c.radiusFactor
            val cx = baseCx + maxR * c.offsetX
            val cy = baseCy + maxR * c.offsetY
            val rotation = phase * c.rotationMul

            drawPath(
                path = organicPath(cx, cy, radius, amp, c.lobes, c.phase, rotation),
                color = c.color.copy(alpha = 0.68f + 0.27f * intensity.value),
                style = stroke,
            )
        }
    }
}

/**
 * Parametros de um contorno. Lobulos (~6), fases e offsets diferentes dao a cada
 * um uma forma propria, sem parecerem circulos concentricos perfeitos.
 */
private data class Contour(
    val radiusFactor: Float,
    val lobes: Int,
    val amplitude: Float,
    val phase: Float,
    val rotationMul: Float,
    val breatheMul: Float,
    val offsetX: Float,
    val offsetY: Float,
    val color: Color,
)

private val CONTOURS = listOf(
    Contour(0.95f, 6, 0.055f, 0.0f, 1.00f, 1.7f, 0.020f, -0.015f, Color(0xFFCDBFF7)),
    Contour(0.74f, 5, 0.075f, 1.2f, -0.72f, 2.1f, -0.025f, 0.020f, Color(0xFFA88FE8)),
    Contour(0.55f, 6, 0.065f, 2.4f, 0.54f, 2.5f, 0.010f, 0.030f, Color(0xFF8A6BE0)),
)

private const val BASE_SPEED = 0.22f // rad/s em repouso
private val TWO_PI = (2.0 * PI).toFloat()

/**
 * Curva fechada com [lobes] lobulos arredondados: raio modulado por um seno.
 * [rotation] gira o padrao inteiro; [lobePhase] desloca os lobulos.
 */
private fun organicPath(
    cx: Float,
    cy: Float,
    radius: Float,
    amplitude: Float,
    lobes: Int,
    lobePhase: Float,
    rotation: Float,
): Path {
    val path = Path()
    val steps = 140
    for (i in 0..steps) {
        val theta = i.toFloat() / steps * TWO_PI
        val r = radius * (1f + amplitude * sin(lobes * theta + lobePhase))
        val a = theta + rotation
        val x = cx + r * cos(a)
        val y = cy + r * sin(a)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}
