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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.flow.distinctUntilChanged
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

/** Buscar, como no celular: tipo, barra com completar automático, Fixado / Todas / Há resultados, filtros e uma linha por fonte. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun SearchScreen(m: Model) {
    val st = m.search
    val lib = m.lib
    val k = st.kind
    var showFilters by remember { mutableStateOf(false) }
    val pool = st.visibleSources(k)
    val libUrls = remember(lib.items) { lib.items.map { it.pageUrl }.toHashSet() }
    val suggPool = remember(lib.settings.searchHistory, lib.items, lib.seen, st.results.size) {
        (lib.settings.searchHistory + lib.items.map { it.title } + lib.seen.map { it.title } + st.results.map { it.second.title }).filter { it.isNotBlank() }.distinct() }
    val shown = st.results.filter { (s, h) -> (lib.settings.showAdult || !h.adult) && hitFits(s, h, k) }
        .map { (s, h) -> s to (if (h.kind == null && s.kindList.size > 1) h.copy(kind = k) else h) }
    val bySrc = shown.groupBy({ it.first.baseUrl }, { it.second })
    val rows = st.searched.filter { it.has(k) }.map { it to (bySrc[it.baseUrl] ?: emptyList()) }.filter { !st.onlyResults || it.second.isNotEmpty() }
    val open = st.expanded?.let { b -> lib.sources.firstOrNull { it.baseUrl == b } }
    val openHits = open?.let { bySrc[it.baseUrl] } ?: emptyList()
    val grid = lib.settings.gridView
    fun openHit(s: Source, h: Hit) = m.openItem(m.itemOfHit(s, h))

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (open == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                activeKinds().forEach { t -> FilterChip(k == t, { st.chooseKind(t) }, { Text(kindLabel(t)) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (open != null) TextButton({ st.closeExpanded() }) { Text("← Voltar") }
                AutoCompleteField(st.q, { st.q = it }, if (st.tagMode) emptyList() else suggPool, Modifier.weight(1f),
                    label = { Text(if (open != null) "Buscar só em ${open.name}" else if (st.tagMode) "Tag (ex.: Ação)" else "Nome, autor ou categoria") },
                    onSearch = { st.go() })
                OutlinedButton({ showFilters = !showFilters }) { Text(if (st.tagMode) "Filtros •" else "Filtros") }
                Button({ st.go() }, enabled = !st.busy && st.q.isNotBlank()) { Text("🔎 Buscar") }
            }
            if (st.busy || st.loadingMore) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (open == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(st.pinnedOnly, { st.pinnedOnly = true }, { Text("📌 Fixado") })
                FilterChip(!st.pinnedOnly, { st.pinnedOnly = false }, { Text("Todas") })
                FilterChip(st.onlyResults, { st.onlyResults = !st.onlyResults }, { Text("Há resultados") })
            }
            if (showFilters) SearchFilters(m, pool)
            if (open == null) {
                if (st.label.isNotBlank()) Text(st.label, style = MaterialTheme.typography.labelLarge)
                if (st.info.isNotBlank()) Text(st.info, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        HorizontalDivider()
        when {
            lib.sources.isEmpty() -> Hint("Nenhuma fonte cadastrada. Adicione links na aba Fontes (ou no celular: elas chegam aqui sozinhas).")
            pool.isEmpty() -> Hint("Nenhuma fonte de ${kindLabel(k)} ainda. Na aba Fontes, escolha o tipo de cada fonte.")
            open != null -> {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(open.name, style = MaterialTheme.typography.titleMedium)
                        Text("${openHits.size} resultado(s)" + (if (st.loadingMore) " · carregando mais…" else ""), style = MaterialTheme.typography.labelSmall)
                        st.problems[open.baseUrl]?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
                    }
                    AssistChip({ m.setGridView(!grid) }, { Text(if (grid) "☰ Lista" else "▦ Blocos") })
                }
                val gridState = rememberLazyGridState(); val listState = rememberLazyListState()
                // chegou perto do fim: carrega mais páginas desta fonte
                LaunchedEffect(open.baseUrl, grid, openHits.size, st.moreTick) {
                    snapshotFlow { (if (grid) gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index else listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index) ?: 0 }
                        .distinctUntilChanged().collect { last -> if (openHits.isNotEmpty() && last >= openHits.size - 4) st.loadMore(open.baseUrl) }
                }
                if (grid) LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(openHits, key = { it.pageUrl }) { h -> HitCard(open, h, h.pageUrl in libUrls) { openHit(open, h) } }
                } else LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(openHits, key = { it.pageUrl }) { h -> HitLine(open, h, h.pageUrl in libUrls) { openHit(open, h) } }
                }
            }
            st.searched.isEmpty() -> Hint(if (st.busy) "Pesquisando…" else "Digite o nome, o autor ou a categoria e clique em Buscar.")
            rows.isEmpty() -> Hint(if (st.busy) "Pesquisando…" else "Nenhum resultado.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(rows, key = { it.first.baseUrl }) { (s, hits) -> SourceRow(st, s, hits, libUrls) { h -> openHit(s, h) } }
            }
        }
    }
}

@Composable private fun Hint(text: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text(text, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Uma linha da busca: o nome da fonte em cima e os resultados numa roleta horizontal. */
@Composable private fun SourceRow(st: SearchState, s: Source, hits: List<Hit>, libUrls: Set<String>, onOpen: (Hit) -> Unit) {
    val state: LazyListState = rememberLazyListState()
    LaunchedEffect(state, hits.size, st.moreTick) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.distinctUntilChanged()
            .collect { last -> if (hits.isNotEmpty() && last >= hits.size - 3) st.loadMore(s.baseUrl) }
    }
    val finished = s.baseUrl in st.done
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { st.open(s) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (!finished) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text((if (hits.isEmpty()) "" else "${hits.size} ") + "›", style = MaterialTheme.typography.labelMedium)
        }
        st.problems[s.baseUrl]?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
        if (hits.isEmpty()) Text(if (finished) "Sem resultados" else "Pesquisando…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else FireRow(horizontalArrangement = Arrangement.spacedBy(10.dp), state = state) {
            items(hits, key = { it.pageUrl }) { h -> HitCard(s, h, h.pageUrl in libUrls, Modifier.width(130.dp)) { onOpen(h) } }
        }
    }
}

