package app.aniteca.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*

/** Cartão de um resultado da busca: capa com o título por cima, ✓ se já está na biblioteca, +18 quando o site marca assim. */
@Composable fun HitCard(s: Source, h: Hit, inLib: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(modifier.aspectRatio(2f / 3f).clip(shape).clickable(onClick = onClick)) {
        Cover(h.thumb, s.baseUrl, h.pageUrl, Modifier.fillMaxSize())
        CoverTitle(h.title)
        Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (inLib) CoverBadge("✓ Na biblioteca", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
        }
        if (h.adult) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { NsfwTag() }
        if (h.thumb == null) Text("sem capa", Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Buscar: a mesma pesquisa do celular, em linhas por fonte; tocar no nome de uma fonte abre só ela (e a busca passa a valer só nela). */
@Composable fun SearchScreen(m: Model) {
    LaunchedEffect(Unit) { m.initSearch() }
    val lib = m.lib
    val k = m.sKind
    val pool = remember(lib.sources, k, lib.settings.showAdult) { lib.sources.filter { (lib.settings.showAdult || !it.adult) && (k == null || it.has(k)) }.sortedBy { Rel.norm(it.name) } }
    val libUrls = remember(lib.items) { lib.items.map { it.pageUrl }.toHashSet() }
    val focus = m.sFocus?.let { b -> m.rows.firstOrNull { it.source.baseUrl == b } }
    val focusSrc = m.sFocus?.let { b -> lib.sources.firstOrNull { it.baseUrl == b } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (focusSrc != null) TextButton({ m.sFocus = null }) { Text("←") }
                OutlinedTextField(m.sQuery, { m.sQuery = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text(if (focusSrc != null) "Pesquisar só em ${focusSrc.name}" else "Pesquisar nas suas fontes (nome ou autor)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { m.search() }))
                Button({ m.search() }, enabled = m.sQuery.isNotBlank()) { Text(if (m.searching) "Buscando…" else "🔎 Buscar") }
            }
            if (focusSrc == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(k == null, { m.sKind = null }, { Text("Tudo") })
                    FilterChip(k == Kind.VIDEO, { m.sKind = if (k == Kind.VIDEO) null else Kind.VIDEO }, { Text("Animes") })
                    FilterChip(k == Kind.COMIC, { m.sKind = if (k == Kind.COMIC) null else Kind.COMIC }, { Text("Mangás") })
                    if (Gate.images) FilterChip(k == Kind.IMAGE, { m.sKind = if (k == Kind.IMAGE) null else Kind.IMAGE }, { Text("Imagens") })
                }
                if (pool.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(m.sSources.isEmpty(), { m.sSources = emptySet() }, { Text("Todas as fontes") }) }
                    items(pool, key = { it.baseUrl }) { s ->
                        FilterChip(s.baseUrl in m.sSources, { m.sSources = if (s.baseUrl in m.sSources) m.sSources - s.baseUrl else m.sSources + s.baseUrl },
                            { Text((if (s.favorite) "★ " else "") + s.name) })
                    }
                }
            }
        }
        HorizontalDivider()
        when {
            lib.sources.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nenhuma fonte cadastrada. Adicione links na aba Fontes (ou no celular: elas chegam aqui sozinhas).", Modifier.padding(24.dp)) }
            m.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Digite o nome (ou o autor) e clique em Buscar. A pesquisa é a mesma do celular.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            focus != null -> {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(focus.source.name + " · ${focus.hits.size} resultado(s)", style = MaterialTheme.typography.titleMedium)
                    if (focus.loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(focus.hits, key = { it.pageUrl }) { h -> HitCard(focus.source, h, h.pageUrl in libUrls) { m.openItem(m.itemOfHit(focus.source, h)) } }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (focus.next != null) OutlinedButton({ m.loadMore(focus.source.baseUrl) }, enabled = !focus.loading) { Text(if (focus.loading) "Carregando…" else "Carregar mais") }
                            if (focus.error != null) Text(focus.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                            if (focus.note.isNotBlank()) Text(focus.note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(m.rows, key = { it.source.baseUrl }) { r ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.clickable { if (r.hits.isNotEmpty() || r.next != null) m.sFocus = r.source.baseUrl }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(r.source.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (r.loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            else Text("${r.hits.size} resultado(s)" + (if (r.hits.isNotEmpty()) " · ver só desta fonte ▸" else ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        r.error?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
                        if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.hits.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(r.hits, key = { it.pageUrl }) { h -> HitCard(r.source, h, h.pageUrl in libUrls, Modifier.width(130.dp)) { m.openItem(m.itemOfHit(r.source, h)) } }
                            if (r.next != null) item { OutlinedButton({ m.loadMore(r.source.baseUrl) }, enabled = !r.loading) { Text(if (r.loading) "…" else "Mais ▸") } }
                        }
                    }
                }
            }
        }
    }
}
