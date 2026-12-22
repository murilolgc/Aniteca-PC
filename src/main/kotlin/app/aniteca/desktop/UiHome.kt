package app.aniteca.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.*

val Fire = Brush.horizontalGradient(listOf(Color(0xFFFFD23F), Color(0xFFFF7A18), Color(0xFFE8261C)))
private val Night = Color(0xFF0A0A0A)

/** Lista horizontal com setas sobre um degradê; cada seta só aparece se houver itens daquele lado. */
@Composable fun FireRow(horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(16.dp), content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState(); val scope = rememberCoroutineScope()
    fun move(dir: Int) { scope.launch { state.scroll { scrollBy(dir * state.layoutInfo.viewportSize.width * 0.8f) } } }
    Box {
        LazyRow(Modifier.fillMaxWidth(), state, horizontalArrangement = horizontalArrangement, content = content)
        @Composable fun Arrow(left: Boolean) = Box(Modifier.matchParentSize(), contentAlignment = if (left) Alignment.CenterStart else Alignment.CenterEnd) {
            val c = listOf(Night, Color.Transparent)
            Box(Modifier.fillMaxHeight().width(64.dp).background(Brush.horizontalGradient(if (left) c else c.reversed())).clickable { move(if (left) -1 else 1) }, Alignment.Center) {
                Icon(if (left) Icons.Outlined.KeyboardArrowLeft else Icons.Outlined.KeyboardArrowRight, if (left) "Voltar" else "Avançar", tint = Color.White)
            }
        }
        if (state.canScrollBackward) Arrow(true)
        if (state.canScrollForward) Arrow(false)
    }
}

@Composable fun TopBar(m: Model) {
    var bell by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }
    fun go(tab: Int) { m.tab = tab; m.viewing = null; m.groupKey = null }
    val news = m.lib.items.filter { m.lib.visible(it) && it.hasNew() }
    Row(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 32.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Aniteca", style = MaterialTheme.typography.headlineSmall.copy(brush = Fire), fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.width(32.dp))
        @Composable fun Nav(t: String, on: Boolean, click: () -> Unit) = TextButton(click) { Text(t, color = if (on) Color(0xFFFF8A1F) else Color.White, fontWeight = FontWeight.SemiBold) }
        Nav("Início", m.tab == 5) { go(5) }
        activeKinds().forEachIndexed { i, k -> Nav(kindTitle(k), m.tab == 0 && m.lib.settings.libraryType == i) { m.setLibType(i); go(0) } }
        Spacer(Modifier.weight(1f))
        IconButton({ m.lib.items.filter { m.lib.visible(it) }.randomOrNull()?.let { m.openItem(it) } }) { Icon(Icons.Outlined.Casino, "Aleatório", tint = Color.White) }
        IconButton({ go(1) }) { Icon(Icons.Outlined.Search, "Busca", tint = Color.White) }
        Box {
            IconButton({ bell = true }) { BadgedBox({ if (news.isNotEmpty()) Badge(containerColor = Color(0xFFE8261C)) { Text("${news.size}") } }) { Icon(Icons.Outlined.Notifications, "Notificações", tint = Color.White) } }
            DropdownMenu(bell, { bell = false }) {
                if (news.isEmpty()) DropdownMenuItem({ Text("Nada novo por enquanto") }, { bell = false })
                news.forEach { i -> DropdownMenuItem({ Text("Novidade em ${i.title}", maxLines = 1) }, { bell = false; m.openItem(i) }) }
            }
        }
        Box {
            IconButton({ menu = true }) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(Fire), Alignment.Center) { Text(m.email.take(1).uppercase(), color = Color.Black, fontWeight = FontWeight.Bold) }
            }
            DropdownMenu(menu, { menu = false }) {
                listOf("Conta" to 6, "Amigos" to 3, "Fontes" to 2, "Configurações" to 4).forEach { (t, tab) -> DropdownMenuItem({ Text(t) }, { menu = false; go(tab) }) }
                DropdownMenuItem({ Text("Sincronizar agora") }, { menu = false; m.sync() })
            }
        }
    }
}

private data class Tile(val item: Item, val from: String)

