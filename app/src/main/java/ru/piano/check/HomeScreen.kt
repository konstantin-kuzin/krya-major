package ru.piano.check

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

// Один бесшовный слой зерна на всю карточку. При перерисовке узор не меняется.
private val paperGrain by lazy {
    val size = 192
    val random = Random(42)
    val pixels = IntArray(size * size) {
        val gray = random.nextInt(256)
        android.graphics.Color.rgb(gray, gray, gray)
    }
    val tile = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

@OptIn(ExperimentalTextApi::class)
private val CardFont = FontFamily(Font(R.font.nunito, weight = FontWeight.Black,
    variationSettings = FontVariation.Settings(FontVariation.weight(1000))))

@Composable
internal fun HomeScreen(
    panel: Panel, connect: () -> Unit,
    melodies: () -> Unit, train: () -> Unit, lessons: () -> Unit
) {
    var help by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().duckBackground(DuckPattern.HOME), contentAlignment = Alignment.TopCenter) {
        val screenWidth = maxWidth
        val scaledWidth = screenWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
        val available = maxHeight
        val short = available < 380.dp
        val inset = when {
            screenWidth >= 1000.dp -> 40.dp
            screenWidth >= 600.dp -> 24.dp
            else -> 12.dp
        }
        val verticalInset = if (short) 6.dp else inset / 2
        Column(Modifier.widthIn(max = 1232.dp).fillMaxSize()
            .padding(horizontal = inset, vertical = verticalInset)
            .padding(bottom = if (panel.screen) verticalInset else 0.dp)) {
            val stacked = !panel.screen && scaledWidth < 600.dp && available >= 550.dp
            if (stacked) {
                HomeLogo(Modifier.fillMaxWidth().height(88.dp).padding(bottom = 8.dp).wrapContentSize())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                val showLogo = !stacked && (panel.screen || scaledWidth >= 340.dp)
                if (showLogo) {
                    val fullLogo = scaledWidth >= if (panel.screen) 380.dp else 600.dp
                    HomeLogo(Modifier.weight(1f).height(when {
                        available < 280.dp -> 48.dp
                        screenWidth >= 800.dp && available >= 520.dp -> 88.dp
                        else -> 60.dp
                    }).wrapContentSize(Alignment.CenterStart), fullLogo)
                }
                Button(onClick = connect, contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = actionButtonColors(),
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    if (panel.input.verified) {
                        Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(when {
                        panel.input.verified -> "MIDI подключён"
                        panel.link == Link.LISTENING -> "Проверить MIDI"
                        else -> "Подключить MIDI"
                    }, fontSize = if (screenWidth >= 600.dp) 16.sp else 14.sp)
                }
                Spacer(Modifier.width(4.dp))
                MidiHelpButton { help = true }
            }
            HomeCards(Modifier.weight(1f).fillMaxWidth(), melodies, train, lessons)
        }
    }
    if (help) HelpDialog { help = false }
}

// В надписи почти нет зелёного. По этому каналу отделяем буквы от белого фона PNG.
private val wordmarkFilter = ColorFilter.colorMatrix(ColorMatrix().apply {
    this[3, 1] = -1.25f
    this[3, 3] = 0f
    this[3, 4] = 305f
})

@Composable
private fun HomeLogo(modifier: Modifier, full: Boolean = true) {
    val title = stringResource(R.string.app_name)
    if (!full) {
        Image(painterResource(R.drawable.klava), title,
            modifier.padding(2.dp).aspectRatio(1f).clip(RoundedCornerShape(26)))
        return
    }

    // В krya_major.png (2172 × 724) значок и надпись лежат на одной белой подложке.
    // Рисуем значок отдельно, чтобы сохранить белые перья и клавиши.
    val logo = ImageBitmap.imageResource(R.drawable.krya_major)
    val icon = remember(logo) { BitmapPainter(logo, IntOffset(33, 71), IntSize(502, 601)) }
    val name = remember(logo) { BitmapPainter(logo, IntOffset(538, 0), IntSize(logo.width - 538, logo.height)) }
    Row(modifier.padding(2.dp).aspectRatio(3f), verticalAlignment = Alignment.CenterVertically) {
        Image(icon, null, Modifier.fillMaxHeight(601f / 724).aspectRatio(502f / 601)
            .clip(RoundedCornerShape(31)))
        Image(name, title, Modifier.weight(1f).fillMaxHeight(), colorFilter = wordmarkFilter)
    }
}

@Composable
internal fun MidiHelpButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_help), "Подсказка по подключению MIDI", tint = Accent,
            modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun HomeCards(modifier: Modifier, melodies: () -> Unit, train: () -> Unit, lessons: () -> Unit) {
    BoxWithConstraints(modifier.padding(top = 8.dp), contentAlignment = Alignment.Center) {
        val gap = if (maxWidth >= 880.dp) 20.dp else 12.dp
        val across = maxHeight < maxWidth * 1.12f
        val width = if (across) (maxWidth - gap * 2) / 3 else maxWidth
        val height = if (across) maxHeight else (maxHeight - gap * 2) / 3
        val cardHeight = minOf(height, width * 1.44f)
        val cardWidth = minOf(width, cardHeight * 1.5f)
        val item = Modifier.size(cardWidth, cardHeight)

        // Подпись занимает около пятой части высоты. Выбираем рисунки по месту над ней.
        val wide = cardWidth >= cardHeight * .90f
        val pictures = if (wide) {
            listOf(painterResource(R.drawable.klava_piano), painterResource(R.drawable.klava_metronome),
                painterResource(R.drawable.klava_book))
        } else {
            val sheet = ImageBitmap.imageResource(R.drawable.klava_cards)
            remember(sheet) {
                val panelWidth = sheet.width / 3
                List(3) { i ->
                    BitmapPainter(sheet, IntOffset(i * panelWidth + 1, 0), IntSize(panelWidth - 2, sheet.height))
                }
            }
        }

        @Composable fun Cards() {
            HomeCard("Мелодии", pictures[0], Color(0xFFF2B6FE), item, wide, melodies)
            HomeCard(stringResource(R.string.trainers), pictures[1], Color(0xFFFFC388), item, wide, train)
            HomeCard("Уроки", pictures[2], Color(0xFF9EF1E2), item, wide, lessons)
        }

        if (across) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) { Cards() }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { Cards() }
        }
    }
}

@Composable
private fun HomeCard(title: String, picture: Painter, color: Color, modifier: Modifier,
                     wide: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(26.dp),
        color = color, contentColor = Plum) {
        BoxWithConstraints {
            val labelSize = minOf(maxWidth / 7.6f, maxHeight * .14f)
            val fontSize = with(LocalDensity.current) { labelSize.toSp().value.coerceAtMost(38f).sp }
            val ratio = picture.intrinsicSize.width / picture.intrinsicSize.height
            val padding = maxHeight * .04f
            Column(Modifier.fillMaxSize().drawBehind {
                drawRect(paperGrain, alpha = .10f, blendMode = BlendMode.Overlay)
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // При нехватке ширины убираем только свободные поля по бокам рисунка.
                    val aspect = if (wide) (maxWidth / maxHeight).coerceIn(ratio * .8f, ratio) else ratio
                    Image(picture, null, Modifier.aspectRatio(aspect), contentScale = ContentScale.Crop)
                }
                Text(title, Modifier.padding(bottom = padding), fontFamily = CardFont,
                    fontWeight = FontWeight.Black, fontSize = fontSize, lineHeight = fontSize * 1.12f,
                    maxLines = 1)
            }
        }
    }
}