/** Resultado em linha (visualização em lista). */
@Composable private fun HitLine(s: Source, h: Hit, inLib: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(h.thumb, s.baseUrl, h.pageUrl, Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f)) {
            Text(h.title, maxLines = 2)
            h.author?.takeIf { it.isNotBlank() }?.let { Text("✍ $it", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
            if (inLib) Text("✓ Na biblioteca", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (h.adult) NsfwTag()
    }
}

/** Filtros da busca: tag, categorias, só nomes parecidos e autor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun SearchFilters(m: Model, pool: List<Source>) {
    val st = m.search
    val lib = m.lib
    var showCats by remember { mutableStateOf(false) }; var catSrc by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(st.tagMode, { st.tagMode = !st.tagMode }, { Text("🏷 Buscar por tag") })
            AssistChip({ showCats = !showCats }, { Text(if (showCats) "📂 Esconder" else "📂 Categorias" + (if (st.catMatches.isNotEmpty()) " (${st.catMatches.size})" else "")) })
            AssistChip({ m.setFilterByName(!lib.settings.filterByName) }, { Text(if (lib.settings.filterByName) "🎯 Só nomes parecidos" else "🎯 Tudo do site") })
            AssistChip({ m.setSearchAuthor(!lib.settings.searchAuthor) }, { Text(if (lib.settings.searchAuthor) "👤 Autor: buscando" else "👤 Autor: não") })
        }
        if (showCats) {
            if (st.catMatches.isNotEmpty()) {
                Text("Combinam com a busca:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { st.catMatches.forEach { (s, c) -> AssistChip({ st.browse(s, c) }, { Text("${c.name} · ${s.name}") }) } }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { pool.forEach { s -> FilterChip(catSrc == s.baseUrl, { catSrc = s.baseUrl }, { Text(s.name) }) } }
            pool.firstOrNull { it.baseUrl == catSrc }?.let { s ->
                if (s.cats.isEmpty()) AssistChip({ st.findCats(s) }, { Text(if (st.findingCats == s.baseUrl) "Procurando…" else "Procurar categorias em ${s.name}") })
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { s.cats.forEach { c -> AssistChip({ st.browse(s, c) }, { Text(c.name) }) } }
            }
        }
    }
}
