package app.aniteca.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Biblioteca no estilo do tema "Aniteca" do celular: título do tipo (Animes/Mangás) com seta, 🔎, filtros/ordem/visualização,
 * abas de categoria, séries agrupadas, status de onde você parou e seleção de várias obras (segurar uma capa).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun LibraryScreen(m: Model) {
    val lib = m.lib
    val st = lib.settings
    val type = st.libraryType.coerceIn(0, 1)
    val kind = if (type == 0) Kind.VIDEO else Kind.COMIC
    var typeMenu by remember { mutableStateOf(false) }; var filterMenu by remember { mutableStateOf(false) }; var moreMenu by remember { mutableStateOf(false) }
    var newCat by remember { mutableStateOf(false) }; var editCat by remember { mutableStateOf<Category?>(null) }; var delCat by remember { mutableStateOf<String?>(null) }
    var pickCats by remember { mutableStateOf(false) }; var confirmDel by remember { mutableStateOf(false) }
    LaunchedEffect(type) { m.checkNew() }

    val catSel = st.libraryCat.let { c -> if ((c.startsWith("c:") && lib.categories.none { it.name == c.drop(2) }) || (c == "nsfw" && !st.showAdult)) "all" else c }
    val pool = remember(lib.items, lib.categories, st.showAdult, kind) { lib.items.filter { lib.visible(it) && it.kind.noImage() == kind } }
    val base = remember(pool, lib.categories, catSel, m.libQuery, m.favOnly, m.newOnly) {
        val qn = Rel.norm(m.libQuery).trim()
        pool.filter {
            when {
                catSel == "none" -> !lib.isAdult(it) && it.categories.isEmpty()
                catSel == "nsfw" -> lib.isAdult(it)
                catSel == "fav" -> it.fav
                catSel.startsWith("c:") -> catSel.drop(2) in it.categories
                else -> true
            }
        }.filter { (!m.favOnly || it.fav) && (!m.newOnly || it.hasNew()) }
            .filter { qn.isEmpty() || Rel.norm(it.title).contains(qn) || Rel.norm(it.author).contains(qn) || it.tags.any { t -> Rel.norm(t.name).contains(qn) } }
    }
    val cl by produceState(emptyMap<String, String>(), pool, st.groupSimilar) {
        value = if (st.groupSimilar) withContext(Dispatchers.Default) { Similar.cluster(pool) } else emptyMap()
    }
    val entries = remember(base, lib.progress, st.librarySort, st.groupSimilar, cl) { buildEntries(lib, base, st.librarySort, true, cl) }
    val hasFav = remember(pool) { pool.any { it.fav } }
    val hasNone = remember(pool, lib.categories) { pool.any { !lib.isAdult(it) && it.categories.isEmpty() } }
    val cats = lib.categories.filter { (st.showAdult || !it.nsfw) && (it.kind == null || it.kind == kind) }
    val baseUrls = remember(base) { base.map { it.pageUrl }.toSet() }
    val filtersOn = m.favOnly || m.newOnly
    val selecting = m.selection.isNotEmpty()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ---- cabeçalho
            if (selecting) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ m.selection = emptySet() }) { Text("✕") }
                Text("${m.selection.size} selecionada(s)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ m.selection = baseUrls }) { Text("Selecionar tudo") }
            }
            else if (m.libSearching) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ m.libSearching = false; m.libQuery = "" }) { Text("←") }
                OutlinedTextField(m.libQuery, { m.libQuery = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Pesquisar na biblioteca (nome, autor ou tag)…") },
                    trailingIcon = { if (m.libQuery.isNotEmpty()) TextButton({ m.libQuery = "" }) { Text("✕") } })
            }
            else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(Modifier.combinedClickable(onClick = { typeMenu = true }).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (type == 0) "Animes" else "Mangás", style = MaterialTheme.typography.headlineSmall); Text(" ▾", style = MaterialTheme.typography.titleMedium)
                    }
                    DropdownMenu(typeMenu, { typeMenu = false }) {
                        listOf("Animes", "Mangás").forEachIndexed { i, t -> DropdownMenuItem({ Text(t) }, { m.setLibType(i); typeMenu = false }) }
                    }
                }
                if (m.checking) Text("verificando novidades…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ m.libSearching = true }) { Text("🔎", style = MaterialTheme.typography.titleMedium) }
                Box {
                    TextButton({ filterMenu = true }) { Text("☰", style = MaterialTheme.typography.titleLarge, color = if (filtersOn) androidx.compose.ui.graphics.Color(0xFFFFD54F) else MaterialTheme.colorScheme.onSurface) }
                    DropdownMenu(filterMenu, { filterMenu = false }) {
                        Text("Filtrar", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        DropdownMenuItem({ Text((if (m.favOnly) "☑ " else "☐ ") + "Favoritos") }, { m.favOnly = !m.favOnly })
                        DropdownMenuItem({ Text((if (m.newOnly) "☑ " else "☐ ") + "Com novidades") }, { m.newOnly = !m.newOnly })
                        HorizontalDivider()
                        Text("Ordenar", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        listOf("AZ" to "Alfabeticamente", "ZA" to "Alfabeticamente (inverso)", "LAST_SEEN" to "Último visto", "ADDED" to "Data de inclusão").forEach { (k, l) ->
                            DropdownMenuItem({ Text((if (st.librarySort == k) "✓ " else "    ") + l) }, { m.setSort(k) })
                        }
                        HorizontalDivider()
                        Text("Visualizar", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        DropdownMenuItem({ Text((if (st.libraryGrid) "✓ " else "    ") + "Grade de capas") }, { m.setGrid(true) })
                        DropdownMenuItem({ Text((if (!st.libraryGrid) "✓ " else "    ") + "Lista") }, { m.setGrid(false) })
                        DropdownMenuItem({ Text((if (st.groupSimilar) "☑ " else "☐ ") + "Agrupar semelhantes") }, { m.setGroupSimilar(!st.groupSimilar) })
                    }
                }
                Box {
                    TextButton({ moreMenu = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                    DropdownMenu(moreMenu, { moreMenu = false }) {
                        DropdownMenuItem({ Text("↻ Atualizar biblioteca") }, { moreMenu = false; m.checkNew(true) })
                        DropdownMenuItem({ Text(if (st.groupSimilar) "🗂 Desagrupar semelhantes" else "🗂 Agrupar semelhantes") }, { moreMenu = false; m.setGroupSimilar(!st.groupSimilar) })
                        DropdownMenuItem({ Text("🎲 Abrir uma obra aleatória") }, { moreMenu = false; pool.randomOrNull()?.let { m.openItem(it) } })
                        DropdownMenuItem({ Text("🔄 Sincronizar agora") }, { moreMenu = false; m.sync() })
                    }
                }
            }

            // ---- abas de categoria
            val keys = buildList {
                add("all" to "tudo"); if (hasFav) add("fav" to "❤ favoritos")
                cats.forEach { add("c:${it.name}" to it.name) }
                if (hasNone) add("none" to "sem categoria"); if (st.showAdult) add("nsfw" to "NSFW")
            }
            val idx = keys.indexOfFirst { it.first == catSel }.coerceAtLeast(0)
            ScrollableTabRow(selectedTabIndex = idx, edgePadding = 8.dp) {
                keys.forEachIndexed { i, (k, l) -> Tab(i == idx, { m.setLibCat(k) }, text = { Text(l, maxLines = 1) }) }
                Tab(false, { newCat = true }, text = { Text("＋") })
            }
            if (catSel.startsWith("c:")) Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton({ editCat = lib.categories.firstOrNull { it.name == catSel.drop(2) } }) { Text("✎ Editar \"${catSel.drop(2)}\"") }
                TextButton({ delCat = catSel.drop(2) }) { Text("🗑 Excluir") }
            }

            // ---- lista
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (entries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (pool.isEmpty()) "Nenhuma obra aqui ainda. Use a aba Buscar para adicionar (elas aparecem também no celular)." else "Nada combina com esses filtros.",
                        Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else if (st.libraryGrid) LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 90.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(entries, key = { it.key }) { e -> when (e) { is Single -> LibCard(m, lib, e.item); is Group -> GroupCard(m, lib, e) } }
                }
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(entries, key = { it.key }) { e -> when (e) { is Single -> LibRow(m, lib, e.item); is Group -> GroupRow(m, lib, e) } }
                }
            }
        }

        // ---- barra de ações da seleção
        if (selecting) Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), tonalElevation = 6.dp, shadowElevation = 6.dp) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ pickCats = true }) { Text("📁 Categorias") }
                TextButton({ m.setDoneItems(m.selection, true); m.selection = emptySet() }) { Text(if (kind == Kind.VIDEO) "✓ Visto" else "✓ Lido") }
                TextButton({ m.setDoneItems(m.selection, false); m.selection = emptySet() }) { Text(if (kind == Kind.VIDEO) "○ Não visto" else "○ Não lido") }
                Spacer(Modifier.weight(1f))
                TextButton({ confirmDel = true }) { Text("🗑 Remover", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (newCat) NewCategoryDialog(m, kind) { newCat = false }
    editCat?.let { c -> EditCategoryDialog(m, c) { editCat = null } }
    delCat?.let { n ->
        AlertDialog({ delCat = null }, title = { Text("Excluir a categoria \"$n\"?") },
            text = { Text("As obras continuam na biblioteca, só saem dessa categoria (aqui e no celular).") },
            confirmButton = { TextButton({ m.deleteCategory(n); delCat = null }) { Text("Excluir", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ delCat = null }) { Text("Cancelar") } })
    }
    if (pickCats) CategoryPickerDialog(m, kind, emptyList(), "Adicionar categorias às ${m.selection.size} obra(s)", { pickCats = false }) { c ->
        m.addCategoriesTo(m.selection, c); m.selection = emptySet(); pickCats = false }
    if (confirmDel) AlertDialog({ confirmDel = false }, title = { Text("Remover ${m.selection.size} obra(s)?") },
        text = { Text("Elas saem da biblioteca daqui e do celular. O progresso salvo fica na nuvem.") },
        confirmButton = { TextButton({ confirmDel = false; m.removeItems(m.selection) }) { Text("Remover", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmDel = false }) { Text("Cancelar") } })
}

private fun toggleSel(m: Model, url: String) { m.selection = if (url in m.selection) m.selection - url else m.selection + url }
private fun toggleGroup(m: Model, g: Group) {
    val urls = g.items.map { it.pageUrl }.toSet()
    m.selection = if (urls.all { it in m.selection }) m.selection - urls else m.selection + urls
}

/** Cartão de uma obra na grade: capa com o título por cima, etiquetas, e embaixo onde você parou. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun LibCard(m: Model, lib: Library, i: Item) {
    val status = libStatus(lib, i)
    val isSel = i.pageUrl in m.selection
    val shape = RoundedCornerShape(6.dp)
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)
            .then(if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = { if (m.selection.isNotEmpty()) toggleSel(m, i.pageUrl) else m.openItem(i) }, onLongClick = { toggleSel(m, i.pageUrl) })) {
            Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.fillMaxSize())
            CoverTitle(i.title)
            Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (isSel) CoverBadge("✓", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                if (i.hasNew()) NewRibbon()
                if (i.dead) CoverBadge("Obsoleto", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
            }
            if (lib.settings.showAdult && lib.isAdult(i)) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { NsfwTag() }
            if (i.fav) Text("⭐", Modifier.align(Alignment.BottomEnd).padding(bottom = 34.dp, end = 6.dp))
        }
        StatusLine(status, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            ItemMenu(m, lib, i, status)
        }
    }
}

@Composable fun ItemMenu(m: Model, lib: Library, i: Item, status: Status?) {
    var edit by remember { mutableStateOf(false) }; var pick by remember { mutableStateOf(false) }
    CompactMenu(listOf(
        (if (status?.done == true) "○ Marcar como não visto/lido" else "✓ Marcar como visto/lido") to { m.setDone(i.pageUrl, status?.done != true) },
        "☑ Selecionar" to { m.selection = m.selection + i.pageUrl },
        "✎ Editar" to { edit = true },
        "📁 Categorias" to { pick = true },
        (if (i.fav) "☆ Tirar dos favoritos" else "⭐ Favoritar") to { m.toggleFav(i) },
        (if (i.adult) "Tirar da área restrita (+18)" else "Mover para a área restrita (+18)") to { m.toggleItemAdult(i) },
        "🌐 Abrir no navegador" to { openUrl(i.pageUrl) },
        "✖ Remover da biblioteca" to { m.removeItems(setOf(i.pageUrl)) }))
    if (edit) EditItemDialog(m, i) { edit = false }
    if (pick) CategoryPickerDialog(m, i.kind, i.categories, "Categorias de \"${i.title}\"", { pick = false }) { c -> m.setCategories(setOf(i.pageUrl), c); pick = false }
}

/** Cartão de uma série (continuações agrupadas): capas em pilha, quantidade, onde parou e o próximo. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun GroupCard(m: Model, lib: Library, g: Group) {
    val gi = groupInfo(lib, g)
    val isSel = g.items.isNotEmpty() && g.items.all { it.pageUrl in m.selection }
    val shape = RoundedCornerShape(6.dp)
    Column(Modifier.combinedClickable(onClick = { if (m.selection.isNotEmpty()) toggleGroup(m, g) else m.groupKey = g.sKey }, onLongClick = { toggleGroup(m, g) })) {
        Box(Modifier.fillMaxWidth().clip(shape).then(if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)) {
            StackedCover(g.items)
            CoverTitle("📚 " + g.base)
            Row(Modifier.align(Alignment.TopStart).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (isSel) CoverBadge("✓", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                if (g.items.any { it.hasNew() }) NewRibbon()
                CoverBadge("${g.items.size}", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        StatusLine(gi.status)
        gi.next?.let { Text("Continuar: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun LibRow(m: Model, lib: Library, i: Item) {
    val status = libStatus(lib, i)
    val isSel = i.pageUrl in m.selection
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (isSel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
        .combinedClickable(onClick = { if (m.selection.isNotEmpty()) toggleSel(m, i.pageUrl) else m.openItem(i) }, onLongClick = { toggleSel(m, i.pageUrl) })
        .padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box { Cover(i.thumb, i.sourceUrl, i.pageUrl, Modifier.size(width = 56.dp, height = 84.dp).clip(RoundedCornerShape(6.dp)))
            if (i.hasNew()) Box(Modifier.padding(2.dp)) { NewRibbon() } }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(i.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(lib.sources.firstOrNull { it.baseUrl == i.sourceUrl }?.name ?: "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (lib.settings.showAdult && lib.isAdult(i)) NsfwTag()
                if (i.fav) Text("⭐", style = MaterialTheme.typography.labelMedium)
            }
            StatusLine(status, Modifier.fillMaxWidth(0.7f))
        }
        ItemMenu(m, lib, i, status)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun GroupRow(m: Model, lib: Library, g: Group) {
    val gi = groupInfo(lib, g)
    val isSel = g.items.isNotEmpty() && g.items.all { it.pageUrl in m.selection }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (isSel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
        .combinedClickable(onClick = { if (m.selection.isNotEmpty()) toggleGroup(m, g) else m.groupKey = g.sKey }, onLongClick = { toggleGroup(m, g) })
        .padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StackedCover(g.items, Modifier.width(64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("📚 " + g.base, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text("${g.items.size} " + (if (g.items.first().kind == Kind.VIDEO) "episódios/temporadas" else "capítulos/volumes"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusLine(gi.status, Modifier.fillMaxWidth(0.7f))
            gi.next?.let { Text("Continuar: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
        }
    }
}

// ------------------------------------------------------------------ diálogos de categoria
@Composable fun NewCategoryDialog(m: Model, kind: Kind, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }; var nsfw by remember { mutableStateOf(false) }
    AlertDialog(onClose, title = { Text("Nova categoria") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true)
            if (m.lib.settings.showAdult) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(nsfw, { nsfw = it }); Text("Categoria NSFW") }
        } },
        confirmButton = { TextButton({ m.addCategory(name, nsfw, kind); onClose() }, enabled = name.isNotBlank()) { Text("Criar") } },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } })
}

@Composable fun EditCategoryDialog(m: Model, c: Category, onClose: () -> Unit) {
    var name by remember(c.name) { mutableStateOf(c.name) }; var nsfw by remember(c.name) { mutableStateOf(c.nsfw) }
    AlertDialog(onClose, title = { Text("Editar categoria") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(nsfw, { nsfw = it }); Text("Categoria NSFW") }
        } },
        confirmButton = { TextButton({ m.renameCategory(c.name, name, nsfw); onClose() }, enabled = name.isNotBlank()) { Text("Salvar") } },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } })
}

/** Escolher as categorias de uma ou várias obras (com atalho para criar uma nova). */
@Composable fun CategoryPickerDialog(m: Model, kind: Kind, initial: List<String>, title: String, onClose: () -> Unit, onSave: (List<String>) -> Unit) {
    val lib = m.lib
    var chosen by remember { mutableStateOf(initial.toSet()) }
    var newName by remember { mutableStateOf("") }
    val cats = lib.categories.filter { (lib.settings.showAdult || !it.nsfw) && (it.kind == null || it.kind == kind.noImage()) }
    AlertDialog(onClose, title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (cats.isEmpty()) Text("Ainda não há categorias. Crie uma abaixo.", style = MaterialTheme.typography.bodyMedium)
            cats.forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { chosen = if (c.name in chosen) chosen - c.name else chosen + c.name }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.name in chosen, { chosen = if (it) chosen + c.name else chosen - c.name }); Text(c.name)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedTextField(newName, { newName = it }, Modifier.weight(1f), label = { Text("Nova categoria") }, singleLine = true)
                TextButton({ val n = newName.trim(); if (n.isNotEmpty()) { m.addCategory(n, false, kind); chosen = chosen + n; newName = "" } }, enabled = newName.isNotBlank()) { Text("＋ Criar") }
            }
        } },
        confirmButton = { TextButton({ onSave(chosen.toList()) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } })
}

@Composable fun EditItemDialog(m: Model, i: Item, onClose: () -> Unit) {
    var title by remember(i.pageUrl) { mutableStateOf(i.title) }; var author by remember(i.pageUrl) { mutableStateOf(i.author) }
    AlertDialog(onClose, title = { Text("Editar obra") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Título") }, singleLine = true)
            OutlinedTextField(author, { author = it }, label = { Text("Autor") }, singleLine = true)
        } },
        confirmButton = { TextButton({ m.editItem(i, title.trim(), author); onClose() }, enabled = title.isNotBlank()) { Text("Salvar") } },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } })
}
