package app.aniteca.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.midiahub.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * A busca do PC, com as mesmas regras da do celular (AppState.kt no Android): uma busca por vez, resultados fonte a fonte,
 * autor, categorias devolvidas como resultado, só miniaturas que abrem, "carregar mais" e busca dentro de uma fonte com volta.
 * A diferença: aqui várias fontes são pesquisadas ao mesmo tempo.
 */
class SearchState(private val m: Model, private val scope: CoroutineScope) {
    var q by mutableStateOf("")
    var kind by mutableStateOf(Kind.VIDEO)
    var tagMode by mutableStateOf(false)
    var pinnedOnly by mutableStateOf(true)      // 📌 Fixado = só as fontes favoritas (sem nenhuma, vale como "Todas")
    var onlyResults by mutableStateOf(false)    // "Há resultados" = esconde as fontes que não devolveram nada
    var expanded by mutableStateOf<String?>(null)   // fonte aberta (baseUrl); null = uma linha por fonte

    var results by mutableStateOf<List<Pair<Source, Hit>>>(emptyList()); private set
    var searched by mutableStateOf<List<Source>>(emptyList()); private set   // viram linhas, mesmo sem resultado
    var done by mutableStateOf<Set<String>>(emptySet()); private set
    var problems by mutableStateOf<Map<String, String>>(emptyMap()); private set   // fonte -> o que deu errado
    var label by mutableStateOf(""); private set
    var info by mutableStateOf(""); private set
    var catMatches by mutableStateOf<List<Pair<Source, SiteCat>>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    var findingCats by mutableStateOf<String?>(null); private set
    var moreTick by mutableStateOf(0); private set

    private val lib get() = m.lib
    private var job: Job? = null
    private var moreJob: Job? = null
    private var gen = 0
    private val cursors = mutableMapOf<String, String>()   // fonte -> próxima página ("fonte#cat#link" = páginas de uma categoria)
    private var curQuery: String? = null
    private var strict = false
    private var pages = 0
    private val TAX = "#cat#"
    private val taxHits = HashSet<String>()           // vieram de uma categoria: o filtro de nome não corta
    private val taxOpened = mutableListOf<String>()

    private class Snap(val results: List<Pair<Source, Hit>>, val cursors: Map<String, String>, val label: String, val searched: List<Source>,
        val done: Set<String>, val query: String?, val info: String, val strict: Boolean, val cats: List<Pair<Source, SiteCat>>, val pages: Int,
        val taxHits: Set<String>, val problems: Map<String, String>)
    private var snap: Snap? = null

    fun visibleSources(k: Kind = kind) = lib.sources.filter { (lib.settings.showAdult || !it.adult) && it.has(k) }
    /** Vazio = todas as fontes do tipo. */
    private fun chosen(): Set<String> = if (pinnedOnly) visibleSources().filter { it.favorite }.map { it.baseUrl }.toSet() else emptySet()
    private fun pool(k: Kind, only: Set<String>) = lib.sources.filter { (lib.settings.showAdult || !it.adult) && it.has(k) && (only.isEmpty() || it.baseUrl in only) }

    private fun remember(t: String) { if (t.length >= 2) m.mutate(sync = false) { l ->
        l.copy(settings = l.settings.copy(searchHistory = (listOf(t) + l.settings.searchHistory.filter { !it.equals(t, true) }).take(60))) } }

    /** Botão Buscar. Com uma fonte aberta, pesquisa só nela. */
    fun go() {
        val text = q.trim()
        if (text.isEmpty()) return
        if (Safety.term(text, lib.settings.showAdult)) { info = Safety.MESSAGE; m.toast(Safety.MESSAGE); return }
        remember(text)
        val ex = expanded
        if (ex != null) {
            if (snap == null) snap = Snap(results, cursors.toMap(), label, searched, done, curQuery, info, strict, catMatches, pages, taxHits.toSet(), problems)
            if (tagMode) searchTag(text, setOf(ex), kind, ex) else search(text, kind, setOf(ex), ex)
        } else if (tagMode) searchTag(text, chosen(), kind, null) else search(text, kind, chosen(), null)
    }

    fun chooseKind(k: Kind) { if (kind != k) { closeExpanded(); kind = k; if (q.isNotBlank()) go() } }
    fun open(s: Source) { expanded = s.baseUrl }

