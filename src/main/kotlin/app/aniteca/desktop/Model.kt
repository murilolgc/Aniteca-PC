package app.aniteca.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.midiahub.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import java.io.File
import java.net.URI
import java.text.Normalizer
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object AppInfo { const val VERSION = "1.16.0" }

fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/** Uma linha da busca: o que veio de UMA fonte. */
data class SearchRow(val source: Source, val hits: List<Hit> = emptyList(), val next: String? = null, val loading: Boolean = false,
    val error: String? = null, val note: String = "")

/** O que a tela de detalhe mostra de uma obra: episódios/capítulos (com temporadas), descrição, tags. */
data class DetailState(val loading: Boolean = false, val loaded: Boolean = false, val eps: List<Episode> = emptyList(),
    val desc: String = "", val tags: List<Tag> = emptyList(), val author: String? = null, val error: String? = null)

/** Um vídeo pronto para tocar no player do app: as versões achadas (qualidades), de onde recomeçar e a quem pertence o progresso. */
class PlayReq(val book: Item, val ep: Episode?, val title: String, val url: String, val variants: List<Net.VVar>, val startMs: Long)

/** Estado do app: login, biblioteca (mesmo formato do celular), busca, amizades e sincronização. */
class Model(private val scope: CoroutineScope) {
    private val secrets = FileSecrets(File(Store.dir, "secrets.json"))
    val cloud = Cloud(secrets)
    val fr = FriendsState(cloud, scope)

    init {
        // login da versão 1.0 (só leitura) -> cofre novo, para não pedir a senha de novo
        if (!cloud.loggedIn()) Store.loadLegacySession()?.let { s ->
            secrets.put("access", s.access); secrets.put("refresh", s.refresh); secrets.put("email", s.email)
        }
        Store.deleteLegacy()
        AdBlock.start(Store.dir)
    }

