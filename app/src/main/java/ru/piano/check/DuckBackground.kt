package ru.piano.check

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap

internal enum class DuckPattern(val base: Color, val opacity: Float) {
    HOME(Sunshine, .23f),
    MENU(Background, .32f)
}

@Composable
internal fun Modifier.duckBackground(pattern: DuckPattern): Modifier {
    val context = LocalContext.current
    // Растеризуем один фрагмент в масштабе экрана и повторяем без растяжения.
    val ducks = remember(context, LocalDensity.current.density) {
        val tile = checkNotNull(context.getDrawable(R.drawable.duck_pattern)).toBitmap()
        ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
    return background(pattern.base).background(ducks, alpha = pattern.opacity)
}
