package app.aniteca.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.midiahub.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URI
import java.text.Normalizer
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object AppInfo { const val VERSION = "1.1.0" }

fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

fun kindLabel(k: Kind): String = if (k.noImage() == Kind.VIDEO) "Anime" else "Mangá"

private fun clock(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** "12:30 / 24:00", "página 5 de 30", "aberto" ou "✓ Concluído" (com o nome do episódio/capítulo, quando tem). */
fun progressText(p: Progress): String {
    val body = when {
        p.done -> "✓ Concluído"
        p.durationMs > 0 -> clock(p.positionMs) + " / " + clock(p.durationMs)
        p.total > 0 -> "página ${p.pageIndex + 1} de ${p.total}"
        p.positionMs > 0 -> clock(p.positionMs)
        p.pageIndex > 0 -> "página ${p.pageIndex + 1}"
        else -> "aberto"
    }
    return if (p.label.isNotBlank()) p.label + " · " + body else body
}

fun progressFraction(p: Progress): Float = when {
    p.done -> 1f
    p.durationMs > 0 -> (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f)
    p.total > 0 -> ((p.pageIndex + 1).toFloat() / p.total).coerceIn(0f, 1f)
    else -> 0f
}

/** A biblioteca (formato do celular) já organizada para a tela. */
class View(val lib: Library, val showAdult: Boolean) {
    val progressBy: Map<String, Progress> = lib.progress.associateBy { it.pageUrl }
    private val children: Map<String, List<Progress>> = lib.progress.filter { it.parent.isNotBlank() }.groupBy { it.parent }
    private val itemBy: Map<String, Item> = lib.items.associateBy { it.pageUrl }
    val libraryUrls: Set<String> = lib.items.map { it.pageUrl }.toHashSet()

    /** Itens que aparecem (sem episódios soltos; +18 só se estiver ligado). */
    val items: List<Item> = lib.items.filter { it.epOf.isEmpty() && (showAdult || !lib.isAdult(it)) }

    fun sourceOf(i: Item): Source? = lib.sources.firstOrNull { it.baseUrl == i.sourceUrl }
    fun sourceName(i: Item): String = sourceOf(i)?.name ?: i.sourceUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
    fun isAdult(i: Item) = lib.isAdult(i)

    /** O último ponto em que você parou nesse item (ou em algum episódio/capítulo dele). */
    fun lastProgress(i: Item): Progress? =
        (listOfNotNull(progressBy[i.pageUrl]) + (children[i.pageUrl] ?: emptyList())).maxByOrNull { it.updatedMs }

    fun recentChildren(i: Item): List<Progress> = (children[i.pageUrl] ?: emptyList()).sortedByDescending { it.updatedMs }

    /** "Continuar": o último ponto de cada série/obra que ainda não terminou. */
    fun continueList(): List<Pair<Item, Progress>> =
        lib.progress.filter { it.updatedMs > 0 }
            .groupBy { it.parent.ifBlank { it.pageUrl } }
            .mapNotNull { (key, list) -> itemBy[key]?.takeIf { it.epOf.isEmpty() && (showAdult || !lib.isAdult(it)) }
                ?.let { item -> list.maxByOrNull { it.updatedMs }?.takeIf { !it.done }?.let { item to it } } }
            .sortedByDescending { it.second.updatedMs }
            .take(20)

    fun visibleCategories(): List<Category> = lib.categories.filter { showAdult || !it.nsfw }
}

/** Uma linha da busca: o que veio de UMA fonte. */
data class SearchRow(val source: Source, val hits: List<Hit> = emptyList(), val next: String? = null, val loading: Boolean = false,
    val error: String? = null, val note: String = "")

/** Episódios/capítulos lidos da página de um item. */
data class EpState(val loading: Boolean = false, val list: List<Episode> = emptyList(), val error: String? = null)

/** Estado do app: login, biblioteca (mesmo formato do celular), busca e sincronização. */
class Model(private val scope: CoroutineScope) {
    private val secrets = FileSecrets(File(Store.dir, "secrets.json"))
    val cloud = Cloud(secrets)

    init {
        // login da versão 1.0 (só leitura) -> cofre novo, para não pedir a senha de novo
        if (!cloud.loggedIn()) Store.loadLegacySession()?.let { s ->
            secrets.put("access", s.access); secrets.put("refresh", s.refresh); secrets.put("email", s.email)
        }
        Store.deleteLegacy()
        AdBlock.start(Store.dir)
    }

    var prefs by mutableStateOf(Store.loadPrefs())
    var lib by mutableStateOf((Store.loadLibrary() ?: Library()).migrated().also { AdBlock.protect(it.sources.mapNotNull { s -> hostOf(s.baseUrl) }) })
        private set
    var loggedIn by mutableStateOf(cloud.loggedIn())
    var email by mutableStateOf(cloud.email ?: "")
    var busy by mutableStateOf(false)         // entrando na conta
    var syncing by mutableStateOf(false)
    var status by mutableStateOf("")
    var loginError by mutableStateOf<String?>(null)
    var toastMsg by mutableStateOf("")
    var unsynced by mutableStateOf(false)     // há mudanças que ainda não subiram para a nuvem

    // ---- atualização do app (GitHub Releases) ----
    var update by mutableStateOf<UpdateInfo?>(null)      // versão nova encontrada
    var updDismissed by mutableStateOf(false)            // "Depois" (só até fechar o app)
    var updProgress by mutableStateOf<Float?>(null)      // baixando (0..1)
    var updMsg by mutableStateOf("")
    var checkingUpd by mutableStateOf(false)
    var showNotes by mutableStateOf(false)
    var exitRequested by mutableStateOf(false)
    private var updReady: File? = null

    // ---- biblioteca ----
    var tab by mutableStateOf(0)                       // 0 biblioteca · 1 buscar · 2 fontes · 3 conta
    var kind by mutableStateOf<Kind?>(null)
    var cat by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var favOnly by mutableStateOf(false)
    var newOnly by mutableStateOf(false)
    var sortAz by mutableStateOf(false)
    var selected by mutableStateOf<String?>(null)      // pageUrl do item aberto na biblioteca
    var eps by mutableStateOf<Map<String, EpState>>(emptyMap())

    // ---- busca ----
    var sQuery by mutableStateOf("")
    var sKind by mutableStateOf<Kind?>(null)
    var sSources by mutableStateOf<Set<String>>(emptySet())   // vazio = todas as fontes do tipo
    var sInit by mutableStateOf(false)
    var rows by mutableStateOf<List<SearchRow>>(emptyList())
    var searching by mutableStateOf(false)
    var sFocus by mutableStateOf<String?>(null)        // baseUrl da fonte aberta em tela cheia
    var sOpen by mutableStateOf<Pair<Source, Hit>?>(null)
    var sSearched by mutableStateOf("")
    private var searchJob: Job? = null

    private var syncState = Store.loadSyncState()
    private var mutations = 0L
    private var saveJob: Job? = null
    private var syncJob: Job? = null
    private var toastJob: Job? = null
    private val syncMutex = Mutex()
    private var syncAgain = false

    // @JvmName: a propriedade "prefs" já gera um setPrefs(Prefs) no bytecode; o nome interno diferente evita o choque (no código continua m.setPrefs(...))
    @JvmName("applyPrefs") fun setPrefs(p: Prefs) { prefs = p; Store.savePrefs(p) }
    fun toast(msg: String) { toastMsg = msg; toastJob?.cancel(); toastJob = scope.launch { delay(4000); toastMsg = "" } }
    fun view() = View(lib, prefs.showAdult)

    // ------------------------------------------------------------------ gravar e sincronizar
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch { delay(800); val l = lib; withContext(Dispatchers.IO) { Store.saveLibrary(l) } }
    }

    /** Muda a biblioteca, guarda no computador e (com [sync]) manda para a nuvem em poucos segundos. */
    fun mutate(sync: Boolean = true, f: (Library) -> Library) {
        lib = f(lib); mutations++
        scheduleSave()
        if (sync) { unsynced = true; scheduleSync() }
    }

    private fun markDirtySource(base: String) {
        syncState = syncState.copy(dirtySources = (syncState.dirtySources + base).distinct()); Store.saveSyncState(syncState)
    }

    private fun scheduleSync() {
        if (!loggedIn) return
        syncJob?.cancel(); syncJob = scope.launch { delay(2500); doSync() }
    }

    fun sync() { scope.launch { doSync() } }

    private suspend fun doSync() {
        if (!loggedIn) return
        if (!syncMutex.tryLock()) { syncAgain = true; return }
        try {
            syncing = true; status = "Sincronizando…"
            val known = syncState.known.toHashSet(); val dirty = syncState.dirtySources.toHashSet()
            val before = mutations
            val start = lib
            val rep = cloud.exchange(start) { remote, failed -> SyncRules.reconcile(start, remote, known, dirty, failed) }
            // junta no estado ATUAL (o que você mexeu enquanto a rede trabalhava não se perde)
            val merged = SyncRules.reconcile(lib, rep.remote, known, dirty, rep.failed).merge(rep.remote)
                .let { m -> m.copy(pendingDeletes = m.pendingDeletes - rep.done.toSet()) }
            lib = merged; AdBlock.protect(merged.sources.mapNotNull { hostOf(it.baseUrl) }); scheduleSave()
            val hhmm = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            if (rep.warnings.isEmpty()) {
                syncState = SyncState(SyncRules.keys(merged).toList(), (syncState.dirtySources.toSet() - dirty).toList())
                Store.saveSyncState(syncState)
                if (mutations == before) unsynced = false
                status = "Sincronizado às $hhmm · ${merged.items.count { it.epOf.isEmpty() }} itens"
            } else {
                status = "Nem tudo foi para a nuvem (" + hhmm + "): " + rep.warnings.first().take(160)
            }
        } catch (e: SessionExpired) { leave(); loginError = e.message }
        catch (e: CloudException) { status = e.message ?: "Erro na nuvem." }
        catch (e: java.io.IOException) { status = "Sem conexão: as mudanças ficam neste computador e sobem quando a internet voltar." }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = "Erro: ${e.message}" }
        finally {
            syncing = false; syncMutex.unlock()
            if (syncAgain) { syncAgain = false; scheduleSync() }
        }
    }

    /** Ao fechar a janela: grava tudo e tenta mandar o que faltar (no máximo 12 segundos). */
    fun shutdown() {
        saveJob?.cancel()
        Store.saveLibrary(lib); Store.saveSyncState(syncState)
        if (loggedIn && unsynced) try { runBlocking { withTimeoutOrNull(12_000) { doSync() } } } catch (e: Exception) { }
        Store.saveLibrary(lib)
    }

    // ------------------------------------------------------------------ atualização do app
    /** Olha a última Release no GitHub. [manual] = clicou em "Verificar": aí também avisa quando está tudo em dia ou deu erro. */
    fun checkUpdate(manual: Boolean) {
        if (checkingUpd || updProgress != null) return
        scope.launch {
            checkingUpd = true
            if (manual) updMsg = "Verificando…"
            val r = Updater.check(AppInfo.VERSION)
            checkingUpd = false
            when (r) {
                is UpdateCheck.Found -> {
                    if (update?.version != r.info.version) { update = r.info; updDismissed = false; updReady = null }
                    updMsg = if (manual) "Versão ${r.info.version} disponível." else ""
                }
                is UpdateCheck.UpToDate -> { update = null; updMsg = if (manual) "Você está na versão mais recente (${AppInfo.VERSION})." else "" }
                is UpdateCheck.Failed -> updMsg = if (manual) r.msg else ""
            }
        }
    }

    /** Baixa a versão nova e abre o instalador. */
    fun installUpdate() {
        val info = update ?: return
        if (updProgress != null) return
        scope.launch {
            try {
                updMsg = ""; updProgress = 0f
                val f = updReady?.takeIf { it.exists() } ?: Updater.download(info) { updProgress = it }
                updReady = f; updProgress = null
                val res = Updater.install(f, info.kind)
                updMsg = res.msg
                if (res.exitApp) { delay(1200); shutdown(); exitRequested = true }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                updProgress = null
                updMsg = "Não consegui atualizar (${e.message}). Baixe à mão em ${info.pageUrl}"
            }
        }
    }

    // ------------------------------------------------------------------ conta
    fun signIn(mail: String, pass: String) {
        if (mail.isBlank() || pass.isEmpty() || busy) return
        scope.launch {
            busy = true; loginError = null
            val err = cloud.auth(mail.trim(), pass, false)
            busy = false
            if (err == null) { loggedIn = true; email = cloud.email ?: mail.trim(); sync() } else loginError = err
        }
    }

    private fun leave() {
        cloud.logout()
        secrets.removeWhere { it.startsWith("cookie|") || it.startsWith("cred|") }
        Store.clearAccount()
        syncState = SyncState(); lib = Library(); loggedIn = false; email = ""; status = ""; selected = null; unsynced = false
        kind = null; cat = null; query = ""; favOnly = false; newOnly = false; tab = 0; rows = emptyList(); sOpen = null; sFocus = null; eps = emptyMap()
    }
    fun signOut() { leave(); loginError = null }

    // ------------------------------------------------------------------ cookies/login dos sites
    private fun hostOf(u: String) = runCatching { URI(u).host?.removePrefix("www.") }.getOrNull()
    private fun cookieKey(base: String) = "cookie|" + (hostOf(base) ?: base)
    fun cookieFor(url: String): String {
        val h = hostOf(url) ?: return ""
        val s = lib.sources.firstOrNull { hostOf(it.baseUrl)?.let { sh -> h == sh || h.endsWith(".$sh") } == true }
        return secrets.get(cookieKey(s?.baseUrl ?: url)) ?: ""
    }
    fun hasSiteLogin(s: Source) = secrets.get(cookieKey(s.baseUrl)) != null

    /** Entra no site com usuário e senha (o login fica só neste computador, como no celular). */
    fun siteLogin(s: Source, user: String, pass: String) {
        scope.launch {
            val r = withContext(Dispatchers.IO) { Net.login(s.baseUrl, user.trim(), pass) }
            if (r.ok) { secrets.put(cookieKey(s.baseUrl), r.cookie); secrets.put("cred|" + (hostOf(s.baseUrl) ?: s.baseUrl), user.trim() + "\u0000" + pass) }
            toast(r.msg)
        }
    }
    fun siteLogout(s: Source) { secrets.put(cookieKey(s.baseUrl), null); secrets.put("cred|" + (hostOf(s.baseUrl) ?: s.baseUrl), null); toast("Saiu do site ${s.name}.") }

    // ------------------------------------------------------------------ busca
    /** Ao abrir a aba Buscar pela primeira vez: as fontes favoritas já vêm marcadas (como no celular). */
    fun initSearch() {
        if (sInit) return
        sInit = true
        val fav = lib.sources.filter { it.favorite }.map { it.baseUrl }.toSet()
        if (fav.isNotEmpty()) sSources = fav
    }

    fun search() {
        val q = sQuery.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        val k = sKind
        val pool = lib.sources.filter { (prefs.showAdult || !it.adult) && (k == null || it.has(k)) && (sSources.isEmpty() || it.baseUrl in sSources) }
        sSearched = q; sFocus = null; sOpen = null
        if (pool.isEmpty()) { rows = emptyList(); searching = false; toast("Nenhuma fonte para esse tipo. Adicione links na aba Fontes."); return }
        rows = pool.map { SearchRow(it, loading = true) }
        searching = true
        searchJob = scope.launch {
            val jobs = pool.map { s ->
                launch {
                    val r = try { withContext(Dispatchers.IO) { searchOne(s, q) } }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { Pair(SearchRow(s, error = "Falha: " + (e.message ?: e.javaClass.simpleName)), null) }
                    rows = rows.map { if (it.source.baseUrl == s.baseUrl) r.first else it }
                    val learned = r.second
                    if (learned != null && learned != s.searchTemplate) {   // o modelo de busca que funcionou fica salvo (e vai para a nuvem)
                        markDirtySource(s.baseUrl)
                        mutate { l -> l.copy(sources = l.sources.map { x -> if (x.baseUrl == s.baseUrl) x.copy(searchTemplate = learned) else x }) }
                    }
                }
            }
            jobs.forEach { it.join() }
            searching = false
        }
    }

    /** Mesma pesquisa do celular (Net.smartSearch), só sem o "navegador invisível" (que depende do WebView do Android). */
    private fun searchOne(s: Source, q: String): Pair<SearchRow, String?> {
        val ck = cookieFor(s.baseUrl)
        val (p, tpl) = Net.smartSearch(s.searchTemplate, s.baseUrl, q, ck)
        val all = NsfwGuard.analyzeHits(p.hits, s.baseUrl)
        val ranked = all.filter { Rel.hit(q, it, true) > 0 }.sortedByDescending { Rel.hit(q, it, true) }
        val shown = if (lib.settings.filterByName && ranked.isNotEmpty()) ranked else all
        val note = when {
            all.isEmpty() && s.browserSearch -> "Este site só pesquisa pelo navegador interno do celular. Pesquise por lá ou abra o site."
            all.isEmpty() -> "Nada encontrado."
            shown.size < all.size -> "${all.size - shown.size} resultado(s) sem relação com o nome foram escondidos."
            lib.settings.filterByName && ranked.isEmpty() -> "Nenhum título combinou; mostrando o que o site devolveu."
            else -> ""
        }
        return Pair(SearchRow(s, hits = shown, next = p.next, note = note), tpl)
    }

    fun loadMore(base: String) {
        val row = rows.firstOrNull { it.source.baseUrl == base } ?: return
        val next = row.next ?: return
        if (row.loading) return
        rows = rows.map { if (it.source.baseUrl == base) it.copy(loading = true) else it }
        scope.launch {
            val p = try { withContext(Dispatchers.IO) { Net.pageG(next, cookieFor(next)) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            rows = rows.map { r ->
                if (r.source.baseUrl != base) r
                else if (p == null) r.copy(loading = false, error = "Não consegui carregar mais.")
                else {
                    val seen = r.hits.map { it.pageUrl }.toHashSet()
                    val add = NsfwGuard.analyzeHits(p.hits.filter { seen.add(it.pageUrl) }, base)
                    r.copy(hits = r.hits + add, next = p.next?.takeIf { add.isNotEmpty() }, loading = false, error = null)
                }
            }
        }
    }

    // ------------------------------------------------------------------ itens da biblioteca
    /** Adiciona um resultado da busca à biblioteca (vai para a nuvem e aparece no celular). */
    fun addHit(s: Source, h: Hit, cats: List<String>, fav: Boolean = false) {
        if (lib.items.any { it.pageUrl == h.pageUrl }) { toast("Já está na biblioteca."); return }
        val now = System.currentTimeMillis()
        val item = Item(h.pageUrl, s.baseUrl, h.title, h.thumb, effKind(s, h), h.adult || s.adult, categories = cats,
            updatedMs = now, addedMs = now, author = h.author ?: "", fav = fav)
        mutate { l -> if (l.items.any { it.pageUrl == item.pageUrl }) l else l.copy(items = l.items + item) }
        toast("Adicionado à biblioteca ✓")
        enrich(item)
    }

    /** Em segundo plano: quantos episódios/capítulos a página tem hoje (para a etiqueta "Novo"), descrição, tags e autor. */
    private fun enrich(item: Item) {
        scope.launch {
            val ck = cookieFor(item.pageUrl)
            val n = try { withContext(Dispatchers.IO) { Net.countContent(item.pageUrl, item.kind, ck) } } catch (e: CancellationException) { throw e } catch (e: Exception) { 0 }
            val d = try { withContext(Dispatchers.IO) { Net.details(item.pageUrl, ck) } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (n <= 0 && d == null) return@launch
            val now = System.currentTimeMillis()
            mutate { l -> l.copy(items = l.items.map { i ->
                if (i.pageUrl != item.pageUrl) i else i.copy(
                    baseCount = if (i.baseCount == 0 && n > 0) n else i.baseCount, liveCount = if (n > 0) n else i.liveCount, checkedMs = now,
                    desc = if (i.desc.isBlank()) d?.desc ?: "" else i.desc, tags = if (i.tags.isEmpty()) d?.tags ?: emptyList() else i.tags,
                    author = if (i.author.isBlank()) d?.author ?: "" else i.author, updatedMs = now)
            }) }
        }
    }

    fun toggleFav(item: Item) = mutate { l ->
        val now = System.currentTimeMillis()
        l.copy(items = l.items.map { if (it.pageUrl == item.pageUrl) it.copy(fav = !it.fav, updatedMs = now) else it })
    }

    fun toggleCategory(item: Item, name: String) = mutate { l ->
        val now = System.currentTimeMillis()
        l.copy(items = l.items.map { if (it.pageUrl == item.pageUrl) it.copy(categories = if (name in it.categories) it.categories - name else it.categories + name, updatedMs = now) else it })
    }

    fun addCategory(name: String, k: Kind?) {
        val n = name.trim(); if (n.isEmpty() || lib.categories.any { it.name.equals(n, true) }) return
        mutate { l -> l.copy(categories = l.categories + Category(n, false, k?.noImage())) }
    }

    fun removeItem(item: Item) {
        if (selected == item.pageUrl) selected = null
        mutate { l -> l.copy(items = l.items.filter { it.pageUrl != item.pageUrl }, pendingDeletes = l.pendingDeletes + "items|${item.pageUrl}") }
        toast("Removido da biblioteca.")
    }

    // ------------------------------------------------------------------ visto / progresso (vai para a nuvem e aparece no celular)
    private fun withProgress(l: Library, urls: List<String>, now: Long, f: (Progress) -> Progress): Library {
        val set = urls.toHashSet(); val byUrl = l.progress.associateBy { it.pageUrl }
        return l.copy(progress = l.progress.filter { it.pageUrl !in set } + urls.map { u -> f(byUrl[u] ?: Progress(u)).copy(updatedMs = now) })
    }

    /** Marca como visto/lido (ou desmarca). Para episódio/capítulo, [parent] é a página da série e [label] o nome dele. */
    fun setDone(url: String, done: Boolean, parent: String = "", label: String = "") = mutate { l ->
        withProgress(l, listOf(url), System.currentTimeMillis()) { old ->
            old.copy(done = done, positionMs = if (done) old.positionMs else 0L, pageIndex = if (done) old.pageIndex else 0,
                parent = parent.ifBlank { old.parent }, label = label.ifBlank { old.label })
        }
    }

    fun setDoneMany(parent: String, list: List<Episode>, done: Boolean) = mutate { l ->
        val titles = list.associate { it.url to it.title }
        withProgress(l, list.map { it.url }, System.currentTimeMillis()) { old ->
            old.copy(done = done, positionMs = if (done) old.positionMs else 0L, pageIndex = if (done) old.pageIndex else 0,
                parent = parent, label = titles[old.pageUrl]?.takeIf { it.isNotBlank() } ?: old.label)
        }
    }

    /** Abre o episódio/capítulo no navegador e anota que você abriu (o celular mostra em "Continuar"). */
    fun openEpisode(item: Item, ep: Episode) {
        openUrl(ep.url)
        mutate { l ->
            withProgress(l, listOf(ep.url), System.currentTimeMillis()) { old -> old.copy(parent = item.pageUrl, label = ep.title.ifBlank { old.label }) }
        }
    }

    fun loadEpisodes(item: Item) {
        if (eps[item.pageUrl]?.loading == true) return
        eps = eps + (item.pageUrl to EpState(loading = true))
        scope.launch {
            val ck = cookieFor(item.pageUrl)
            val r = try { withContext(Dispatchers.IO) { Net.episodes(item.pageUrl, ck, loose = item.kind == Kind.COMIC) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            eps = eps + (item.pageUrl to
                if (r == null) EpState(error = "Não consegui abrir a página.")
                else if (r.isEmpty()) EpState(error = "Essa página não lista episódios/capítulos (ou só aparecem no navegador interno do celular).")
                else EpState(list = r))
        }
    }

    // ------------------------------------------------------------------ fontes
    fun addSource(rawUrl: String, name: String, forced: Kind?) {
        if (busy) return
        scope.launch {
            busy = true
            val url = rawUrl.trim().let { t -> if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t" }
            val hasQ = "{q}" in url
            val scheme = url.substringBefore("://"); val host = url.substringAfter("://").substringBefore("/")
            val base = if (hasQ) "$scheme://$host" else url
            if (lib.sources.any { it.baseUrl == base }) { toast("Essa fonte já existe."); busy = false; return@launch }
            val src = withContext(Dispatchers.IO) {
                try {
                    var adult = Nsfw.detect(url, name) || Net.pageLooksAdult(base, "")
                    val an = try { Net.analyze(base, "") } catch (e: Exception) { Analysis(null, false) }
                    if (an.adult) adult = true
                    val k = (forced ?: an.kind ?: hostKind(base) ?: Kind.VIDEO).noImage()
                    val tpl = if (hasQ) url else Net.discoverSearch(base, "")
                    val cats = try { Net.discoverCategories(base, "") } catch (e: Exception) { emptyList() }
                    Source(base, name.ifBlank { host }, tpl, k, adult, cats = cats)
                } catch (e: Exception) { null }
            }
            busy = false
            if (src == null) { toast("Não consegui abrir esse link. Confira o endereço e a internet."); return@launch }
            markDirtySource(src.baseUrl)
            mutate { it.copy(sources = it.sources + src) }
            AdBlock.protect((lib.sources).mapNotNull { hostOf(it.baseUrl) })
            toast(if (src.searchTemplate == null) "Fonte adicionada, mas não achei a busca automática. Cole o link de busca com {q}, ex.: https://site.com/?s={q}" else "Fonte adicionada ✓")
        }
    }

    fun editSource(s: Source, f: (Source) -> Source) {
        markDirtySource(s.baseUrl)
        mutate { l -> l.copy(sources = l.sources.map { if (it.baseUrl == s.baseUrl) f(it) else it }) }
    }

    fun setSourceKinds(s: Source, ks: List<Kind>) {
        if (ks.isEmpty()) return
        editSource(s) { it.copy(kind = ks.first(), extraKinds = ks.drop(1)) }
    }

    /** Remove a fonte e, como no celular, os itens da biblioteca que vieram dela. */
    fun removeSource(s: Source) {
        val urls = lib.items.filter { it.sourceUrl == s.baseUrl }.map { it.pageUrl }.toHashSet()
        if (selected in urls) selected = null
        syncState = syncState.copy(dirtySources = syncState.dirtySources - s.baseUrl); Store.saveSyncState(syncState)
        mutate { l -> l.copy(
            sources = l.sources.filter { it.baseUrl != s.baseUrl },
            items = l.items.filter { it.pageUrl !in urls },
            progress = l.progress.filter { it.pageUrl !in urls && it.parent !in urls },
            pendingDeletes = l.pendingDeletes + "sources|${s.baseUrl}" + urls.map { "items|$it" }) }
        toast("Fonte removida" + (if (urls.isNotEmpty()) " com ${urls.size} item(ns)." else "."))
    }
}