    /** Sai da fonte aberta; se houve busca própria dentro dela, devolve a busca geral de antes. */
    fun closeExpanded() {
        val s = snap; snap = null
        if (s != null) {
            stop()
            cursors.clear(); cursors.putAll(s.cursors); taxHits.clear(); taxHits.addAll(s.taxHits)
            results = s.results; label = s.label; searched = s.searched; done = s.done; curQuery = s.query; problems = s.problems
            info = s.info; strict = s.strict; catMatches = s.cats; pages = s.pages
        }
        expanded = null
    }

    private fun stop() { gen++; job?.cancel(); moreJob?.cancel(); busy = false; loadingMore = false }

    fun reset() {
        stop(); snap = null; expanded = null; q = ""; results = emptyList(); searched = emptyList(); done = emptySet(); problems = emptyMap()
        label = ""; info = ""; catMatches = emptyList(); cursors.clear(); taxHits.clear(); curQuery = null
    }

    private fun begin(keep: String?, block: suspend () -> Unit) {
        stop()
        val my = gen
        expanded = keep; if (keep == null) snap = null
        results = emptyList(); searched = emptyList(); done = emptySet(); problems = emptyMap(); info = ""; label = ""; catMatches = emptyList()
        cursors.clear(); taxHits.clear(); taxOpened.clear(); curQuery = null; strict = false; pages = 0
        busy = true
        job = scope.launch { try { block() } finally { if (my == gen) busy = false } }
    }

    private suspend fun <T> io(f: () -> T): T = withContext(Dispatchers.IO) { f() }

    private fun relScore(text: String, h: Hit): Int = if (h.pageUrl in taxHits) 1000 else Rel.hit(text, h, lib.settings.searchAuthor)

    /** Confere se o link da fonte ainda responde (e anota na fonte). */
    private suspend fun alive(s: Source): Boolean {
        val (st, msg) = when (val h = io { Net.check(s.baseUrl, m.cookieFor(s.baseUrl)) }) {
            is Health.Ok -> "OK" to ""
            is Health.Dead -> "DEAD" to h.why
            is Health.Moved -> "MOVED" to "Agora redireciona para ${h.to}"
        }
        m.mutate(sync = false) { l -> l.copy(sources = l.sources.map { if (it.baseUrl == s.baseUrl) it.copy(status = st, note = msg) else it }) }
        if (st != "OK") problems = problems + (s.baseUrl to "⚠ O link pode estar obsoleto. $msg")
        return st == "OK"
    }

    /** Só miniaturas que abrem; se nenhuma abrir (site que bloqueia) e [fallback], mostra tudo mesmo assim. */
    private suspend fun vetted(hits: List<Hit>, base: String, fallback: Boolean): List<Hit> {
        if (hits.isEmpty()) return hits
        val v = io { Thumbs.verify(hits, base) { m.cookieFor(it) } }
        return if (v.isEmpty() && fallback) hits else v
    }
    private suspend fun guard(hits: List<Hit>, base: String) = io { NsfwGuard.analyzeHits(hits, base) }

