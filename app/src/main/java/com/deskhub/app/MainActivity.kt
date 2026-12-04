package com.deskhub.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.util.DeskHubClock
import com.deskhub.app.core.util.ThemeSchedule
import kotlinx.coroutines.flow.collect

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val useDark by rememberScheduledDarkTheme()
            DeskHubTheme(useDarkTheme = useDark) {
                Placeholder()
            }
        }
    }
}

/**
 * Drives a day/night flag off the wall clock. Recomposes once a second so
 * crossing 06:00 or 18:00 flips the theme without the user interacting with
 * the device; [DeskHubTheme] handles the colour crossfade.
 */
@Composable
private fun rememberScheduledDarkTheme(): State<Boolean> {
    val state = remember { mutableStateOf(ThemeSchedule.isNight()) }
    LaunchedEffect(Unit) {
        DeskHubClock.tick().collect { now ->
            state.value = ThemeSchedule.isNight(now.toLocalTime())
        }
    }
    return state
}

/**
 * Minimal "the project boots" composable. A real home dashboard replaces this
 * in a later slice; today it just proves the design system renders and that
 * the day/night switch is wired through.
 */
@Composable
private fun Placeholder() {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .systemBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Desk Hub",
            style = typography.headline,
            color = colors.textPrimary,
        )
    }
}
