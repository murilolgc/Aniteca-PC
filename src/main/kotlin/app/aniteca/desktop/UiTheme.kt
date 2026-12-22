package app.aniteca.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*

/** Tema "Aniteca" (o mesmo do celular, estilo Aniyomi): escuro azulado, cantos arredondados. */
@Composable fun AnitecaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFFF8A1F), onPrimary = Color(0xFF1A0800),
            primaryContainer = Color(0xFF6A2A00), onPrimaryContainer = Color(0xFFFFE1B8),
            secondary = Color(0xFFBEC6DC), onSecondary = Color(0xFF283141),
            secondaryContainer = Color(0xFF3A2418), onSecondaryContainer = Color(0xFFFFE1B8),
            tertiary = Color(0xFFFFD23F), onTertiary = Color(0xFF3F2844),
            background = Color(0xFF0A0A0A), onBackground = Color(0xFFE2E2E9),
            surface = Color(0xFF0A0A0A), onSurface = Color(0xFFE2E2E9),
            surfaceVariant = Color(0xFF2B2B2B), onSurfaceVariant = Color(0xFFC4C6D0),
            surfaceContainer = Color(0xFF171717), surfaceContainerHigh = Color(0xFF222222), surfaceContainerHighest = Color(0xFF2B2B2B),
            surfaceContainerLow = Color(0xFF121212), surfaceContainerLowest = Color(0xFF000000),
            outline = Color(0xFF8E9099), outlineVariant = Color(0xFF44474E)),
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)),
        content = content)
}

/** Capa que se carrega sozinha (com o endereço da fonte como "Referer", que muitos sites exigem). */
@Composable fun Cover(url: String?, ref1: String, ref2: String, modifier: Modifier = Modifier) {
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(if (url.isNullOrBlank()) null else Images.peek(url)) }
    LaunchedEffect(url) { if (bmp == null && !url.isNullOrBlank()) bmp = Images.load(url, ref1, ref2) }
    Box(modifier.background(Color(0xFF1E2127))) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable fun CoverBadge(text: String, bg: Color, fg: Color) =
    Text(text, Modifier.background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp), color = fg, style = MaterialTheme.typography.labelSmall)

@Composable fun NsfwTag() = Text("NSFW", Modifier.background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)

@Composable fun NewRibbon() = CoverBadge("Novo", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)

/** Título escrito sobre a parte de baixo da capa, em cima de um degradê escuro. */
@Composable fun BoxScope.CoverTitle(text: String) =
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)))).padding(start = 6.dp, end = 6.dp, top = 22.dp, bottom = 6.dp)) {
        Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }

/** Linha de estado: onde parou (minuto/página), duração, e se já viu/leu por completo. */
@Composable fun StatusLine(s: Status?, modifier: Modifier = Modifier) {
    if (s == null) return
    Column(modifier) {
        Text(s.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
            color = if (s.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
        s.frac?.let { f -> LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().height(3.dp)) }
    }
}

/** Capas em camadas, como uma pasta: a do "1" na frente e as seguintes aparecendo por trás. */
@Composable fun StackedCover(items: List<Item>, modifier: Modifier = Modifier) {
    val list = items.take(3)
    val n = maxOf(1, list.size); val d = 8 * (n - 1)
    Box(modifier.aspectRatio(2f / 3f)) {
        for (i in (n - 1) downTo 0) {
            val it = list.getOrNull(i)
            Cover(it?.thumb, it?.sourceUrl ?: "", it?.pageUrl ?: "",
                Modifier.fillMaxSize().padding(start = (8 * i).dp, end = (d - 8 * i).dp, top = (d - 8 * i).dp, bottom = (8 * i).dp).clip(RoundedCornerShape(6.dp)))
        }
    }
}

/** Botão ⋮ com um menu de ações. */
@Composable fun CompactMenu(entries: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton({ open = true }) { Text("⋮", style = MaterialTheme.typography.titleMedium) }
        DropdownMenu(open, { open = false }) {
            entries.forEach { (label, act) -> DropdownMenuItem({ Text(label) }, { open = false; act() }) }
        }
    }
}

@Composable fun SectionLabel(text: String) =
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