@Composable private fun HomePoster(m: Model, c: Tile, fresh: Boolean, width: Int = 180) {
    Column(Modifier.width(width.dp).then(hoverZoom())) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)).clickable { m.openItem(c.item) }) {
            Cover(c.item.thumb, c.item.sourceUrl, c.item.pageUrl, Modifier.fillMaxSize())
            if (fresh) Box(Modifier.padding(8.dp)) { CoverBadge("NOVO", Color(0xFFE8261C), Color.White) }
        }
        Text(c.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        Text(c.from, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        if (!m.inLibrary(c.item.pageUrl)) TextButton({ m.addItem(c.item, emptyList()) }) { Text("Adicionar à biblioteca") }
    }
}

@Composable fun HomeScreen(m: Model) {
    val lib = m.lib
    fun from(i: Item) = lib.sources.firstOrNull { it.baseUrl == i.sourceUrl }?.name ?: hostLabel(i.sourceUrl)
    val mine = lib.items.filter { lib.visible(it) }
    val watching = remember(lib.items, lib.progress) {
        lib.progress.filter { !it.done }.sortedByDescending { it.updatedMs }
            .mapNotNull { p -> mine.firstOrNull { it.pageUrl == p.parent.ifBlank { p.pageUrl } } }.distinct().take(5)
    }
    val sites by produceState(emptyList<Pair<String, List<Tile>>>(), lib.sources, lib.settings.showAdult) {
        val out = mutableListOf<Pair<String, List<Tile>>>()
        for (s in lib.sources.filter { lib.settings.showAdult || !it.adult }) {
            val hits = withContext(Dispatchers.IO) { try { Net.browse(s.baseUrl, m.cookieFor(s.baseUrl)).hits } catch (e: Exception) { emptyList() } }
            val cards = hits.filter { lib.settings.showAdult || !it.adult }.take(20)
                .map { h -> Tile(Item(h.pageUrl, s.baseUrl, h.title, h.thumb, (h.kind ?: s.kind).noImage(), h.adult || s.adult), s.name) }
            if (cards.isNotEmpty()) { out += s.name to cards; value = out.toList() }
        }
    }
    // tags das obras vistas por último → página daquela tag no próprio site
    val recommended by produceState(emptyList<Tile>(), lib.items.size, lib.progress.size) {
        val recent = lib.progress.sortedByDescending { it.updatedMs }
            .mapNotNull { p -> mine.firstOrNull { it.pageUrl == p.parent.ifBlank { p.pageUrl } } }.distinct().take(6)
        val tags = recent.flatMap { i -> i.tags.map { it to i } }.groupBy { it.first.url }.values.sortedByDescending { it.size }.take(3)
        val out = mutableListOf<Tile>()
        for (group in tags) {
            val (tag, src) = group.first()
            val hits = withContext(Dispatchers.IO) { try { Net.browse(tag.url, m.cookieFor(tag.url)).hits } catch (e: Exception) { emptyList() } }
            out += hits.filter { (lib.settings.showAdult || !it.adult) && !m.inLibrary(it.pageUrl) }.take(8)
                .map { h -> Tile(Item(h.pageUrl, src.sourceUrl, h.title, h.thumb, (h.kind ?: src.kind).noImage(), h.adult || src.adult), "${from(src)}, tag ${tag.name}") }
            value = out.distinctBy { it.item.pageUrl }
        }
    }
    var all by remember { mutableStateOf<Pair<String, List<Tile>>?>(null) }
    all?.let { (title, cards) ->
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp)) {
            TextButton({ all = null }) { Text("Voltar") }
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            LazyVerticalGrid(GridCells.Adaptive(180.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(cards.size) { HomePoster(m, cards[it], false) }
            }
        }
        return
    }
    val hero = if (watching.isNotEmpty()) watching.map { Tile(it, from(it)) } else sites.flatMap { it.second.take(2) }.take(5)
    val fresh = mine.filter { it.hasNew() }.map { Tile(it, from(it)) }
    LazyColumn(Modifier.fillMaxSize().then(fadeIn(Unit)), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
        if (hero.isNotEmpty()) item { Hero(m, hero, watching.isNotEmpty()) }
        else item { Text("Adicione sites em Fontes para ver recomendações aqui.", Modifier.padding(40.dp)) }
        val rows = listOf("Novos episódios e mangás" to fresh, "Recomendados para você" to recommended) + sites
        items(rows.filter { it.second.isNotEmpty() }, key = { it.first }) { row ->
            Column(Modifier.padding(horizontal = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(row.first, Modifier.clickable { all = row }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                FireRow { items(row.second.size) { HomePoster(m, row.second[it], row.second === fresh) } }
            }
        }
    }
}

/** Destaque que passa sozinho: a capa ampliada ao fundo, com as informações à esquerda. */
@Composable private fun Hero(m: Model, list: List<Tile>, watching: Boolean) {
    var at by remember { mutableStateOf(0) }
    val i = at % list.size; val c = list[i]
    LaunchedEffect(at, list.size) { delay(7000); at = (i + 1) % list.size }
    androidx.compose.animation.Crossfade(i, animationSpec = androidx.compose.animation.core.tween(700)) { shown ->
    val c = list[shown % list.size]
    Box(Modifier.fillMaxWidth().height(440.dp)) {
        Cover(c.item.thumb, c.item.sourceUrl, c.item.pageUrl, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Night, Night.copy(alpha = .85f), Night.copy(alpha = .25f)))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Night))))
        Cover(c.item.thumb, c.item.sourceUrl, c.item.pageUrl, Modifier.align(Alignment.CenterEnd).padding(end = 72.dp).size(240.dp, 360.dp).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.align(Alignment.CenterStart).padding(start = 40.dp).width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(c.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold)
            Text(if (watching) "Você está acompanhando. Fonte: ${c.from}" else "Recomendado de ${c.from}", color = Color.LightGray)
            Button({ m.openItem(c.item) }, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                Icon(Icons.Outlined.PlayArrow, null); Text(if (c.item.kind == Kind.VIDEO) "Assistir" else "Ler")
            }
            Row { list.indices.forEach { d -> Box(Modifier.padding(4.dp).size(if (d == i) 20.dp else 8.dp, 8.dp).clip(CircleShape).background(if (d == i) Color.White else Color.Gray).clickable { at = d }) } }
        }
    }
}
}

