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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deskhub.app.core.design.DeskHubTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Simbolo do assistente de voz: tres contornos organicos finos, levemente
 * irregulares e sobrepostos, seguindo a paleta do tema (accent, accentSecondary
 * e um tom neutro) e acompanhando a fase do dia. O proprio simbolo e o alvo de
 * toque, sem moldura, preenchimento, texto ou icone de microfone.
 *
 * As formas sao geradas uma unica vez (remember) como curvas suaves (Catmull-Rom
 * convertido em beziers); a animacao usa so transformacoes por frame (rotacao e
 * contra-rotacao, respiracao por escala e alpha), sem realocar path. O [state] so
 * modula a intensidade (um pouco mais de vida e brilho quando ativo).
 */
@Composable
fun VoiceMicButton(
    state: VoiceState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    // Uma cor da paleta por contorno; seguem a troca de fase do tema.
    val palette = listOf(colors.accent, colors.accentSecondary, colors.textMuted)
    val baseAlpha = listOf(0.85f, 0.80f, 0.90f)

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

    // Fase acumulada por frame: velocidade muda suave com a intensidade e a
    // rotacao fica continua, sem saltos.
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = (now - last) / 1_000_000_000f
                    phase += dt * BASE_SPEED * (1f + 1.3f * intensity.value)
                }
                last = now
            }
        }
    }

    // Geometria construida uma vez: formas fixas, radius normalizado em 1.
    val basePaths = remember { CONTOURS.map { organicPath(it.lobes, it.amplitude, it.phase) } }
    val interaction = remember { MutableInteractionSource() }

    Canvas(
        modifier = modifier
            .size(130.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = state == VoiceState.IDLE,
                onClick = onClick,
            )
            .semantics { contentDescription = "Assistente de voz" },
    ) {
        val strokePx = 1.5.dp.toPx()
        val maxR = size.minDimension / 2f - strokePx * 2f
        val cx = size.width / 2f
        val cy = size.height / 2f

        CONTOURS.forEachIndexed { i, c ->
            val breathe = 1f + (0.02f + 0.03f * intensity.value) * sin(phase * c.breatheMul + c.phase)
            val s = maxR * c.radiusFactor * breathe
            if (s <= 0f) return@forEachIndexed
            val degrees = phase * c.rotationMul * (180f / PI_F)
            withTransform({
                translate(cx + maxR * c.offsetX, cy + maxR * c.offsetY)
                rotate(degrees, pivot = Offset.Zero)
                scale(s, s, pivot = Offset.Zero)
            }) {
                drawPath(
                    path = basePaths[i],
                    color = palette[i].copy(alpha = (baseAlpha[i] + 0.15f * intensity.value).coerceAtMost(1f)),
                    // Largura dividida pela escala para o traco sair sempre fino.
                    style = Stroke(width = strokePx / s, cap = StrokeCap.Round),
                )
            }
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
)

private val CONTOURS = listOf(
    Contour(1.00f, 6, 0.060f, 0.0f, 1.00f, 1.6f, 0.015f, -0.010f),
    Contour(0.78f, 5, 0.085f, 1.2f, -0.68f, 2.0f, -0.020f, 0.015f),
    Contour(0.56f, 6, 0.070f, 2.4f, 0.50f, 2.4f, 0.010f, 0.022f),
)

private const val BASE_SPEED = 0.20f // rad/s em repouso
private val PI_F = PI.toFloat()
private val TWO_PI = (2.0 * PI).toFloat()

/**
 * Curva fechada e suave com [lobes] lobulos arredondados, radius normalizado em
 * 1. Amostra pontos de r(theta) = 1 + amp*sin(lobes*theta) e liga com splines
 * Catmull-Rom convertidas em cubicas, dando uma linha organica e limpa.
 */
private fun organicPath(lobes: Int, amplitude: Float, lobePhase: Float): Path {
    val n = lobes * 6
    val pts = Array(n) { i ->
        val theta = i.toFloat() / n * TWO_PI
        val r = 1f + amplitude * sin(lobes * theta + lobePhase)
        Offset(r * cos(theta), r * sin(theta))
    }
    val path = Path()
    path.moveTo(pts[0].x, pts[0].y)
    for (i in 0 until n) {
        val p0 = pts[(i - 1 + n) % n]
        val p1 = pts[i]
        val p2 = pts[(i + 1) % n]
        val p3 = pts[(i + 2) % n]
        val c1 = Offset(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f)
        val c2 = Offset(p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f)
        path.cubicTo(c1.x, c1.y, c2.x, c2.y, p2.x, p2.y)
    }
    path.close()
    return path
}
