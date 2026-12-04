package com.deskhub.app.features

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.deskhub.app.core.design.DeskHubTheme
import com.deskhub.app.core.navigation.DeskHubDestination
import com.deskhub.app.di.ServiceLocator
import com.deskhub.app.features.agenda.AgendaScreen
import com.deskhub.app.features.home.HomeScreen
import com.deskhub.app.features.notes.NotesScreen
import kotlinx.coroutines.launch

/**
 * The root shell that owns navigation. A [HorizontalPager] gives the tablet
 * a swipe-first feel — no bottom bar fighting for space on a landscape
 * screen — and a compact dot indicator under it doubles as a tap target.
 *
 * Each page delegates to a feature-specific composable. For now every
 * destination renders a placeholder; the real screens land in the next
 * commits, each replacing its placeholder in isolation.
 */
@Composable
fun AppScaffold(serviceLocator: ServiceLocator, modifier: Modifier = Modifier) {
    val destinations = remember { DeskHubDestination.order }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { destinations.size })
    val scope = rememberCoroutineScope()

    Column(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            userScrollEnabled = true,
        ) { page ->
            when (destinations[page]) {
                DeskHubDestination.Home -> HomeScreen(serviceLocator)
                DeskHubDestination.Agenda -> AgendaScreen(serviceLocator)
                DeskHubDestination.Notes -> NotesScreen(serviceLocator)
                // Settings still a placeholder; replaced in the next commit.
                DeskHubDestination.Settings -> ComingSoon(DeskHubDestination.Settings)
            }
        }
        PageIndicator(
            count = destinations.size,
            current = pagerState.currentPage,
            labels = destinations.map { it.label },
            onLabelClick = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            },
        )
    }
}

@Composable
private fun ComingSoon(destination: DeskHubDestination) {
    val colors = DeskHubTheme.colors
    val typography = DeskHubTheme.typography
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = destination.label,
            style = typography.headline,
            color = colors.textPrimary,
        )
    }
}

@Composable
private fun PageIndicator(
    count: Int,
    current: Int,
    labels: List<String>,
    onLabelClick: (Int) -> Unit,
) {
    val colors = DeskHubTheme.colors
    val spacing = DeskHubTheme.spacing
    val typography = DeskHubTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = spacing.lg, top = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(count) { i ->
                val active = i == current
                Box(
                    modifier = Modifier
                        .size(if (active) 10.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) colors.accent else colors.divider)
                        .clickable { onLabelClick(i) },
                )
            }
        }
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = labels[current],
            style = typography.label,
            color = colors.textMuted,
            modifier = Modifier.alpha(0.85f),
        )
    }
}
