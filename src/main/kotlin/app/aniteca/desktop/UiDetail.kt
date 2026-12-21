package app.aniteca.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*

/** "Episódio 12" detectado pelo app (do número que o site dá ou do que está no título/endereço), para aparecer embaixo do nome. */
private fun epLabelOf(e: Episode, word: String): String? {
    val n = e.number ?: Regex("(?:ep(?:is[oó]dio)?|cap(?:[ií]tulo)?|#)\\s*[-._]?\\s*(\\d+(?:[.,]\\d+)?)", RegexOption.IGNORE_CASE).find(e.title + " " + e.url)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        ?: return null
    return "$word ${fmtNum(n)}"
}

@Composable private fun ActionTile(icon: String, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, style = MaterialTheme.typography.titleLarge); Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable private fun SeasonDivider(n: Int, count: Int) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Temporada $n", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("$count " + (if (count == 1) "episódio" else "episódios"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Tela de uma obra (da biblioteca ou de um resultado da busca): capa, ações, descrição, tags e a lista de episódios/capítulos com temporadas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun DetailScreen(m: Model, book0: Item) {
    val lib = m.lib
    val libItem = lib.items.firstOrNull { it.pageUrl == book0.pageUrl }
    val book = libItem ?: book0
    val d = m.details[book.pageUrl]
    LaunchedEffect(book.pageUrl) { m.loadDetail(book) }
    val clip = LocalClipboardManager.current
    val eps = d?.eps.orEmpty()
    val desc = d?.desc?.takeIf { it.isNotBlank() } ?: book.desc
    val tags = d?.tags?.takeIf { it.isNotEmpty() } ?: book.tags
    val author = book.author.ifBlank { d?.author ?: "" }
    val video = book.kind == Kind.VIDEO
    var sortDesc by remember(book.pageUrl) { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }; var edit by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }; var copied by remember(book.pageUrl) { mutableStateOf(false) }
    val progBy = remember(lib.progress) { lib.progress.associateBy { it.pageUrl } }
    val seen = eps.mapNotNull { e -> progBy[e.url]?.let { e to it } }
    val last = seen.maxByOrNull { it.second.updatedMs }
    val nextEp = if (last == null) eps.firstOrNull() else if (last.second.done) eps.getOrNull(eps.indexOf(last.first) + 1) ?: last.first else last.first
    val started = last != null
    val newFrom = if (libItem?.hasNew() == true && eps.size > book.baseCount) book.baseCount else -1
    val idx = remember(eps) { eps.mapIndexed { i, e -> e.url to i }.toMap() }
    val list = if (sortDesc) eps.reversed() else eps
    val rows = remember(list) { epRows(list) }
    val noun = if (video) "episódio" else "capítulo"
    val srcName = lib.sources.firstOrNull { it.baseUrl == book.sourceUrl }?.name ?: ""
    val doneCount = eps.count { progBy[it.url]?.done == true }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 980.dp).fillMaxHeight(), contentPadding = PaddingValues(bottom = 110.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ m.closeItem() }) { Text("←  Voltar", style = MaterialTheme.typography.titleSmall) }
                    Spacer(Modifier.weight(1f))
                    if (eps.size > 1) TextButton({ sortDesc = !sortDesc }) { Text(if (sortDesc) "↓ Novos primeiro" else "↑ Antigos primeiro") }
                    Box {
                        TextButton({ menu = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("🌐 Abrir no navegador") }, { menu = false; openUrl(book.pageUrl) })
                            DropdownMenuItem({ Text(if (copied) "✓ Link copiado" else "📋 Copiar link") }, { clip.setText(AnnotatedString(book.pageUrl)); copied = true; menu = false })
                            DropdownMenuItem({ Text("🔄 Recarregar a lista") }, { menu = false; m.loadDetail(book, true) })
                            if (libItem != null) DropdownMenuItem({ Text("✎ Editar") }, { menu = false; edit = true })
                            if (eps.isNotEmpty()) {
                                DropdownMenuItem({ Text("✓ Marcar tudo como " + (if (video) "visto" else "lido")) }, { menu = false; m.setDoneEps(book, eps, true) })
                                DropdownMenuItem({ Text("○ Marcar tudo como " + (if (video) "não visto" else "não lido")) }, { menu = false; m.setDoneEps(book, eps, false) })
                            }
                            if (libItem != null) DropdownMenuItem({ Text("✖ Remover da biblioteca") }, { menu = false; confirmDel = true })
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Cover(book.thumb, book.sourceUrl, book.pageUrl, Modifier.width(150.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(book.title, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        if (author.isNotBlank()) Text(author, style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(kindName(book.kind) + (if (srcName.isNotBlank()) " • $srcName" else ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (newFrom >= 0) NewRibbon()
                            if (lib.settings.showAdult && lib.isAdult(book)) NsfwTag()
                        }
                        if (eps.isNotEmpty()) Text("$doneCount de ${eps.size} " + (if (video) "vistos" else "lidos"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
            item {
                val fav = libItem?.fav == true
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ActionTile(if (libItem != null) "💙" else "🤍", if (libItem != null) "Na biblioteca" else "Biblioteca") { pick = true }
                    ActionTile(if (fav) "⭐" else "☆", if (fav) "Favorito" else "Favoritar") { m.toggleFav(libItem ?: book) }
                    ActionTile("🌐", "Navegador") { openUrl(book.pageUrl) }
                    ActionTile("🔄", "Recarregar") { m.loadDetail(book, true) }
                }
            }
            if (desc.isNotBlank()) item { SelectionContainer { Text(desc, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            if (tags.isNotEmpty()) item {
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { t -> OutlinedCard(Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = t.url.isNotBlank()) { openUrl(t.url) }, shape = RoundedCornerShape(10.dp)) {
                        Text(t.name, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge) } }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${eps.size} $noun" + (if (eps.size == 1) "" else "s"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (d?.loading == true) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            if (d?.error != null) item { Text(d.error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            if (d != null && d.loaded && eps.isEmpty() && d.error == null) item {
                Text("Esta página não lista " + noun + "s que o app consiga ler (ou eles só aparecem no navegador interno do celular). Use \"Navegador\" para abrir o site.",
                    Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // sem lista, o próprio item pode ser marcado
            }
            if (d != null && d.loaded && eps.isEmpty()) item {
                val own = progBy[book.pageUrl]
                TextButton({ m.setDone(book.pageUrl, own?.done != true) }, Modifier.padding(horizontal = 8.dp)) { Text(if (own?.done == true) "○ Marcar como não " + (if (video) "visto" else "lido") else "✓ Marcar como " + (if (video) "visto" else "lido")) }
            }
            items(rows, key = { r -> when (r) { is EpRow.Season -> "season|" + r.n; is EpRow.Ep -> r.e.url } }) { r ->
                if (r is EpRow.Season) SeasonDivider(r.n, r.count)
                else {
                    val e = (r as EpRow.Ep).e
                    val prog = progBy[e.url]
                    val stt = prog?.let { statusOf(it, book.kind) }
                    val isNew = newFrom >= 0 && (idx[e.url] ?: -1) >= newFrom
                    val unseen = prog?.done != true
                    Row(Modifier.fillMaxWidth().clickable { m.openEpisode(book, e) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (unseen) MaterialTheme.colorScheme.primary else Color.Transparent))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(e.title, Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = if (unseen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                if (isNew) NewRibbon()
                            }
                            epLabelOf(e, if (video) "Episódio" else "Capítulo")?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            StatusLine(stt, Modifier.fillMaxWidth(0.6f))
                        }
                        TextButton({ m.setDone(e.url, unseen, book.pageUrl, epName(e)); if (unseen) m.toast("Marcado como " + (if (video) "visto" else "lido")) }) { Text(if (unseen) "✓" else "○") }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { if (eps.isNotEmpty()) nextEp?.let { m.openEpisode(book, it) } else openUrl(book.pageUrl) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            Text("▶  " + (if (started) "Continuar" else "Iniciar"), fontWeight = FontWeight.Bold)
        }
    }

    if (pick) {
        if (libItem != null) CategoryPickerDialog(m, book.kind, libItem.categories, "Categorias de \"${book.title}\"", { pick = false }) { c -> m.setCategories(setOf(book.pageUrl), c); pick = false }
        else CategoryPickerDialog(m, book.kind, emptyList(), "Adicionar \"${book.title}\" à biblioteca", { pick = false }) { c -> m.addItem(book, c); pick = false }
    }
    if (edit && libItem != null) EditItemDialog(m, libItem) { edit = false }
    if (confirmDel && libItem != null) AlertDialog({ confirmDel = false }, title = { Text("Remover da biblioteca?") },
        text = { Text("\"${libItem.title}\" sai da biblioteca daqui e do celular (o progresso salvo fica na nuvem).") },
        confirmButton = { TextButton({ confirmDel = false; m.removeItems(setOf(libItem.pageUrl)) }) { Text("Remover", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmDel = false }) { Text("Cancelar") } })
}

/** Tela da série (continuações agrupadas): os itens em ordem, com onde você parou em cada um. */
@Composable fun GroupScreen(m: Model, key: String) {
    val lib = m.lib
    var desc by remember { mutableStateOf(false) }
    val st = lib.settings
    val pool = remember(lib.items, st.showAdult) { lib.items.filter { lib.visible(it) } }
    val cl = remember(pool, st.groupSimilar) { if (st.groupSimilar) Similar.cluster(pool) else emptyMap() }
    val sorted = remember(pool, cl, key) { pool.filter { groupKeyOf(lib, it, cl) == key }.sortedBy { Similar.split(it.title).second ?: 0.0 } }
    LaunchedEffect(sorted.isEmpty()) { if (sorted.isEmpty()) m.groupKey = null }
    val shown = if (desc) sorted.reversed() else sorted
    val base = sorted.firstOrNull()?.let { Similar.split(it.title).first } ?: ""
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 980.dp).fillMaxHeight().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ m.groupKey = null }) { Text("←  Voltar") }
                Text(base, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                TextButton({ desc = !desc }) { Text(if (desc) "↓ Novos primeiro" else "↑ Antigos primeiro") }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(shown, key = { it.pageUrl }) { i ->
                    val status = libStatus(lib, i)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { m.openItem(i) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box { Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.size(width = 84.dp, height = 56.dp).clip(RoundedCornerShape(8.dp)))
                            if (i.hasNew()) Box(Modifier.padding(2.dp)) { NewRibbon() } }
                        Column(Modifier.weight(1f)) {
                            Text((if (status?.done == true) "✓ " else "") + i.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            StatusLine(status, Modifier.fillMaxWidth(0.6f))
                        }
                        ItemMenu(m, lib, i, status)
                    }
                }
            }
        }
    }
}