    init { Gate.setEmail(cloud.email) }
    var lib by mutableStateOf((Store.loadLibrary() ?: Library()).migrated().also { AdBlock.protect(it.sources.mapNotNull { s -> hostOf(s.baseUrl) }) })
        private set
    var loggedIn by mutableStateOf(cloud.loggedIn())
    var email by mutableStateOf(cloud.email ?: "")
    var nick by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)         // entrando na conta / adicionando fonte
    var syncing by mutableStateOf(false)
    var status by mutableStateOf("")
    var loginError by mutableStateOf<String?>(null)
    var toastMsg by mutableStateOf("")
    var unsynced by mutableStateOf(false)     // há mudanças que ainda não subiram para a nuvem

    init { AdBlock.enabled = lib.settings.adBlock }

    // ---- atualização do app (GitHub Releases) ----
    var update by mutableStateOf<UpdateInfo?>(null)
    var updDismissed by mutableStateOf(false)
    var updProgress by mutableStateOf<Float?>(null)
    var updMsg by mutableStateOf("")
    var checkingUpd by mutableStateOf(false)
    var showNotes by mutableStateOf(false)
    var exitRequested by mutableStateOf(false)
    private var updReady: File? = null

    // ---- navegação ----
    var tab by mutableStateOf(5)                       // 0 biblioteca · 1 buscar · 2 fontes · 3 amigos · 4 ajustes
    var viewing by mutableStateOf<Item?>(null)         // obra aberta (da biblioteca ou de um resultado)
    var groupKey by mutableStateOf<String?>(null)      // série (continuações) aberta na biblioteca
    var details by mutableStateOf<Map<String, DetailState>>(emptyMap())

    // ---- biblioteca ----
    var libQuery by mutableStateOf("")
    var libSearching by mutableStateOf(false)
    var favOnly by mutableStateOf(false)
    var newOnly by mutableStateOf(false)
    var seenFilter by mutableStateOf(0)   // 0 tudo · 1 vistos · 2 não vistos
    var shuffleSeed by mutableStateOf(1)
    var selection by mutableStateOf<Set<String>>(emptySet())
    var checking by mutableStateOf(false)

    // ---- player próprio ----
    var playing by mutableStateOf<PlayReq?>(null)
    var playLoading by mutableStateOf("")
    var vlcMissing by mutableStateOf(false)
    var fullscreen by mutableStateOf(false)
    private var vlcOk: Boolean? = null

    // ---- busca ----
    var sQuery by mutableStateOf("")
    var sKind by mutableStateOf<Kind?>(null)
    var sSources by mutableStateOf<Set<String>>(emptySet())   // vazio = todas as fontes do tipo
    var sInit by mutableStateOf(false)
    var rows by mutableStateOf<List<SearchRow>>(emptyList())
    var searching by mutableStateOf(false)
    var sFocus by mutableStateOf<String?>(null)        // baseUrl da fonte aberta (a busca vale só para ela)
    var sSearched by mutableStateOf("")
    private var searchJob: Job? = null

    private var syncState = Store.loadSyncState()
    private var mutations = 0L
    private var saveJob: Job? = null
    private var syncJob: Job? = null
    private var toastJob: Job? = null
    private val syncMutex = Mutex()
    private var syncAgain = false

    fun toast(msg: String) { toastMsg = msg; toastJob?.cancel(); toastJob = scope.launch { delay(4000); toastMsg = "" } }

    // ------------------------------------------------------------------ gravar e sincronizar
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch { delay(800); val l = lib; withContext(Dispatchers.IO) { Store.saveLibrary(l) } }
    }

    /** Muda a biblioteca, guarda no computador e (com [sync]) manda para a nuvem em poucos segundos. */
    /** Releitura única após atualizar (igual ao celular). */
    private fun rescanOnce() { if (lib.settings.scanVer < SCAN_VER) mutate(sync = false) { it.reanalyze() } }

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
    fun signIn(mail: String, pass: String, signUp: Boolean = false) {
        if (mail.isBlank() || pass.isEmpty() || busy) return
        scope.launch {
            busy = true; loginError = null
            val err = cloud.auth(mail.trim(), pass, signUp)
            busy = false
            if (err == null) { Gate.setEmail(cloud.email ?: mail.trim()); loggedIn = true; email = cloud.email ?: mail.trim(); sync(); loadNick() } else loginError = err
        }
    }

    private fun leave() {
        cloud.logout(); Gate.setEmail(null)
        secrets.removeWhere { it.startsWith("cookie|") || it.startsWith("cred|") }
        Store.clearAccount()
        syncState = SyncState(); lib = Library(); loggedIn = false; email = ""; nick = null; status = ""; unsynced = false
        viewing = null; groupKey = null; selection = emptySet(); libQuery = ""; libSearching = false; favOnly = false; newOnly = false
        tab = 0; rows = emptyList(); sFocus = null; details = emptyMap(); fr.clear()
    }
    fun signOut() { leave(); loginError = null }

    fun loadNick() { scope.launch { nick = try { cloud.loadNick() } catch (e: CancellationException) { throw e } catch (e: Exception) { nick } } }

    fun setNick(n: String, done: (String?) -> Unit) {
        scope.launch {
            busy = true
            val e = cloud.setNick(n.trim())
            if (e == null) nick = n.trim()
            busy = false; done(e)
        }
    }

    fun shareAvatar(e: String, c: Long) { scope.launch { cloud.setAvatar(e, c) } }
    /** Só envia quando a pessoa pede: o que ela escreveu + o endereço e o modelo da página aberta. */
    fun reportError(book: Item, note: String, done: (String) -> Unit) {
        scope.launch {
            val model = try { withContext(Dispatchers.IO) { Net.reportModel(book.pageUrl, cookieFor(book.pageUrl), book.kind, "") } } catch (e: Exception) { "{}" }
            val err = cloud.sendReport(VERSION, book.kind.name, book.pageUrl, book.sourceUrl, note, model)
            done(if (err == null) "Relato enviado. Obrigado!" else "Não consegui enviar: $err")
        }
    }
    fun sendPasswordCode(done: (String?) -> Unit) { scope.launch { done(cloud.sendCode(email)) } }
    /** Só troca depois de conferir a senha atual ou o código do e-mail. */
    fun changePasswordChecked(proof: String, byCode: Boolean, p: String, done: (String?) -> Unit) {
        scope.launch {
            busy = true
            val wrong = if (byCode) cloud.checkCode(email, proof) else cloud.auth(email, proof, false)
            busy = false
            if (wrong != null) done(wrong) else changePassword(p, done)
        }
    }
    fun changePassword(p: String, done: (String?) -> Unit) { scope.launch { busy = true; val e = cloud.changePassword(p); busy = false; done(e) } }
    fun sendIdea(text: String, done: (String?) -> Unit) { scope.launch { busy = true; val e = cloud.sendIdea(text.trim()); busy = false; done(e) } }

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

    // ------------------------------------------------------------------ ajustes da biblioteca (só neste computador)
    private fun setting(f: (Settings) -> Settings) = mutate(sync = false) { it.copy(settings = f(it.settings)) }
    fun setShowAdult(b: Boolean) = setting { it.copy(showAdult = b) }
    fun setLibType(i: Int) { selection = emptySet(); setting { it.copy(libraryType = i, libraryCat = "all") } }
    fun setLibCat(v: String) { if (lib.settings.libraryCat != v) setting { it.copy(libraryCat = v) } }
    fun setSort(v: String) = setting { it.copy(librarySort = v) }
    fun setGrid(b: Boolean) = setting { it.copy(libraryGrid = b) }
    fun setGroupSimilar(b: Boolean) = setting { it.copy(groupSimilar = b) }
    fun setFilterByName(b: Boolean) = setting { it.copy(filterByName = b) }
    fun setAdBlock(b: Boolean) { AdBlock.enabled = b; setting { it.copy(adBlock = b) } }

    // ------------------------------------------------------------------ busca
    /** Ao abrir a aba Buscar pela primeira vez: as fontes favoritas já vêm marcadas (como no celular). */
    fun initSearch() {
        if (sInit) return
        sInit = true
        val fav = lib.sources.filter { it.favorite }.map { it.baseUrl }.toSet()
        if (fav.isNotEmpty()) sSources = fav
    }

    /** Busca em todas as fontes escolhidas; dentro de uma fonte aberta ([sFocus]) a busca vale só para ela, como no celular. */
    fun search() {
        val q = sQuery.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        val k = sKind
        val focus = sFocus
        val pool = lib.sources.filter { s ->
            if (focus != null) s.baseUrl == focus
            else (lib.settings.showAdult || !s.adult) && (k == null || s.has(k)) && (sSources.isEmpty() || s.baseUrl in sSources)
        }
        sSearched = q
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

    /** Transforma um resultado da busca no "livro" que a tela de detalhe abre (ainda fora da biblioteca). */
    fun itemOfHit(s: Source, h: Hit): Item =
        lib.items.firstOrNull { it.pageUrl == h.pageUrl }
            ?: Item(h.pageUrl, s.baseUrl, h.title, h.thumb, effKind(s, h), h.adult || s.adult, author = h.author ?: "")

    // ------------------------------------------------------------------ detalhe da obra
    fun openItem(i: Item) { viewing = i; loadDetail(i) }
    fun closeItem() { viewing = null }

    fun loadDetail(i: Item, force: Boolean = false) {
        val cur = details[i.pageUrl]
        if (!force && cur != null && (cur.loading || cur.loaded)) return
        details = details + (i.pageUrl to (cur ?: DetailState()).copy(loading = true, error = null))
        scope.launch {
            val ck = cookieFor(i.pageUrl)
            val eps = try { withContext(Dispatchers.IO) { Net.episodes(i.pageUrl, ck, loose = i.kind != Kind.VIDEO) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            val d = try { withContext(Dispatchers.IO) { Net.details(i.pageUrl, ck) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            details = details + (i.pageUrl to DetailState(
                loading = false, loaded = true, eps = eps.orEmpty(), desc = d?.desc ?: "", tags = d?.tags ?: emptyList(), author = d?.author,
                error = if (eps == null && d == null) "Não consegui abrir a página da obra." else null))
        }
    }

    // ------------------------------------------------------------------ itens da biblioteca
    fun inLibrary(url: String) = lib.items.any { it.pageUrl == url }

    /** Adiciona uma obra à biblioteca (vai para a nuvem e aparece no celular). */
    fun addItem(book: Item, cats: List<String>, fav: Boolean = book.fav) {
        if (inLibrary(book.pageUrl)) { toast("Já está na biblioteca."); return }
        val now = System.currentTimeMillis()
        val item = book.copy(categories = cats, updatedMs = now, addedMs = now, fav = fav, epOf = "")
        mutate { l -> if (l.items.any { it.pageUrl == item.pageUrl }) l else l.copy(items = l.items + item) }
        toast("Adicionado à biblioteca ✓")
        if (viewing?.pageUrl == item.pageUrl) viewing = item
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

    private fun updateItems(urls: Set<String>, f: (Item) -> Item) {
        val now = System.currentTimeMillis()
        mutate { l -> l.copy(items = l.items.map { if (it.pageUrl in urls) f(it).copy(updatedMs = now) else it }) }
    }

    fun toggleFav(book: Item) {
        val mine = lib.items.firstOrNull { it.pageUrl == book.pageUrl }
        if (mine == null) addItem(book, emptyList(), fav = true) else updateItems(setOf(mine.pageUrl)) { it.copy(fav = !it.fav) }
    }

    fun setCategories(urls: Set<String>, cats: List<String>) = updateItems(urls) { it.copy(categories = cats) }
    fun addCategoriesTo(urls: Set<String>, cats: List<String>) = updateItems(urls) { it.copy(categories = (it.categories + cats).distinct()) }
    fun toggleItemAdult(i: Item) = updateItems(setOf(i.pageUrl)) { it.copy(adult = !it.adult) }
    fun editItem(i: Item, title: String, author: String) = updateItems(setOf(i.pageUrl)) { it.copy(title = title.ifBlank { it.title }, author = author.trim()) }

    fun addCategory(name: String, nsfw: Boolean, k: Kind?) {
        val n = name.trim(); if (n.isEmpty() || lib.categories.any { it.name.equals(n, true) }) return
        mutate { l -> l.copy(categories = l.categories + Category(n, nsfw, k?.noImage())) }
    }

    fun renameCategory(old: String, new: String, nsfw: Boolean) {
        val n = new.trim(); if (n.isEmpty()) return
        mutate { l -> l.copy(
            categories = l.categories.map { if (it.name == old) it.copy(name = n, nsfw = nsfw) else it },
            items = l.items.map { i -> if (old in i.categories) i.copy(categories = i.categories.map { c -> if (c == old) n else c }, updatedMs = System.currentTimeMillis()) else i },
            pendingDeletes = if (n != old) l.pendingDeletes + "categories|$old" else l.pendingDeletes) }
        if (lib.settings.libraryCat == "c:$old") setLibCat("c:$n")
    }

    fun deleteCategory(name: String) {
        mutate { l -> l.copy(
            categories = l.categories.filter { it.name != name },
            items = l.items.map { i -> if (name in i.categories) i.copy(categories = i.categories - name, updatedMs = System.currentTimeMillis()) else i },
            pendingDeletes = l.pendingDeletes + "categories|$name") }
        if (lib.settings.libraryCat == "c:$name") setLibCat("all")
    }

    fun removeItems(urls: Set<String>) {
        if (urls.isEmpty()) return
        if (viewing?.pageUrl in urls) viewing = null
        selection = selection - urls
        mutate { l -> l.copy(items = l.items.filter { it.pageUrl !in urls }, pendingDeletes = l.pendingDeletes + urls.map { "items|$it" }) }
        toast(if (urls.size == 1) "Removido da biblioteca." else "${urls.size} obras removidas da biblioteca.")
    }

    /** Em segundo plano, olha se as obras têm episódios/capítulos novos (etiqueta "Novo"). Sem [force], só as não olhadas nas últimas 6 horas. */
    fun checkNew(force: Boolean = false) {
        if (checking) return
        val kind = activeKinds().getOrElse(lib.settings.libraryType) { Kind.VIDEO }
        val now = System.currentTimeMillis()
        val targets = lib.items.filter { it.epOf.isEmpty() && it.kind.noImage() == kind && (force || now - it.checkedMs > 6 * 3_600_000L) }
        if (targets.isEmpty()) { if (force) toast("Tudo já está em dia."); return }
        checking = true
        scope.launch {
            val sem = Semaphore(4)
            var changed = 0
            coroutineScope {
                targets.map { t -> async {
                    sem.withPermit {
                        val n = try { withContext(Dispatchers.IO) { Net.countContent(t.pageUrl, t.kind, cookieFor(t.pageUrl)) } }
                            catch (e: CancellationException) { throw e } catch (e: Exception) { 0 }
                        if (n > 0) { applyCount(t.pageUrl, n); if (n > t.liveCount && t.baseCount > 0 && n > t.baseCount) changed++ }
                    }
                } }.awaitAll()
            }
            checking = false
            if (force) toast(if (changed > 0) "$changed obra(s) com novidades." else "Nenhuma novidade.")
        }
    }

    private fun applyCount(url: String, n: Int) {
        val cur = lib.items.firstOrNull { it.pageUrl == url } ?: return
        val now = System.currentTimeMillis()
        if (cur.liveCount == n && cur.baseCount > 0) { updateCheckedOnly(url, now); return }
        mutate { l -> l.copy(items = l.items.map { i ->
            if (i.pageUrl != url) i else i.copy(baseCount = if (i.baseCount == 0) n else i.baseCount, liveCount = n, checkedMs = now, updatedMs = now) }) }
    }
    private fun updateCheckedOnly(url: String, now: Long) = mutate(sync = false) { l -> l.copy(items = l.items.map { if (it.pageUrl == url) it.copy(checkedMs = now) else it }) }

    /** Viu/abriu: o que era novidade passa a ser conhecido (some a etiqueta "Novo"). */
    private fun acknowledgeNew(item: Item) {
        val cur = lib.items.firstOrNull { it.pageUrl == item.pageUrl } ?: return
        if (!cur.hasNew()) return
        updateItems(setOf(cur.pageUrl)) { it.copy(baseCount = it.liveCount) }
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

    /** Vários itens da biblioteca de uma vez (seleção): visto/lido ou não. */
    fun setDoneItems(urls: Set<String>, done: Boolean) {
        if (urls.isEmpty()) return
        mutate { l -> withProgress(l, urls.toList(), System.currentTimeMillis()) { old ->
            old.copy(done = done, positionMs = if (done) old.positionMs else 0L, pageIndex = if (done) old.pageIndex else 0) } }
    }

    /** Episódios/capítulos de uma obra de uma vez. */
    fun setDoneEps(book: Item, list: List<Episode>, done: Boolean) {
        if (list.isEmpty()) return
        val titles = list.associate { it.url to epName(it) }
        mutate { l -> withProgress(l, list.map { it.url }, System.currentTimeMillis()) { old ->
            old.copy(done = done, positionMs = if (done) old.positionMs else 0L, pageIndex = if (done) old.pageIndex else 0,
                parent = book.pageUrl, label = titles[old.pageUrl]?.takeIf { it.isNotBlank() } ?: old.label) } }
        if (done) acknowledgeNew(book)
    }

    /** Abre no navegador e anota que você abriu (o celular mostra onde você parou). Para vídeo, o app toca no player próprio ([play]). */
    fun browserOpen(book: Item, ep: Episode?) {
        openUrl(ep?.url ?: book.pageUrl)
        val url = ep?.url ?: book.pageUrl
        mutate { l -> withProgress(l, listOf(url), System.currentTimeMillis()) { old ->
            old.copy(parent = if (ep != null) book.pageUrl else old.parent, label = ep?.let { epName(it) } ?: old.label) } }
        acknowledgeNew(book)
    }

    /** Episódio/capítulo: vídeo toca dentro do app; quadrinho abre no navegador. */
    fun openEpisode(book: Item, ep: Episode) { if (book.kind.noImage() == Kind.VIDEO) play(book, ep) else read(book, ep) }

    /** Obra sem lista de episódios: a própria página é o vídeo. */
    fun openBook(book: Item) { if (book.kind.noImage() == Kind.VIDEO) play(book, null) else read(book, null) }

    var reading by mutableStateOf<ReadReq?>(null)
        private set
    private fun read(book: Item, ep: Episode?) {
        reading = ReadReq(book, ep?.url ?: book.pageUrl, ep?.let { epName(it) } ?: book.title, ep)
        acknowledgeNew(book)
    }
    fun closeReader() { reading = null; mutate { it } }   // sincroniza ao sair
    fun saveReading(r: ReadReq, page: Int, total: Int, end: Boolean) = mutate(sync = false) { l ->
        withProgress(l, listOf(r.url), System.currentTimeMillis()) { old ->
            old.copy(pageIndex = page, total = total, done = old.done || end,
                parent = if (r.ep != null) r.book.pageUrl else old.parent, label = r.ep?.let { epName(it) } ?: old.label)
        }
    }

    // ---- ideias recebidas (a nuvem só deixa essa conta ver e apagar) ----
    var inbox by mutableStateOf<List<Idea>>(emptyList())
        private set
    var inboxError by mutableStateOf<String?>(null)
        private set
    fun loadIdeas() { scope.launch { val (l, e) = cloud.ideas(); inbox = l; inboxError = e } }
    fun removeIdea(id: String) { scope.launch { val e = cloud.deleteIdea(id); if (e == null) inbox = inbox.filter { it.id != id } else inboxError = e } }

    // ------------------------------------------------------------------ player próprio (VLC)
    private suspend fun vlcAvailable(): Boolean {
        vlcOk?.let { return it }
        val ok = withContext(Dispatchers.IO) { try { bundledVlc() != null || NativeDiscovery().discover() } catch (e: Throwable) { false } }
        vlcOk = ok
        return ok
    }

    /** Acha o endereço real do vídeo de uma página (como o player do celular) e monta o pedido de reprodução; null se não achou. Não mexe na tela. */
    suspend fun resolvePlay(book: Item, ep: Episode?): PlayReq? {
        val url = ep?.url ?: book.pageUrl
        val title = if (ep != null) book.title + " · " + epName(ep) else book.title
        val ck = cookieFor(url)
        suspend fun find(): List<String> = withContext(Dispatchers.IO) { try { Sniffer.videos(url, ck) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } }
        var urls = find()
        if (urls.isEmpty()) { delay(1200); urls = find() }
        val vs = if (urls.isEmpty()) emptyList() else withContext(Dispatchers.IO) {
            try { Net.variants(urls.filter { !it.contains(".mpd", true) }, url, ck) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() } }
        val first = Net.pickVariant(vs, 0) ?: return null
        val ordered = listOf(first) + vs.filter { it !== first }.sortedByDescending { it.height ?: 0 }
        val old = lib.progress.firstOrNull { it.pageUrl == url }
        val start = if (old != null && !old.done && old.positionMs > 8000) old.positionMs - 3000 else 0L
        return PlayReq(book, ep, title, url, ordered, start)
    }

    /** Anota que você abriu este vídeo (aparece em "Continuar" no celular) e tira a etiqueta "Novo" do que já foi visto. */
    fun noteOpened(req: PlayReq) {
        mutate { l -> withProgress(l, listOf(req.url), System.currentTimeMillis()) { o ->
            o.copy(parent = if (req.ep != null) req.book.pageUrl else o.parent, label = req.ep?.let { epName(it) } ?: o.label) } }
        acknowledgeNew(req.book)
    }

    /** Toca dentro do app. Sem VLC avisa; sem achar o vídeo abre a página no navegador. */
    fun play(book: Item, ep: Episode?) {
        if (playLoading.isNotEmpty() || playing != null) return
        scope.launch {
            try {
                playLoading = "Procurando o vídeo…"
                if (!vlcAvailable()) { vlcMissing = true; return@launch }
                val req = resolvePlay(book, ep)
                if (req == null) { toast("Não consegui achar o vídeo desta página; abri no navegador."); browserOpen(book, ep); return@launch }
                noteOpened(req)
                playing = req
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { toast("Não consegui tocar: ${e.message}") }
            finally { playLoading = "" }
        }
    }

    fun closePlayer() { playing = null; fullscreen = false }

    /** Guarda onde você parou (minuto e duração); ao passar de 95% conta como visto. Durante a reprodução ([sync] falso) só marca para subir na próxima sincronização. */
    fun saveProgress(req: PlayReq, pos: Long, dur: Long, ended: Boolean, sync: Boolean) {
        if (dur <= 0 && !ended) return
        val done = ended || (dur > 0 && pos >= dur * 95 / 100)
        mutate(sync = sync) { l -> withProgress(l, listOf(req.url), System.currentTimeMillis()) { old ->
            old.copy(positionMs = pos.coerceAtLeast(0L), durationMs = if (dur > 0) dur else old.durationMs, done = done || (old.done && pos <= 0L),
                parent = if (req.ep != null) req.book.pageUrl else old.parent, label = req.ep?.let { epName(it) } ?: old.label) } }
        if (!sync) unsynced = true
    }

    fun nextEpisode(req: PlayReq): Episode? {
        val eps = details[req.book.pageUrl]?.eps ?: return null
        val i = eps.indexOfFirst { it.url == req.url }
        return if (i >= 0) eps.getOrNull(i + 1) else null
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
        if (viewing?.pageUrl in urls) viewing = null
        syncState = syncState.copy(dirtySources = syncState.dirtySources - s.baseUrl); Store.saveSyncState(syncState)
        mutate { l -> l.copy(
            sources = l.sources.filter { it.baseUrl != s.baseUrl },
            items = l.items.filter { it.pageUrl !in urls },
            progress = l.progress.filter { it.pageUrl !in urls && it.parent !in urls },
            pendingDeletes = l.pendingDeletes + "sources|${s.baseUrl}" + urls.map { "items|$it" }) }
        toast("Fonte removida" + (if (urls.isNotEmpty()) " com ${urls.size} item(ns)." else "."))
    }

    init { rescanOnce() }
}