    /** Categoria/personagem devolvido como se fosse uma obra: vira os itens da categoria. */
    private suspend fun expandTax(s: Source, hits: List<Hit>): List<Hit> {
        val tax = hits.filter { Taxonomy.looksLikeListing(it.pageUrl) }.take(4)
        if (tax.isEmpty()) return hits
        val known = hits.filter { it !in tax }.map { it.pageUrl }.toMutableSet()
        val out = ArrayList<Hit>()
        for (h in hits) {
            if (h !in tax) { out += h; continue }
            val r = try { io { Taxonomy.expand(h.pageUrl, m.cookieFor(h.pageUrl)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (r == null) { out += h; continue }
            taxOpened += h.title
            for (x in r.hits) if (known.add(x.pageUrl)) { taxHits += x.pageUrl; out += x }
            r.next?.let { cursors[s.baseUrl + TAX + h.pageUrl] = it }
        }
        return out
    }

    /** Mesma ordem do celular: barra do próprio site (navegador) para sites em JavaScript, senão os modelos de busca. */
    private fun siteSearch(s: Source, text: String): Pair<PageResult, String?> {
        val ck = m.cookieFor(s.baseUrl)
        fun viaBrowser(): Pair<PageResult, String?>? {
            val (html, url) = Browser.search(s.baseUrl, text, ck) ?: return null
            val d = org.jsoup.Jsoup.parse(html, url)
            val hits = Engines.profile(url)?.let { Engines.cards(it, d) }?.takeIf { it.isNotEmpty() } ?: Net.cards(d)
            if (hits.isEmpty()) return null
            return PageResult(hits, Net.nextPage(d, url)) to (Net.templateFrom(url, text) ?: s.searchTemplate)
        }
        if (s.browserSearch || Engines.profile(s.baseUrl)?.render == true) viaBrowser()?.let { return it }
        val plain = Net.smartSearch(s.searchTemplate, s.baseUrl, text, ck)
        if (s.browserSearch || plain.first.hits.any { Rel.score(text, it.title) > 0 }) return plain
        return viaBrowser() ?: plain
    }

    /** Autor que combina com o digitado: pesquisa o nome dele para trazer as outras obras. */
    private suspend fun authorHits(s: Source, text: String, hits: List<Hit>): List<Hit> {
        val qn = Rel.norm(text).trim()
        val names = hits.mapNotNull { it.author }.filter { Rel.score(text, it) > 0 && Rel.norm(it).trim() != qn }.distinct().take(2)
        val known = hits.map { it.pageUrl }.toMutableSet(); val out = mutableListOf<Hit>()
        for (a in names) try {
            out += io { siteSearch(s, a) }.first.hits.filter { h -> known.add(h.pageUrl) && (Rel.score(a, h.title) > 0 || (h.author?.let { Rel.score(a, it) } ?: 0) > 0) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        return out
    }

    private fun search(text: String, k: Kind, only: Set<String>, keep: String?) = begin(keep) {
        curQuery = text; strict = lib.settings.filterByName; label = "Resultados para \"$text\""
        val pool = pool(k, only)
        searched = pool
        catMatches = pool.flatMap { s -> s.cats.filter { it.name.contains(text, true) }.map { s to it } }
        val raw = HashMap<String, List<Hit>>()
        val summary = mutableListOf<String>()
        fun all() = pool.flatMap { s -> raw[s.baseUrl].orEmpty().map { s to it } }
        fun ranked() = all().filter { relScore(text, it.second) > 0 }.sortedByDescending { relScore(text, it.second) }
        val gate = Semaphore(4)
        coroutineScope { pool.forEach { s -> launch { gate.withPermit {
            try {
                if (alive(s)) {
                    val (p, template) = io { siteSearch(s, text) }
                    val hits0 = expandTax(s, p.hits)
                    val found = if (lib.settings.searchAuthor) hits0 + authorHits(s, text, p.hits) else hits0
                    val good = vetted(guard(found, s.baseUrl), s.baseUrl, true)
                    raw[s.baseUrl] = good; p.next?.let { cursors[s.baseUrl] = it }
                    results = if (strict) ranked() else all()
                    summary += "${s.name}: ${good.size}" + (if (good.size < found.size) " (${found.size - good.size} sem miniatura)" else "")
                    if (good.isEmpty()) ErrorLog.report("busca_vazio", s.baseUrl, null, text, "modelo=${s.searchTemplate}; tipo=${s.kind}")
                    if (template != null && template != s.searchTemplate) {   // o modelo que funcionou fica salvo (e vai para a nuvem)
                        m.markDirtySource(s.baseUrl)
                        m.mutate { l -> l.copy(sources = l.sources.map { if (it.baseUrl == s.baseUrl) it.copy(searchTemplate = template) else it }) }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                problems = problems + (s.baseUrl to "Falha: " + (e.message ?: e.javaClass.simpleName))
                ErrorLog.report("busca_erro", s.baseUrl, null, text, e.javaClass.simpleName + ": " + (e.message ?: ""))
            }
            done = done + s.baseUrl
        } } } }
        info = (if (summary.isEmpty()) "" else "Buscado em " + summary.joinToString(" · ")) +
            (if (taxOpened.isEmpty()) "" else " · Abri a categoria: " + taxOpened.distinct().joinToString(", "))
        val best = ranked()
        if (strict && best.isNotEmpty()) results = best
        else {
            if (strict && all().isNotEmpty()) label += " · nenhum título combinou; mostrando o que o site devolveu"
            strict = false; results = all()
        }
    }

    private fun tagKey(s: String) = Rel.norm(s).replace(Regex("[^a-z0-9]+"), "")

    private suspend fun discover(s: Source): List<SiteCat> {
        val cats = try { io { Net.discoverCategories(s.baseUrl, m.cookieFor(s.baseUrl)) } } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        if (cats.isNotEmpty()) m.mutate(sync = false) { l -> l.copy(sources = l.sources.map { if (it.baseUrl == s.baseUrl) it.copy(cats = cats) else it }) }
        return cats
    }
    fun findCats(s: Source) {
        if (findingCats != null) return
        scope.launch { findingCats = s.baseUrl; try { if (discover(s).isEmpty()) m.toast("Não achei categorias em ${s.name}.") } finally { findingCats = null } }
    }

    /** Pesquisa só por TAG: acha em cada fonte a tag com esse nome e lista o que há nela. */
    private fun searchTag(text: String, only: Set<String>, k: Kind, keep: String?) = begin(keep) {
        label = "🏷 Tag \"$text\""
        val pool = pool(k, only)
        searched = pool
        val nq = tagKey(text)
        val out = mutableListOf<Pair<Source, Hit>>(); val summary = mutableListOf<String>()
        for (s in pool) {
            if (!alive(s)) { done = done + s.baseUrl; continue }
            val cats = s.cats.ifEmpty { discover(s) }
            val known = (lib.items.filter { it.sourceUrl == s.baseUrl }.flatMap { it.tags } + lib.seen.filter { it.sourceUrl == s.baseUrl }.flatMap { it.tags })
                .filter { it.url.isNotBlank() }.map { SiteCat(it.name, it.url) }
            val every = (cats + known).distinctBy { it.url }
            val match = every.filter { tagKey(it.name) == nq }.ifEmpty { every.filter { nq.isNotEmpty() && tagKey(it.name).contains(nq) } }.take(2)
            if (match.isEmpty()) summary += "${s.name}: sem essa tag"
            for (c in match) try {
                val p = io { Net.browse(c.url, m.cookieFor(c.url)) }
                val good = vetted(guard(p.hits, s.baseUrl), s.baseUrl, true)
                val seen = out.filter { it.first.baseUrl == s.baseUrl }.map { it.second.pageUrl }.toSet()
                out += good.filter { it.pageUrl !in seen }.map { s to it }
                p.next?.let { if (s.baseUrl !in cursors) cursors[s.baseUrl] = it }
                summary += "${s.name}: ${good.size} (${c.name})"
            } catch (e: CancellationException) { throw e } catch (e: Exception) { summary += "${s.name}: erro" }
            done = done + s.baseUrl
            results = out.toList()
        }
        info = "Tag em " + summary.joinToString(" · ")
    }

    fun browse(s: Source, c: SiteCat) = begin(null) {
        label = "📂 ${c.name} — ${s.name}"; searched = listOf(s)
        if (alive(s)) try {
            val p = io { Net.browse(c.url, m.cookieFor(c.url)) }
            results = vetted(guard(p.hits, s.baseUrl), s.baseUrl, true).map { s to it }
            p.next?.let { cursors[s.baseUrl] = it }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { problems = mapOf(s.baseUrl to "Falha ao abrir a categoria: ${e.message}") }
        done = setOf(s.baseUrl)
    }

    fun hasMore(base: String) = cursors.keys.any { it.substringBefore(TAX) == base }

    /** Próximas páginas (de uma fonte, ou de todas), até aparecerem resultados novos ou o site não ter mais. */
    fun loadMore(only: String? = null) {
        if (busy || loadingMore || cursors.isEmpty()) return
        if (only != null && !hasMore(only)) return
        loadingMore = true
        val my = gen
        moreJob = scope.launch {
            val text = curQuery; val strictNow = strict; val showAdult = lib.settings.showAdult; val k = kind
            val known = results.map { it.second.pageUrl }.toMutableSet()
            val add = mutableListOf<Pair<Source, Hit>>()
            var fresh = 0; var rounds = 0
            fun mine(key: String) = only == null || key.substringBefore(TAX) == only
            while (fresh < 8 && cursors.keys.any(::mine) && rounds++ < 30 && pages < 300) {
                for ((key, url) in cursors.toMap()) {
                    if (!mine(key)) continue
                    val s = lib.sources.firstOrNull { it.baseUrl == key.substringBefore(TAX) }
                    if (s == null) { cursors.remove(key); continue }
                    try {
                        pages++
                        val p = io { Net.page(url, m.cookieFor(url)) }
                        val inCat = TAX in key
                        val pageHits = if (inCat) p.hits else expandTax(s, p.hits)
                        val news = pageHits.filter { known.add(it.pageUrl) }
                        val good = vetted(guard(news, s.baseUrl), s.baseUrl, false)
                        val keep = good.filter { !strictNow || text == null || inCat || relScore(text, it) > 0 }
                        add += keep.map { s to it }
                        fresh += keep.count { (showAdult || !it.adult) && effKind(s, it) == k }
                        val nx = p.next
                        if (nx != null && nx != url && news.isNotEmpty()) cursors[key] = nx else cursors.remove(key)
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { cursors.remove(key) }
                }
            }
            if (my != gen) return@launch
            results = results + add
            loadingMore = false
            if (cursors.isNotEmpty()) moreTick++
        }
    }
}
