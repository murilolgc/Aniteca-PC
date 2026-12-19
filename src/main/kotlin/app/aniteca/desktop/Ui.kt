package app.aniteca.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.net.URI

/** Abre um link no navegador do computador. */
fun openUrl(u: String) {
    fun viaShell() { try { ProcessBuilder("xdg-open", u).start() } catch (e: Exception) { } }
    try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) Desktop.getDesktop().browse(URI(u)) else viaShell()
    } catch (e: Exception) { viaShell() }
}

@Composable fun App(m: Model) {
    MaterialTheme(colorScheme = if (m.prefs.dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) { if (!m.loggedIn) LoginScreen(m) else MainScreen(m) }
    }
}

// ------------------------------------------------------------------ entrar
@Composable fun LoginScreen(m: Model) {
    var mail by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.width(400.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Aniteca", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Entre com a mesma conta do celular: a biblioteca e o progresso são os mesmos nos dois.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(mail, { mail = it }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { m.signIn(mail, pass) }))
                m.loginError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button({ m.signIn(mail, pass) }, Modifier.fillMaxWidth(), enabled = !m.busy && mail.isNotBlank() && pass.isNotEmpty()) {
                    if (m.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Entrar")
                }
                Text("Ainda não tem conta? Crie no app do celular (Ajustes → Conta e nuvem).", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ------------------------------------------------------------------ tela principal
@Composable fun MainScreen(m: Model) {
    val v = remember(m.lib, m.prefs.showAdult) { View(m.lib, m.prefs.showAdult) }
    LaunchedEffect(Unit) { while (true) { m.sync(); delay(2 * 60_000L) } }   // ao abrir e a cada 2 minutos
    LaunchedEffect(Unit) { while (true) { m.checkUpdate(false); delay(6 * 3_600_000L) } }   // versão nova do app: ao abrir e a cada 6 horas
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Aniteca", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(18.dp))
            listOf("📚 Biblioteca", "🔎 Buscar", "🔗 Fontes", "⚙ Conta").forEachIndexed { i, t -> FilterChip(m.tab == i, { m.tab = i }, { Text(t) }) }
            Spacer(Modifier.weight(1f))
            if (m.syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(m.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(380.dp))
            TextButton({ m.sync() }, enabled = !m.syncing) { Text("🔄 Sincronizar") }
        }
        HorizontalDivider()
        UpdateBanner(m)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (m.tab) { 0 -> LibraryScreen(m, v); 1 -> SearchScreen(m, v); 2 -> SourcesScreen(m, v); else -> AccountScreen(m, v) }
        }
        if (m.toastMsg.isNotBlank()) {
            HorizontalDivider()
            Text(m.toastMsg, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ------------------------------------------------------------------ aviso de versão nova
@Composable fun UpdateBanner(m: Model) {
    val u = m.update ?: return
    if (m.updDismissed) return
    val p = m.updProgress
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("🆕 Versão ${u.version} do Aniteca disponível (você tem a ${AppInfo.VERSION}).", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, Modifier.width(180.dp))
                    Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                } else {
                    Button({ m.installUpdate() }) { Text(when (u.kind) { "msi" -> "Baixar e instalar"; "deb" -> "Baixar e abrir instalador"; else -> "Baixar" }) }
                    TextButton({ m.showNotes = true }) { Text("Novidades") }
                    TextButton({ m.updDismissed = true }) { Text("Depois") }
                }
            }
            if (m.updMsg.isNotBlank()) Text(m.updMsg, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (m.showNotes) AlertDialog(onDismissRequest = { m.showNotes = false },
        title = { Text("Aniteca ${u.version}") },
        text = { SelectionContainer { Text(u.notes.ifBlank { "Sem notas nesta versão." }, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = { TextButton({ m.showNotes = false; m.installUpdate() }) { Text("Baixar e atualizar") } },
        dismissButton = { Row { TextButton({ openUrl(u.pageUrl) }) { Text("Página da versão") }; TextButton({ m.showNotes = false }) { Text("Fechar") } } })
}

// ------------------------------------------------------------------ peças comuns
@Composable fun Cover(url: String?, ref1: String, ref2: String, modifier: Modifier = Modifier) {
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(if (url.isNullOrBlank()) null else Images.peek(url)) }
    LaunchedEffect(url) { if (bmp == null && !url.isNullOrBlank()) bmp = Images.load(url, ref1, ref2) }
    Box(modifier.background(Color(0xFF1E1E22))) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable private fun Label(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(4.dp)) { Text(text, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = fg, style = MaterialTheme.typography.labelSmall) }
}

@Composable fun ItemCard(v: View, i: Item, selected: Boolean, onClick: () -> Unit) {
    val prog = remember(v, i) { v.lastProgress(i) }
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.clip(shape).then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)) {
            Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (i.hasNew()) Label("Novo", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                if (i.fav) Label("★", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
            }
            if (prog != null && progressFraction(prog) > 0f)
                LinearProgressIndicator(progress = { progressFraction(prog) }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp))
        }
        Text(i.title, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        Text(v.sourceName(i), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun ContinueCard(i: Item, p: Progress, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.width(130.dp).clip(shape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)) {
            Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.fillMaxSize())
            if (progressFraction(p) > 0f) LinearProgressIndicator(progress = { progressFraction(p) }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp))
        }
        Text(i.title, Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        Text(progressText(p), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ biblioteca
@OptIn(ExperimentalFoundationApi::class)
@Composable fun LibraryScreen(m: Model, v: View) {
    val visible = remember(v, m.kind, m.cat, m.query, m.favOnly, m.newOnly, m.sortAz) {
        val q = norm(m.query.trim())
        v.items.filter { i ->
            (m.kind == null || i.kind.noImage() == m.kind) && (m.cat == null || m.cat in i.categories) &&
                (!m.favOnly || i.fav) && (!m.newOnly || i.hasNew()) &&
                (q.isEmpty() || norm(i.title).contains(q) || norm(i.author).contains(q))
        }.let { l -> if (m.sortAz) l.sortedBy { norm(it.title) } else l.sortedByDescending { maxOf(it.updatedMs, it.addedMs) } }
    }
    val cont = remember(v) { v.continueList() }
    val cats = remember(v) { v.visibleCategories().map { it.name } }
    val plain = m.query.isBlank() && m.cat == null && m.kind == null && !m.favOnly && !m.newOnly
    val sel = m.selected?.let { u -> v.lib.items.firstOrNull { it.pageUrl == u } }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(m.query, { m.query = it }, Modifier.width(300.dp), label = { Text("Buscar na biblioteca (nome ou autor)") }, singleLine = true)
                    FilterChip(m.kind == null, { m.kind = null }, { Text("Tudo") })
                    FilterChip(m.kind == Kind.VIDEO, { m.kind = if (m.kind == Kind.VIDEO) null else Kind.VIDEO }, { Text("Anime") })
                    FilterChip(m.kind == Kind.COMIC, { m.kind = if (m.kind == Kind.COMIC) null else Kind.COMIC }, { Text("Mangá") })
                    FilterChip(m.favOnly, { m.favOnly = !m.favOnly }, { Text("★ Favoritos") })
                    FilterChip(m.newOnly, { m.newOnly = !m.newOnly }, { Text("Novidades") })
                    FilterChip(m.sortAz, { m.sortAz = !m.sortAz }, { Text(if (m.sortAz) "A–Z" else "Recentes") })
                    Spacer(Modifier.weight(1f))
                    Text("${visible.size} de ${v.items.size}", style = MaterialTheme.typography.labelMedium)
                }
                if (cats.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(m.cat == null, { m.cat = null }, { Text("Todas") }) }
                    items(cats) { c -> FilterChip(m.cat == c, { m.cat = if (m.cat == c) null else c }, { Text(c) }) }
                }
            }
            LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (plain && cont.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Continuar", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cont, key = { it.first.pageUrl }) { (i, p) -> ContinueCard(i, p) { m.selected = i.pageUrl } }
                        }
                        HorizontalDivider(Modifier.padding(top = 6.dp))
                    }
                }
                if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (v.items.isEmpty()) "A biblioteca está vazia. Use a aba Buscar para adicionar obras (elas aparecem também no celular)." else "Nada combina com esses filtros.", Modifier.padding(24.dp))
                }
                items(visible, key = { it.pageUrl }) { i -> ItemCard(v, i, i.pageUrl == m.selected) { m.selected = i.pageUrl } }
            }
        }
        if (sel != null) {
            VerticalDivider()
            DetailPanel(m, v, sel, Modifier.width(440.dp).fillMaxHeight())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun DetailPanel(m: Model, v: View, i: Item, modifier: Modifier = Modifier) {
    val clip = LocalClipboardManager.current
    var copied by remember(i.pageUrl) { mutableStateOf(false) }
    var confirm by remember(i.pageUrl) { mutableStateOf(false) }
    var newCat by remember(i.pageUrl) { mutableStateOf("") }
    var showAll by remember(i.pageUrl) { mutableStateOf(false) }
    val lp = remember(v, i) { v.lastProgress(i) }
    val st = m.eps[i.pageUrl]
    val cats = remember(v, i) { v.visibleCategories().filter { it.kind == null || it.kind == i.kind.noImage() } }
    val self = v.progressBy[i.pageUrl]
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Detalhes", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ m.selected = null }) { Text("✕ Fechar") }
        }
        Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.width(200.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)))
        Text(i.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (i.author.isNotBlank()) Text("✍ ${i.author}", style = MaterialTheme.typography.bodyMedium)
        Text(kindLabel(i.kind) + " · " + v.sourceName(i) + (if (v.isAdult(i)) " · +18" else "") + (if (i.hasNew()) " · novidade" else ""),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lp != null) {
            Text("Você parou em: " + progressText(lp), style = MaterialTheme.typography.bodyMedium)
            if (progressFraction(lp) > 0f) LinearProgressIndicator(progress = { progressFraction(lp) }, Modifier.fillMaxWidth())
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button({ openUrl(i.pageUrl) }) { Text("🌐 Abrir no navegador") }
            OutlinedButton({ clip.setText(AnnotatedString(i.pageUrl)); copied = true }) { Text(if (copied) "✓ Copiado" else "📋 Copiar link") }
            OutlinedButton({ m.toggleFav(i) }) { Text(if (i.fav) "★ Favorito" else "☆ Favoritar") }
        }

        HorizontalDivider()
        Text("Visto / lido", style = MaterialTheme.typography.titleSmall)
        Text("O que você marcar aqui vai para a nuvem e aparece no celular (e o que marcar no celular aparece aqui).", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (st == null || (!st.loading && st.list.isEmpty())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({ m.setDone(i.pageUrl, self?.done != true) }) { Text(if (self?.done == true) "↩ Desmarcar como visto" else "✓ Marcar como visto/lido") }
                OutlinedButton({ m.loadEpisodes(i) }) { Text(if (st?.error != null) "Tentar carregar a lista de novo" else "📃 Carregar episódios/capítulos") }
            }
            st?.error?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (st?.loading == true) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("Lendo a página…", style = MaterialTheme.typography.bodySmall)
        }
        if (st != null && st.list.isNotEmpty()) {
            val doneCount = st.list.count { v.progressBy[it.url]?.done == true }
            val next = st.list.sortedBy { it.number ?: Double.MAX_VALUE }.firstOrNull { v.progressBy[it.url]?.done != true }
            Text("$doneCount de ${st.list.size} vistos", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (next != null) Button({ m.openEpisode(i, next) }) { Text("▶ Próximo: " + next.title.take(28)) }
                OutlinedButton({ m.setDoneMany(i.pageUrl, st.list, true) }) { Text("Marcar todos") }
                OutlinedButton({ m.setDoneMany(i.pageUrl, st.list, false) }) { Text("Limpar") }
            }
            val shown = if (showAll) st.list else st.list.take(60)
            shown.forEach { ep ->
                val p = v.progressBy[ep.url]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(p?.done == true, { m.setDone(ep.url, it, i.pageUrl, ep.title) })
                    Column(Modifier.weight(1f)) {
                        Text(ep.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        if (p != null && !p.done && p.updatedMs > 0) Text(progressText(p), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ m.openEpisode(i, ep) }) { Text("Abrir") }
                }
            }
            if (!showAll && st.list.size > 60) TextButton({ showAll = true }) { Text("Mostrar todos (${st.list.size})") }
        }

        HorizontalDivider()
        Text("Categorias", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            cats.forEach { c -> FilterChip(c.name in i.categories, { m.toggleCategory(i, c.name) }, { Text(c.name) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(newCat, { newCat = it }, Modifier.weight(1f), label = { Text("Nova categoria") }, singleLine = true)
            OutlinedButton({ m.addCategory(newCat, i.kind); if (newCat.isNotBlank()) m.toggleCategory(i, newCat.trim()); newCat = "" }, enabled = newCat.isNotBlank()) { Text("＋") }
        }
        if (i.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            i.tags.forEach { t -> AssistChip({ if (t.url.isNotBlank()) openUrl(t.url) }, { Text(t.name) }) }
        }
        if (i.desc.isNotBlank()) SelectionContainer { Text(i.desc, style = MaterialTheme.typography.bodyMedium) }
        HorizontalDivider()
        TextButton({ confirm = true }) { Text("🗑 Remover da biblioteca", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Remover da biblioteca?") },
        text = { Text("\"${i.title}\" sai da biblioteca daqui e do celular (o progresso salvo fica na nuvem).") },
        confirmButton = { TextButton({ confirm = false; m.removeItem(i) }) { Text("Remover") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}

// ------------------------------------------------------------------ buscar
@Composable fun HitCard(s: Source, h: Hit, inLib: Boolean, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.clip(shape).then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)) {
            Cover(h.thumb, s.baseUrl, h.pageUrl, Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (inLib) Label("✓", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                if (h.adult) Label("+18", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            }
            if (h.thumb == null) Text("sem miniatura", Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(h.title, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        h.author?.takeIf { it.isNotBlank() }?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable fun SearchScreen(m: Model, v: View) {
    LaunchedEffect(Unit) { m.initSearch() }
    val k = m.sKind
    val pool = remember(v, k, m.prefs.showAdult) { v.lib.sources.filter { (m.prefs.showAdult || !it.adult) && (k == null || it.has(k)) }.sortedBy { norm(it.name) } }
    val sel = m.sOpen
    val focus = m.sFocus?.let { b -> m.rows.firstOrNull { it.source.baseUrl == b } }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(m.sQuery, { m.sQuery = it }, Modifier.weight(1f), label = { Text("Pesquisar nas suas fontes (nome ou autor)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { m.search() }))
                    Button({ m.search() }, enabled = m.sQuery.isNotBlank()) { Text(if (m.searching) "Buscando…" else "🔎 Buscar") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(k == null, { m.sKind = null }, { Text("Tudo") })
                    FilterChip(k == Kind.VIDEO, { m.sKind = if (k == Kind.VIDEO) null else Kind.VIDEO }, { Text("Anime") })
                    FilterChip(k == Kind.COMIC, { m.sKind = if (k == Kind.COMIC) null else Kind.COMIC }, { Text("Mangá") })
                }
                if (pool.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(m.sSources.isEmpty(), { m.sSources = emptySet() }, { Text("Todas as fontes") }) }
                    items(pool, key = { it.baseUrl }) { s ->
                        FilterChip(s.baseUrl in m.sSources, { m.sSources = if (s.baseUrl in m.sSources) m.sSources - s.baseUrl else m.sSources + s.baseUrl },
                            { Text((if (s.favorite) "★ " else "") + s.name) })
                    }
                }
            }
            HorizontalDivider()
            when {
                v.lib.sources.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nenhuma fonte cadastrada. Adicione links na aba Fontes (ou no celular: elas chegam aqui sozinhas).", Modifier.padding(24.dp)) }
                m.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Digite o nome (ou o autor) e clique em Buscar. A pesquisa é a mesma do celular.", Modifier.padding(24.dp)) }
                focus != null -> {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ m.sFocus = null }) { Text("◀ Todas as fontes") }
                        Text(focus.source.name + " · ${focus.hits.size} resultado(s)", style = MaterialTheme.typography.titleMedium)
                    }
                    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(focus.hits, key = { it.pageUrl }) { h -> HitCard(focus.source, h, h.pageUrl in v.libraryUrls, sel?.second?.pageUrl == h.pageUrl) { m.sOpen = focus.source to h } }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (focus.next != null) OutlinedButton({ m.loadMore(focus.source.baseUrl) }, enabled = !focus.loading) { Text(if (focus.loading) "Carregando…" else "Carregar mais") }
                                if (focus.note.isNotBlank()) Text(focus.note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(m.rows, key = { it.source.baseUrl }) { r ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.clickable { if (r.hits.isNotEmpty()) m.sFocus = r.source.baseUrl }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(r.source.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (r.loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                else Text("${r.hits.size} resultado(s)" + (if (r.hits.isNotEmpty()) " · ver só desta fonte ▸" else ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            r.error?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
                            if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (r.hits.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(r.hits, key = { it.pageUrl }) { h -> HitCard(r.source, h, h.pageUrl in v.libraryUrls, sel?.second?.pageUrl == h.pageUrl, Modifier.width(130.dp)) { m.sOpen = r.source to h } }
                                if (r.next != null) item { OutlinedButton({ m.loadMore(r.source.baseUrl) }, enabled = !r.loading) { Text(if (r.loading) "…" else "Mais ▸") } }
                            }
                        }
                    }
                }
            }
        }
        if (sel != null) {
            VerticalDivider()
            HitPanel(m, v, sel.first, sel.second, Modifier.width(420.dp).fillMaxHeight())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun HitPanel(m: Model, v: View, s: Source, h: Hit, modifier: Modifier = Modifier) {
    val clip = LocalClipboardManager.current
    var copied by remember(h.pageUrl) { mutableStateOf(false) }
    var chosen by remember(h.pageUrl) { mutableStateOf(setOf<String>()) }
    val inLib = h.pageUrl in v.libraryUrls
    val k = effKind(s, h)
    val cats = remember(v, k) { v.visibleCategories().filter { it.kind == null || it.kind == k } }
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Resultado", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ m.sOpen = null }) { Text("✕ Fechar") }
        }
        Cover(h.thumb, s.baseUrl, h.pageUrl, Modifier.width(200.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)))
        Text(h.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        h.author?.takeIf { it.isNotBlank() }?.let { Text("✍ $it", style = MaterialTheme.typography.bodyMedium) }
        Text(kindLabel(k) + " · " + s.name + (if (h.adult || s.adult) " · +18" else ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (inLib) {
            Text("✓ Já está na sua biblioteca.", style = MaterialTheme.typography.bodyMedium)
            Button({ m.tab = 0; m.selected = h.pageUrl; m.sOpen = null }) { Text("📚 Abrir na biblioteca") }
        } else {
            if (cats.isNotEmpty()) {
                Text("Categorias (opcional)", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    cats.forEach { c -> FilterChip(c.name in chosen, { chosen = if (c.name in chosen) chosen - c.name else chosen + c.name }, { Text(c.name) }) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({ m.addHit(s, h, chosen.toList()) }) { Text("＋ Adicionar à biblioteca") }
                OutlinedButton({ m.addHit(s, h, chosen.toList(), true) }) { Text("★ Adicionar aos favoritos") }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton({ openUrl(h.pageUrl) }) { Text("🌐 Abrir no navegador") }
            OutlinedButton({ clip.setText(AnnotatedString(h.pageUrl)); copied = true }) { Text(if (copied) "✓ Copiado" else "📋 Copiar link") }
        }
    }
}

// ------------------------------------------------------------------ fontes
@OptIn(ExperimentalLayoutApi::class)
@Composable fun SourcesScreen(m: Model, v: View) {
    var url by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
    var forced by remember { mutableStateOf<Kind?>(null) }
    var toRemove by remember { mutableStateOf<Source?>(null) }
    var loginFor by remember { mutableStateOf<Source?>(null) }
    val counts = remember(v) { v.lib.items.groupingBy { it.sourceUrl }.eachCount() }
    val list = remember(v) { v.lib.sources.filter { m.prefs.showAdult || !it.adult }.sortedBy { norm(it.name) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                Text("Adicionar fonte", style = MaterialTheme.typography.titleMedium)
                Text("Cole o link do site. O app procura a busca, o tipo e se é +18 sozinho (como no celular). Se não achar a busca, cole o link de busca com {q}, ex.: https://site.com/?s={q}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(url, { url = it }, Modifier.weight(2f), label = { Text("Link do site") }, singleLine = true)
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), label = { Text("Nome (opcional)") }, singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(forced == null, { forced = null }, { Text("Detectar tipo") })
                    FilterChip(forced == Kind.VIDEO, { forced = Kind.VIDEO }, { Text("Anime") })
                    FilterChip(forced == Kind.COMIC, { forced = Kind.COMIC }, { Text("Mangá") })
                    Spacer(Modifier.weight(1f))
                    Button({ m.addSource(url, name, forced); url = ""; name = "" }, enabled = url.isNotBlank() && !m.busy) {
                        if (m.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("＋ Adicionar")
                    }
                }
                HorizontalDivider(Modifier.padding(top = 6.dp))
                Text("${list.size} fonte(s) na conta (as mudanças aqui chegam ao celular e vice-versa).", style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(list, key = { it.baseUrl }) { s ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text((if (s.favorite) "★ " else "") + s.name, style = MaterialTheme.typography.titleSmall)
                Text(s.kindList.joinToString(" + ") { kindLabel(it) } + " · ${counts[s.baseUrl] ?: 0} na biblioteca" + (if (s.adult) " · +18" else "") +
                    (if (m.hasSiteLogin(s)) " · login neste PC ✓" else "") + (if (s.searchTemplate == null) " · sem busca automática" else ""),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.baseUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    OutlinedButton({ m.editSource(s) { it.copy(favorite = !it.favorite) } }) { Text(if (s.favorite) "★ Favorita" else "☆ Favoritar") }
                    FilterChip(s.has(Kind.VIDEO), { m.setSourceKinds(s, toggled(s, Kind.VIDEO)) }, { Text("Anime") })
                    FilterChip(s.has(Kind.COMIC), { m.setSourceKinds(s, toggled(s, Kind.COMIC)) }, { Text("Mangá") })
                    FilterChip(s.adult, { m.editSource(s) { it.copy(adult = !it.adult) } }, { Text("+18") })
                    TextButton({ if (m.hasSiteLogin(s)) m.siteLogout(s) else loginFor = s }) { Text(if (m.hasSiteLogin(s)) "Sair do site" else "🔑 Entrar no site") }
                    TextButton({ openUrl(s.baseUrl) }) { Text("Abrir") }
                    TextButton({ toRemove = s }) { Text("Remover", color = MaterialTheme.colorScheme.error) }
                }
            }
            HorizontalDivider()
        }
    }
    toRemove?.let { s ->
        val n = counts[s.baseUrl] ?: 0
        AlertDialog(onDismissRequest = { toRemove = null }, title = { Text("Remover a fonte \"${s.name}\"?") },
            text = { Text(if (n > 0) "Os $n item(ns) da biblioteca que vieram dela também saem (aqui e no celular), como no app do celular." else "Ela some daqui e do celular.") },
            confirmButton = { TextButton({ toRemove = null; m.removeSource(s) }) { Text("Remover") } },
            dismissButton = { TextButton({ toRemove = null }) { Text("Cancelar") } })
    }
    loginFor?.let { s ->
        var user by remember(s.baseUrl) { mutableStateOf("") }; var pass by remember(s.baseUrl) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { loginFor = null }, title = { Text("Entrar em ${s.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fica só neste computador (o do celular é separado).", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(user, { user = it }, label = { Text("Usuário ou e-mail") }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, label = { Text("Senha") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = { TextButton({ loginFor = null; m.siteLogin(s, user, pass) }, enabled = user.isNotBlank() && pass.isNotEmpty()) { Text("Entrar") } },
            dismissButton = { TextButton({ loginFor = null }) { Text("Cancelar") } })
    }
}

/** Tipos da fonte depois de ligar/desligar [k] (sempre sobra pelo menos um). */
private fun toggled(s: Source, k: Kind): List<Kind> {
    val cur = s.kindList
    return if (k in cur) cur.filter { it != k }.ifEmpty { cur } else cur + k
}

// ------------------------------------------------------------------ conta
@Composable private fun SettingSwitch(title: String, desc: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); Text(desc, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(on, change)
    }
}

@Composable fun AccountScreen(m: Model, v: View) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Conta", style = MaterialTheme.typography.titleLarge)
        Text("Conectado: ${m.email}", style = MaterialTheme.typography.bodyLarge)
        val l = v.lib
        Text("${l.items.count { it.epOf.isEmpty() }} itens · ${l.sources.size} fontes · ${l.categories.size} categorias · ${l.progress.size} registros de progresso", style = MaterialTheme.typography.bodyMedium)
        if (m.status.isNotBlank()) Text(m.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (m.unsynced) Text("Há mudanças que ainda vão subir para a nuvem (acontece sozinho em alguns segundos; ao fechar o app ele tenta mandar tudo).", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ m.sync() }, enabled = !m.syncing) { Text("🔄 Sincronizar agora") }
            OutlinedButton({ m.signOut() }) { Text("Sair da conta") }
        }
        HorizontalDivider()
        SettingSwitch("Mostrar conteúdo adulto (+18)", "Só vale neste computador. Desligado, itens, fontes e categorias +18 ficam escondidos (também na busca).", m.prefs.showAdult) { m.setPrefs(m.prefs.copy(showAdult = it)) }
        SettingSwitch("Tema escuro", "Só vale neste computador.", m.prefs.dark) { m.setPrefs(m.prefs.copy(dark = it)) }
        HorizontalDivider()
        Text("Atualizações", style = MaterialTheme.typography.titleMedium)
        Text("Versão instalada: ${AppInfo.VERSION}. O app olha sozinho se há versão nova (ao abrir e a cada 6 horas) e avisa no topo.", style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton({ m.checkUpdate(true) }, enabled = !m.checkingUpd && m.updProgress == null) { Text(if (m.checkingUpd) "Verificando…" else "🔄 Verificar atualizações") }
            m.update?.let { u -> Button({ m.updDismissed = false; m.installUpdate() }, enabled = m.updProgress == null) { Text("Atualizar para a ${u.version}") } }
        }
        if (m.updMsg.isNotBlank()) Text(m.updMsg, style = MaterialTheme.typography.labelMedium)
        HorizontalDivider()
        Text("Aniteca para PC ${AppInfo.VERSION}. Biblioteca, fontes, categorias, favoritos e progresso são os mesmos do celular, nos dois sentidos. " +
            "Ficam só em cada aparelho: downloads, logins de sites, +18 ligado/desligado e o tema. Ainda não assiste/lê dentro do app: abre no navegador.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
