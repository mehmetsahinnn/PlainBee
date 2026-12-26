package com.plainbee.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plainbee.app.Tab
import kotlin.math.min

private val barHeight = 64.dp
private val barMargin = 12.dp

/** The space a list leaves at its end, so its last row can be scrolled out from under the bar. */
val LocalBottomSpace = staticCompositionLocalOf { 0.dp }

@Composable
fun islandBarSpace(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + barMargin + barHeight

/** The tabs on a strip of glass, floating over the content like an island. */
@Composable
fun IslandBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    // Rows fade out towards the screen's edge, but stay visible through the glass.
    val fade = Brush.verticalGradient(listOf(background.copy(alpha = 0f), background.copy(alpha = 0.85f)))
    Box(modifier.fillMaxWidth().background(fade).padding(horizontal = 20.dp).padding(top = 20.dp, bottom = islandBarSpace() - barHeight), Alignment.Center) {
        GlassChoice(Tab.entries.size, selected.ordinal, { onSelect(Tab.entries[it]) }, Modifier.widthIn(max = 480.dp).fillMaxWidth().height(barHeight), Role.Tab) { index, color ->
            val tab = Tab.entries[index]
            Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val density = LocalDensity.current
                Icon(
                    when (tab) {
                        Tab.HOME -> Icons.Filled.Home
                        Tab.COURSES -> Icons.AutoMirrored.Filled.MenuBook
                        Tab.ANNOUNCEMENTS -> Icons.Filled.Campaign
                        Tab.MENU -> Icons.Filled.Restaurant
                    },
                    null, Modifier.size(24.dp), color,
                )
                // Four names have to fit side by side, however large the phone's text is.
                CompositionLocalProvider(LocalDensity provides Density(density.density, min(density.fontScale, 1.15f))) {
                    Text(
                        tab.title, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = if (tab == selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
