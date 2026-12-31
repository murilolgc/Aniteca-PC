package app.aniteca.desktop

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*

/** Cartão cresce de leve quando o mouse passa por cima. */
@Composable fun hoverZoom(): Modifier {
    val src = remember { MutableInteractionSource() }
    val over by src.collectIsHoveredAsState()
    val s by animateFloatAsState(if (over) 1.05f else 1f, tween(180))
    return Modifier.hoverable(src).graphicsLayer { scaleX = s; scaleY = s }
}

/** A tela aparece em um esmaecer suave. */
@Composable fun fadeIn(key: Any?): Modifier {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, tween(350)) }
    return Modifier.graphicsLayer { alpha = a.value }
}

/** Página de um item no formato do site: capa grande, informações e episódios em grade. */
@Composable fun ItemPage(m: Model, book0: Item) {
    var dots by remember { mutableStateOf(false) }
    var report by remember(book0.pageUrl) { mutableStateOf(false) }
    var note by remember(book0.pageUrl) { mutableStateOf("") }
    var status by remember(book0.pageUrl) { mutableStateOf<String?>(null) }
    if (report) AlertDialog({ report = false }, title = { Text("Reportar erro") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Vai junto o endereço e o modelo desta página.")
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("O que aconteceu?") }, minLines = 3)
            status?.let { Text(it) }
        } },
        confirmButton = { TextButton({ status = "Enviando..."; m.reportError(book0, note) { status = it } }, enabled = status != "Enviando..." && status?.startsWith("Relato") != true) { Text("Enviar") } },
        dismissButton = { TextButton({ report = false }) { Text("Fechar") } })
    val lib = m.lib
    val libItem = lib.items.firstOrNull { it.pageUrl == book0.pageUrl }
    val book = libItem ?: book0
    val d = m.details[book.pageUrl]
    LaunchedEffect(book.pageUrl) { m.loadDetail(book) }
    val eps = d?.eps.orEmpty()
    val video = book.kind == Kind.VIDEO
    val prog = lib.progress.associateBy { it.pageUrl }
    val last = eps.filter { it.url in prog }.maxByOrNull { prog.getValue(it.url).updatedMs }
    val next = if (last != null && prog.getValue(last.url).done) eps.getOrNull(eps.indexOf(last) + 1) ?: last else last ?: eps.firstOrNull()
    val seasons = eps.map { it.season }.distinct().sorted()
    var season by remember(book.pageUrl, seasons) { mutableStateOf(next?.season ?: seasons.firstOrNull() ?: 0) }
    var menu by remember { mutableStateOf(false) }
    val list = eps.filter { it.season == season }
    LazyVerticalGrid(GridCells.Adaptive(260.dp), Modifier.fillMaxSize().then(fadeIn(book.pageUrl)), contentPadding = PaddingValues(bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(480.dp)) {
                Cover(book.thumb, book.sourceUrl, book.pageUrl, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .2f), Color.Black.copy(alpha = .65f), Color(0xFF0A0A0A)))))
                TextButton({ m.closeItem() }) { Text("← Voltar", color = Color.White) }
                Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 40.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row {
                            if (libItem == null) IconButton({ m.addItem(book, emptyList()) }) { Icon(Icons.Outlined.Add, "Adicionar à biblioteca", tint = Color.White) }
                            else IconButton({ m.toggleFav(book) }) { Icon(if (book.fav) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Favorito", tint = Color.White) }
                            IconButton({ openUrl(book.pageUrl) }) { Icon(Icons.Outlined.Share, "Abrir no navegador", tint = Color.White) }
                            Box {
                                IconButton({ dots = true }) { Icon(Icons.Outlined.MoreVert, "Mais opções", tint = Color.White) }
                                DropdownMenu(dots, { dots = false }) {
                                    DropdownMenuItem({ Text("Atualizar ${if (video) "episódios" else "capítulos"}") }, { dots = false; m.loadDetail(book, true) })
                                    if (libItem != null) {
                                        lib.categories.forEach { c ->
                                            val on = c.name in book.categories
                                            DropdownMenuItem({ Text((if (on) "☑ " else "☐ ") + c.name) }, { m.setCategories(setOf(book.pageUrl), if (on) book.categories - c.name else book.categories + c.name) })
                                        }
                                        DropdownMenuItem({ Text(if (book.adult) "Tirar marca NSFW" else "Marcar como NSFW") }, { dots = false; m.toggleItemAdult(book) })
                                        DropdownMenuItem({ Text("Remover da biblioteca") }, { dots = false; m.removeItems(setOf(book.pageUrl)); m.closeItem() })
                                    }
                                }
                            }
                        }
                        Button({ val n = next; if (n != null) m.openEpisode(book, n) else m.play(book, null) }, Modifier.fillMaxWidth(), enabled = next != null || (video && d != null),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                            Icon(Icons.Outlined.PlayArrow, null); Text((if (video) "Assistir" else "Ler") + (next?.let { " " + epName(it) } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton({ status = null; report = true }, Modifier.fillMaxWidth()) { Text("Reportar erro") }
                        Text(book.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold, maxLines = 3)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(d?.desc?.takeIf { it.isNotBlank() } ?: book.desc, maxLines = 5, overflow = TextOverflow.Ellipsis)
                        FireRow(Arrangement.spacedBy(8.dp)) {
                            val tags = d?.tags?.takeIf { it.isNotEmpty() } ?: book.tags
                            items(tags.size) { Surface(color = Color(0xFF222222), shape = RoundedCornerShape(8.dp)) { Text(tags[it].name, Modifier.padding(10.dp, 4.dp)) } }
                        }
                        Text("${eps.size} ${if (video) "episódios" else "capítulos"}" + if (seasons.size > 1) " · ${seasons.size} temporadas" else "", color = Color.Gray)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (d == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (seasons.size > 1) Box(Modifier.padding(horizontal = 40.dp)) {
                OutlinedButton({ menu = true }) { Text("Temporada $season ▾") }
                DropdownMenu(menu, { menu = false }) { seasons.forEach { s -> DropdownMenuItem({ Text("Temporada $s") }, { season = s; menu = false }) } }
            }
        }
        items(list.size) { n ->
            val e = list[n]
            Column(hoverZoom().padding(horizontal = 12.dp).clickable { m.openEpisode(book, e) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)), Alignment.Center) {
                    Cover(book.thumb, book.sourceUrl, book.pageUrl, Modifier.fillMaxSize())
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(48.dp), tint = Color.White)
                }
                Text(epName(e), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (prog[e.url]?.done == true) Text(if (video) "Visto" else "Lido", color = Color(0xFFFF8A1F), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
