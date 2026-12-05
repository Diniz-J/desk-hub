package com.deskhub.app.features.spotify

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.spotify.PlaybackContent
import com.deskhub.app.domain.spotify.PlaybackDevice
import com.deskhub.app.domain.spotify.PlaybackQueue
import com.deskhub.app.domain.spotify.PlaybackState
import com.deskhub.app.domain.spotify.QueueTrack
import com.deskhub.app.domain.spotify.SpotifyAuthError
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SpotifyScreen(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val vm: SpotifyViewModel = viewModel(
        factory = SpotifyViewModel.Factory(serviceLocator.spotifyRepository),
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    SpotifyContent(
        state = state,
        onConnect = {
            vm.connect { url ->
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        },
        onDisconnect = vm::disconnect,
        onPlay = vm::play,
        onPause = vm::pause,
        onNext = vm::next,
        onPrevious = vm::previous,
        onVolume = vm::setVolume,
        onSelectDevice = vm::selectDevice,
        modifier = modifier,
    )
}

@Composable
fun SpotifyContent(
    state: SpotifyUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolume: (Int) -> Unit,
    onSelectDevice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        SpotifyUiState.NotConfigured -> NotConfiguredState(modifier)
        is SpotifyUiState.Disconnected -> ConnectPrompt(state.error, onConnect, modifier)
        SpotifyUiState.Loading -> CenteredHint(Icons.Outlined.MusicNote, "Loading Spotify...", modifier)
        SpotifyUiState.Idle -> IdleState(onDisconnect, modifier)
        SpotifyUiState.Unavailable -> CenteredHint(Icons.Outlined.MusicNote, "Spotify unavailable", modifier)
        is SpotifyUiState.Active -> ActiveState(
            state = state,
            onPlay = onPlay,
            onPause = onPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onVolume = onVolume,
            onSelectDevice = onSelectDevice,
            onDisconnect = onDisconnect,
            modifier = modifier,
        )
    }
}

@Composable
private fun ConnectPrompt(
    error: SpotifyAuthError?,
    onConnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(spacing.md))
        Text("Spotify not connected", style = typography.title, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.xs))
        Text(
            "Connect your account to see and control playback.",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
        if (error != null) {
            Spacer(Modifier.height(spacing.sm))
            Text(error.message(), style = typography.bodySmall, color = colors.textSecondary)
        }
        Spacer(Modifier.height(spacing.lg))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(28.dp))
                .background(colors.accent)
                .clickable(onClick = onConnect)
                .padding(horizontal = spacing.xl, vertical = spacing.md),
        ) {
            Text(
                text = if (error != null) "Try again" else "Connect Spotify",
                style = typography.body,
                color = colors.background,
            )
        }
    }
}

/**
 * O build pode sair sem SPOTIFY_CLIENT_ID (local.properties nao e versionado).
 * Sem o id, "Connect Spotify" so abriria uma pagina de erro do Spotify - melhor
 * dizer o que falta.
 */
@Composable
private fun NotConfiguredState(modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(spacing.md))
        Text("Spotify not configured", style = typography.title, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.xs))
        Text(
            "Add SPOTIFY_CLIENT_ID to local.properties and rebuild.",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun IdleState(onDisconnect: () -> Unit, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(spacing.md))
        Text("Nothing playing", style = typography.title, color = colors.textPrimary)
        Spacer(Modifier.height(spacing.xs))
        Text(
            "Start playback on any Spotify device.",
            style = typography.bodySmall,
            color = colors.textMuted,
        )
        Spacer(Modifier.height(spacing.lg))
        DisconnectLink(onDisconnect)
    }
}

@Composable
private fun ActiveState(
    state: SpotifyUiState.Active,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolume: (Int) -> Unit,
    onSelectDevice: (String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = DeskHubTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        NowPlaying(
            playback = state.playback,
            progressMs = state.progressMs,
            notice = state.notice,
            onPlay = onPlay,
            onPause = onPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onVolume = onVolume,
        )
        Spacer(Modifier.height(spacing.xl))
        DeviceSection(
            current = state.playback.device,
            devices = state.devices,
            onSelectDevice = onSelectDevice,
        )
        Spacer(Modifier.height(spacing.xl))
        QueueSection(queue = state.queue)
        Spacer(Modifier.height(spacing.xl))
        DisconnectLink(onDisconnect)
    }
}

