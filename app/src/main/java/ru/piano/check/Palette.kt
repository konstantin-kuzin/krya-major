package ru.piano.check

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Цвета берета и клюва Клавы. Для небольших надписей на светлом фоне нужен более тёмный фиолетовый.
internal val Beret = Color(0xFFC452AF)
internal val Beak = Color(0xFFFD8601)
internal val Accent = Color(0xFF902578)
internal val Plum = Color(0xFF430D35)
internal val Ink = Color(0xFF23071F)
internal val KeyBlack = Color(0xFF483344)
internal val Muted = Color(0xFF665263)
internal val Ivory = Color(0xFFFFFCE5)
internal val Sunshine = Color(0xFFEFDFAC)
internal val Background = Color(0xFFF4EED9)
internal val Lilac = Color(0xFFFBEAF7)
internal val LilacStrong = Color(0xFFF3C7E9)
internal val Apricot = Color(0xFFFFE6CC)

internal val PianoColors = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    primaryContainer = Lilac, onPrimaryContainer = Plum,
    secondary = Beret, onSecondary = Color.White,
    secondaryContainer = Beret, onSecondaryContainer = Color.White,
    tertiary = Beak, onTertiary = Plum,
    tertiaryContainer = Apricot, onTertiaryContainer = Plum,
    background = Background, onBackground = Ink,
    surface = Color.White, onSurface = Ink, surfaceTint = Beret,
    surfaceVariant = Lilac, onSurfaceVariant = Muted,
    outline = Accent, outlineVariant = LilacStrong
)

@Composable
internal fun actionButtonColors() = ButtonDefaults.buttonColors(containerColor = Beret, contentColor = Color.White)
