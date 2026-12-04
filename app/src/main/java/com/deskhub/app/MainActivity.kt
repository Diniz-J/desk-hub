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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.deskhub.app.core.design.DeskHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // Fixed to the day theme for now; schedule-driven switching lands in
            // the next slice alongside the system clock utility.
            DeskHubTheme(useDarkTheme = false) {
                Placeholder()
            }
        }
    }
}

/**
 * Minimal "the project boots" composable. A real home dashboard replaces this
 * in a later slice; today it just proves the design system renders.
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