@Composable
private fun NowPlaying(
    playback: PlaybackState,
    progressMs: Long,
    notice: SpotifyNotice?,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolume: (Int) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    val track = playback.track

    Row(verticalAlignment = Alignment.CenterVertically) {
        AlbumArt(url = track.albumArtUrl, size = 160.dp)
        Spacer(Modifier.width(spacing.lg))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = typography.headline,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // Anuncio e podcast chegam sem artista: rotula o anuncio e omite a
            // linha no episodio, em vez de mostrar um "Unknown artist".
            val subtitle = when {
                playback.content == PlaybackContent.Ad -> "Advertisement"
                track.artists.isNotBlank() -> track.artists
                else -> null
            }
            if (subtitle != null) {
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = subtitle,
                    style = typography.body.copy(fontSize = 18.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (track.album.isNotBlank()) {
                Text(
                    text = track.album,
                    style = typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(Modifier.height(spacing.lg))
    ProgressBar(progressMs = progressMs, durationMs = track.durationMs)

    Spacer(Modifier.height(spacing.md))
    Controls(
        isPlaying = playback.isPlaying,
        enabled = playback.supportsControl,
        onPlay = onPlay,
        onPause = onPause,
        onNext = onNext,
        onPrevious = onPrevious,
    )

    if (notice != null) {
        Spacer(Modifier.height(spacing.xs))
        Text(notice.message(), style = typography.bodySmall, color = colors.textSecondary)
    }

    val volume = playback.device?.volumePercent
    if (volume != null && playback.supportsControl) {
        Spacer(Modifier.height(spacing.sm))
        VolumeControl(volumePercent = volume, onVolume = onVolume)
    }
}

private fun SpotifyAuthError.message(): String = when (this) {
    SpotifyAuthError.Denied -> "Authorization was denied on Spotify."
    SpotifyAuthError.ExchangeFailed -> "Couldn't finish connecting. Check the network and retry."
}

private fun SpotifyNotice.message(): String = when (this) {
    SpotifyNotice.NoActiveDevice -> "No active device. Start playback on Spotify first."
    SpotifyNotice.NotAllowed -> "Spotify didn't allow that."
    SpotifyNotice.RateLimited -> "Too many requests. Try again shortly."
    SpotifyNotice.Failed -> "Couldn't reach Spotify."
}

@Composable
private fun AlbumArt(url: String?, size: androidx.compose.ui.unit.Dp) {
    val colors = DeskHubTheme.colors
    val shape = RoundedCornerShape(12.dp)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = "Album cover",
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(colors.surface),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(size / 3),
            )
        }
    }
}

@Composable
private fun ProgressBar(progressMs: Long, durationMs: Long) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    val fraction = if (durationMs > 0) (progressMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.surface),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
        Spacer(Modifier.height(spacing.xs))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMs(progressMs), style = typography.label, color = colors.textMuted)
            Text(formatMs(durationMs), style = typography.label, color = colors.textMuted)
        }
    }
}

@Composable
private fun Controls(
    isPlaying: Boolean,
    enabled: Boolean,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        ControlButton(Icons.Filled.SkipPrevious, "Previous", enabled, 40.dp, onPrevious)
        ControlButton(
            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            description = if (isPlaying) "Pause" else "Play",
            enabled = enabled,
            size = 56.dp,
            onClick = if (isPlaying) onPause else onPlay,
            accent = true,
        )
        ControlButton(Icons.Filled.SkipNext, "Next", enabled, 40.dp, onNext)
    }
    if (!enabled) {
        Spacer(Modifier.height(spacing.xs))
        Text(
            "This device doesn't accept remote controls.",
            style = DeskHubTheme.typography.bodySmall,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    accent: Boolean = false,
) {
    val colors = DeskHubTheme.colors
    val tint = when {
        !enabled -> colors.textMuted
        accent -> colors.accent
        else -> colors.textPrimary
    }
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f),
    )
}

