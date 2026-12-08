package com.deskhub.app.snapshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.deskhub.app.R
import com.deskhub.app.core.design.ColorPalette
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.design.colorsFor
import com.deskhub.app.core.design.scheme
import org.junit.Rule
import org.junit.Test

/**
 * Grade de validacao dos icones de clima (VectorDrawables line-style).
 * Renderiza os 12 drawables numa folha so, para revisar o tracado de uma vez.
 */
class WeatherIconsSnapshotTest {

    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_C)

    private val icons = listOf(
        R.drawable.ic_weather_sun to "sun",
        R.drawable.ic_weather_moon to "moon",
        R.drawable.ic_weather_cloud to "cloud",
        R.drawable.ic_weather_cloud_sun to "cloud_sun",
        R.drawable.ic_weather_cloud_moon to "cloud_moon",
        R.drawable.ic_weather_fog to "fog",
        R.drawable.ic_weather_drizzle to "drizzle",
        R.drawable.ic_weather_rain to "rain",
        R.drawable.ic_weather_snow to "snow",
        R.drawable.ic_weather_thunder to "thunder",
        R.drawable.ic_weather_sun_rain to "sun_rain",
        R.drawable.ic_weather_moon_rain to "moon_rain",
    )

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun weatherIconsGrid() = paparazzi.snapshot {
        DeskHubTheme(colors = ColorPalette.DEFAULT.scheme().colorsFor(ThemePhase.DAY)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(DeskHubTheme.colors.background)
                    .padding(32.dp),
            ) {
                icons.forEach { (res, label) ->
                    IconCell(res, label)
                }
            }
        }
    }

    @Composable
    private fun IconCell(res: Int, label: String) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(res),
                contentDescription = null,
                tint = DeskHubTheme.colors.textPrimary,
                modifier = Modifier.size(72.dp),
            )
            Text(label, style = DeskHubTheme.typography.bodySmall, color = DeskHubTheme.colors.textMuted)
        }
    }
}
