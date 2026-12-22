package app.midiahub

import java.net.URLDecoder
import java.text.Normalizer
import java.util.concurrent.Executors
import org.jsoup.Jsoup

/** Leitor próprio do MangáDash: catálogo e capítulos vêm prontos no HTML; a busca filtra o catálogo inteiro. */
object MangaDash {
    private const val ROOT = "https://mangadash.net"
    private var cache: List<Hit> = emptyList()
    private var at = 0L

    fun handles(url: String) = url.substringAfter("://").substringBefore('/').removePrefix("www.") == "mangadash.net"

    private fun doc(url: String) = Jsoup.connect(url).userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/130 Safari/537.36").timeout(20000).get()
    private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun cards(page: Int): Pair<List<Hit>, Int> {
        val d = doc("$ROOT/mangas?page=$page")
        val hits = d.select("a[href*=/manga/]").mapNotNull { a ->
            val url = a.absUrl("href").substringBefore('?')
            val img = a.selectFirst("img") ?: a.parent()?.selectFirst("img")
            val title = a.attr("title").removePrefix("Ler ").ifBlank { img?.attr("alt").orEmpty().substringAfter("mangá ").substringBefore(" - ") }.trim()
            if (title.isBlank()) null else Hit(title, url, img?.let { it.absUrl("data-src").ifBlank { it.absUrl("src") } }, kind = Kind.COMIC)
        }.distinctBy { it.pageUrl }
        val last = d.select("a[href*=page=]").mapNotNull { it.attr("href").substringAfter("page=").takeWhile(Char::isDigit).toIntOrNull() }.maxOrNull() ?: page
        return hits to last
    }

    @Synchronized private fun catalog(): List<Hit> {
        if (cache.isNotEmpty() && System.currentTimeMillis() - at < 3_600_000) return cache
        val (first, last) = cards(1)
        val pool = Executors.newFixedThreadPool(4)
        val rest = try {
            (2..last).map { n -> pool.submit<List<Hit>?> { try { cards(n).first } catch (e: Exception) { null } } }.map { it.get() }
        } finally { pool.shutdown() }
        val all = (first + rest.filterNotNull().flatten()).distinctBy { it.pageUrl }
        if (rest.none { it == null }) { cache = all; at = System.currentTimeMillis() }
        return all
    }

    fun page(url: String): PageResult {
        val params = url.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val q = listOf("q", "search", "busca", "s", "query").firstNotNullOfOrNull { params[it]?.takeIf(String::isNotBlank) }
        if (q != null) {
            val words = plain(URLDecoder.decode(q, "UTF-8")).split(' ')
            val found = catalog().filter { h -> val t = plain(h.title); words.all { it in t } }
            return PageResult(found.sortedBy { !plain(it.title).startsWith(words.first()) }, null)
        }
        val n = params["page"]?.toIntOrNull() ?: 1
        val (hits, last) = cards(n)
        return PageResult(hits, if (n < last) "$ROOT/mangas?page=${n + 1}" else null)
    }

    fun chapters(url: String): List<Episode> {
        val slug = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        return doc(url).select("a[href*=/capitulo/$slug/]").map { it.absUrl("href") }.distinct().mapNotNull { u ->
            val n = u.substringAfterLast('/').toDoubleOrNull() ?: return@mapNotNull null
            Episode("Capítulo " + u.substringAfterLast('/'), u, n)
        }.sortedBy { it.number }
    }
}