@Composable
private fun VolumeControl(volumePercent: Int, onVolume: (Int) -> Unit) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    val scope = rememberCoroutineScope()
    // Estado local para o arraste fluir; so envia a API ao soltar.
    var sliderValue by remember { mutableFloatStateOf(volumePercent.toFloat()) }
    // Enquanto o dedo esta no controle - e por um instante depois, enquanto o
    // Spotify registra o valor - o poll nao pode reposicionar o thumb.
    var holdLocal by remember { mutableStateOf(false) }

    LaunchedEffect(volumePercent) {
        if (!holdLocal) sliderValue = volumePercent.toFloat()
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(spacing.sm))
        Slider(
            value = sliderValue,
            onValueChange = {
                holdLocal = true
                sliderValue = it
            },
            onValueChangeFinished = {
                onVolume(sliderValue.toInt())
                scope.launch {
                    delay(VOLUME_HOLD_MS)
                    holdLocal = false
                }
            },
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.surface,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DeviceSection(
    current: PlaybackDevice?,
    devices: List<PlaybackDevice>,
    onSelectDevice: (String) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing

    SectionLabel("Device", Icons.Outlined.Devices)
    // A lista do Connect ja traz o dispositivo ativo; mostrar "current" acima
    // dela repetia a mesma linha. Se a lista nao veio (falha na chamada), o
    // dispositivo da reproducao e a unica informacao disponivel.
    val listed = devices.ifEmpty { listOfNotNull(current) }
    if (listed.isEmpty()) {
        Text("No devices available", style = typography.bodySmall, color = colors.textMuted)
    }
    listed.forEach { device ->
        val active = device.isActive || device.id == current?.id
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = device.id != null && !active) {
                    device.id?.let(onSelectDevice)
                }
                .padding(vertical = spacing.sm),
        ) {
            Text(
                text = "${device.name} · ${device.type}",
                style = typography.body,
                color = if (active) colors.accent else colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            if (active) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun QueueSection(queue: PlaybackQueue) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography

    SectionLabel("Queue", Icons.Outlined.MusicNote)
    if (queue.current == null && queue.upcoming.isEmpty()) {
        Text("Queue is empty", style = typography.bodySmall, color = colors.textMuted)
        return
    }
    queue.current?.let { QueueRow(it, highlighted = true) }
    queue.upcoming.take(QUEUE_LIMIT).forEach { QueueRow(it, highlighted = false) }
}

@Composable
private fun QueueRow(track: QueueTrack, highlighted: Boolean) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
    ) {
        AlbumArt(url = track.albumArtUrl, size = 40.dp)
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = typography.body,
                color = if (highlighted) colors.accent else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artists.isNotBlank()) {
                Text(
                    text = track.artists,
                    style = typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(label: String, icon: ImageVector) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = spacing.sm),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(spacing.xs))
        Text(label.uppercase(Locale.ROOT), style = typography.label, color = colors.textMuted)
    }
}

@Composable
private fun DisconnectLink(onDisconnect: () -> Unit) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    Text(
        text = "Disconnect Spotify",
        style = typography.bodySmall,
        color = colors.textMuted,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onDisconnect)
            .padding(vertical = 4.dp, horizontal = 8.dp),
    )
}

@Composable
private fun CenteredHint(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    val spacing = DeskHubTheme.spacing
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(spacing.sm))
        Text(text, style = typography.body, color = colors.textMuted)
    }
}

// Locale.ROOT: o formato do cronometro nao segue o idioma do tablet - em
// locales de digitos proprios, "%d" renderizaria numeros nao-ASCII.
private fun formatMs(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

private const val QUEUE_LIMIT = 15

/** Janela em que o volume local ignora o poll depois de soltar o slider. */
private const val VOLUME_HOLD_MS = 1_500L
