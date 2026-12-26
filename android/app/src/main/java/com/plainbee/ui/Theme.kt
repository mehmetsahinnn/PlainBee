package com.plainbee.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF0E498B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3D),
    secondary = Color(0xFF545F71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E3F8),
    onSecondaryContainer = Color(0xFF111C2B),
    tertiary = Color(0xFF1B7F3B),
    onTertiary = Color.White,
    background = Color(0xFFF2F3F8),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF2F3F8),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EA),
    onSurfaceVariant = Color(0xFF5A5E66),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F8FC),
    surfaceContainer = Color(0xFFE9EBF2),
    surfaceContainerHigh = Color(0xFFE6E8EF),
    surfaceContainerHighest = Color(0xFFE0E2EA),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFDADCE3),
)

private val dark = darkColorScheme(
    primary = Color(0xFF6BADF5),
    onPrimary = Color(0xFF003060),
    primaryContainer = Color(0xFF134A86),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBCC7DC),
    onSecondary = Color(0xFF263141),
    secondaryContainer = Color(0xFF2F3C50),
    onSecondaryContainer = Color(0xFFD8E3F8),
    tertiary = Color(0xFF5FD37F),
    onTertiary = Color(0xFF00390F),
    background = Color(0xFF0B0D10),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF0B0D10),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF2B2F36),
    onSurfaceVariant = Color(0xFFA6ABB5),
    surfaceContainerLowest = Color(0xFF1B1E23),
    surfaceContainerLow = Color(0xFF16181C),
    surfaceContainer = Color(0xFF16181C),
    surfaceContainerHigh = Color(0xFF23272D),
    surfaceContainerHighest = Color(0xFF2E3238),
    outline = Color(0xFF8D9199),
    outlineVariant = Color(0xFF33373E),
)

/** Tertiary is the "done" green. */
@Composable
fun NinovaTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