private fun hostLabel(u: String) = u.substringAfter("://").substringBefore('/').removePrefix("www.")

/** Página de Conta: foto (inicial), senha, amigos e as listas do usuário. */
@Composable fun ProfileScreen(m: Model) {
    val lib = m.lib
    val mine = lib.items.filter { lib.visible(it) }
    val last = lib.progress.sortedByDescending { it.updatedMs }
    fun itemsOf(done: Boolean) = last.filter { it.done == done }.mapNotNull { p -> mine.firstOrNull { it.pageUrl == p.parent.ifBlank { p.pageUrl } } }.distinct()
    val going = itemsOf(false)
    val lists = listOf("Vistos" to itemsOf(true).filter { it !in going }, "Acompanhando" to going, "Favoritos" to mine.filter { it.fav })
    var pass by remember { mutableStateOf("") }; var msg by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(40.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(112.dp).clip(CircleShape).background(Fire), Alignment.Center) { Text(m.email.take(1).uppercase(), style = MaterialTheme.typography.displayMedium, color = Color.Black) }
                Text(m.email.substringBefore('@'), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(m.email, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ m.tab = 3 }) { Text("Amizades") }
                    OutlinedButton({ m.signOut() }) { Text("Sair da conta") }
                }
                OutlinedTextField(pass, { pass = it }, label = { Text("Nova senha (mínimo 6)") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                Button({ m.changePassword(pass) { e -> msg = e ?: "Senha alterada."; if (e == null) pass = "" } }, enabled = pass.length >= 6 && !m.busy) { Text("Mudar senha") }
                msg?.let { Text(it) }
            }
        }
        items(lists, key = { it.first }) { (title, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$title (${list.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                if (list.isEmpty()) Text("Nada por aqui ainda.", color = Color.Gray)
                else FireRow { items(list.size) { HomePoster(m, Tile(list[it], hostLabel(list[it].sourceUrl)), false) } }
            }
        }
    }
}
