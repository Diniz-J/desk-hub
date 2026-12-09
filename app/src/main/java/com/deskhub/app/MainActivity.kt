package com.deskhub.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.deskhub.app.core.datastore.UserPreferences
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.design.colorsFor
import com.deskhub.app.core.design.scheme
import com.deskhub.app.core.util.ThemeSchedule
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.domain.weather.WeatherRepository
import com.deskhub.app.domain.weather.localNow
import com.deskhub.app.features.AppScaffold
import kotlinx.coroutines.delay
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()
        setContent {
            val app = application as DeskHubApplication
            val serviceLocator = app.serviceLocator
            val prefsState = serviceLocator.preferencesRepository.preferences
                .collectAsState(initial = UserPreferences())
            val prefs = prefsState.value

            KeepScreenOn(enabled = prefs.keepScreenOn)

            val sunTimes = rememberSunTimes(serviceLocator)
            val phase = rememberResolvedPhase(prefs, sunTimes)
            DeskHubTheme(colors = prefs.palette.scheme().colorsFor(phase)) {
                AppScaffold(
                    serviceLocator = serviceLocator,
                    // Sem systemBarsPadding: o app e imersivo (barras escondidas =
                    // inset 0, padding 0). Quando o indicador de privacidade do
                    // microfone forca a status bar a aparecer por instantes, esse
                    // padding reflowava todo o layout (flicker). Cada tela ja aplica
                    // o proprio padding de conteudo.
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DeskHubTheme.colors.background),
                )
            }
        }
    }

    // Em foco, re-esconde as barras: o sistema as traz de volta ao retornar para
    // a Activity (troca de app, desbloqueio), e o dashboard deve ficar imersivo.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    // Esconde status bar e navigation bar. O swipe da borda as revela por alguns
    // segundos (transient), sem reflowar o layout.
    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** Nascer e por do sol de hoje, no fuso da localizacao de clima. */
private data class SunTimes(val sunrise: LocalTime, val sunset: LocalTime)

/**
 * Resolve a fase do dia ([ThemePhase]) que o app deve renderizar agora.
 * Reavalia uma vez por minuto para a virada de fase acontecer sozinha, sem o
 * usuario fazer nada. Um tick de um minuto basta para uma agenda de 24h e evita
 * a recomposicao por segundo que o relogio da Home usa. Com [sun] disponivel a
 * fase vem do sol real; senao, das horas fixas configuradas.
 */
@Composable
private fun rememberResolvedPhase(prefs: UserPreferences, sun: SunTimes?): ThemePhase {
    var phase by remember { mutableStateOf(resolvePhase(prefs, sun)) }
    LaunchedEffect(
        prefs.themeMode,
        prefs.dawnStartHour,
        prefs.dayStartHour,
        prefs.duskStartHour,
        prefs.nightStartHour,
        sun,
    ) {
        while (true) {
            phase = resolvePhase(prefs, sun)
            delay(60_000L)
        }
    }
    return phase
}

private fun resolvePhase(prefs: UserPreferences, sun: SunTimes?): ThemePhase =
    if (sun != null) {
        ThemeSchedule.resolveFromSun(prefs.themeMode, LocalTime.now(), sun.sunrise, sun.sunset)
    } else {
        ThemeSchedule.resolve(
            mode = prefs.themeMode,
            now = LocalTime.now(),
            dawnStartHour = prefs.dawnStartHour,
            dayStartHour = prefs.dayStartHour,
            duskStartHour = prefs.duskStartHour,
            nightStartHour = prefs.nightStartHour,
        )
    }

/**
 * Observa o nascer/por do sol da localizacao de clima selecionada e os mantem
 * atualizados. Usa o cache offline-first do repositorio, entao nao bate rede a
 * cada passada; reavalia a cada [SUN_REFRESH_MS] (o sol muda devagar). Null
 * enquanto nao ha localizacao, dado ou rede: o tema cai nas horas fixas.
 */
@Composable
private fun rememberSunTimes(serviceLocator: ServiceLocator): SunTimes? {
    var sun by remember { mutableStateOf<SunTimes?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            sun = loadSunTimes(serviceLocator.weatherRepository)
            delay(SUN_REFRESH_MS)
        }
    }
    return sun
}

private suspend fun loadSunTimes(weatherRepository: WeatherRepository): SunTimes? {
    val location = weatherRepository.getSelectedLocation() ?: return null
    val weather = weatherRepository.getWeather(location).getOrNull() ?: return null
    val today = weather.localNow().toLocalDate()
    // Entrada de hoje; se por algum motivo faltar, usa a primeira disponivel.
    val day = weather.daily.firstOrNull { it.date == today } ?: weather.daily.firstOrNull() ?: return null
    val sunrise = day.sunrise?.toLocalTime() ?: return null
    val sunset = day.sunset?.toLocalTime() ?: return null
    return SunTimes(sunrise, sunset)
}

// Sol muda devagar e o relogio ja re-tica de minuto em minuto; meia hora basta.
private const val SUN_REFRESH_MS = 30 * 60 * 1000L

/**
 * Honours the [UserPreferences.keepScreenOn] flag. When the dashboard is
 * sitting on a desk it stays lit; turning the setting off restores normal
 * screen-timeout behaviour. The flag is cleared on dispose so the activity
 * can't leak it.
 */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(enabled) {
        val activity = context as? ComponentActivity
        if (enabled) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
