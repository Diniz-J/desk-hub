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
import androidx.compose.foundation.layout.systemBarsPadding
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
import com.deskhub.app.core.datastore.BackgroundStyle
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.datastore.UserPreferences
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.util.ThemeSchedule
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

            val useDarkTheme = rememberResolvedDarkTheme(prefs)
            DeskHubTheme(
                useDarkTheme = useDarkTheme,
                palette = prefs.palette,
                softLightBackground = prefs.backgroundStyle == BackgroundStyle.SOFT,
            ) {
                AppScaffold(
                    serviceLocator = serviceLocator,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DeskHubTheme.colors.background)
                        .systemBarsPadding(),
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

/**
 * Resolves whether the app should render its dark (night) theme right now.
 * Recomputes once a minute so the scheduled transition happens on its own
 * without the user doing anything. A one-minute tick is plenty for a 24h
 * schedule and avoids the per-second recomposition the Home clock wants.
 */
@Composable
private fun rememberResolvedDarkTheme(prefs: UserPreferences): Boolean {
    var dark by remember { mutableStateOf(resolveDark(prefs)) }
    LaunchedEffect(prefs.themeMode, prefs.dayStartHour, prefs.nightStartHour) {
        while (true) {
            dark = resolveDark(prefs)
            delay(60_000L)
        }
    }
    return dark
}

private fun resolveDark(prefs: UserPreferences): Boolean = when (prefs.themeMode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.AUTO -> ThemeSchedule.isNight(
        now = LocalTime.now(),
        nightStartHour = prefs.nightStartHour,
        dayStartHour = prefs.dayStartHour,
    )
}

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
