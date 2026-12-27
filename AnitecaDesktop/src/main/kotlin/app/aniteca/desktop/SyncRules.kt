package app.aniteca.desktop

import app.midiahub.*

/**
 * Regras extras da sincronização do PC. A troca com a nuvem em si é a MESMA do celular (Cloud.exchange + Library.merge).
 * O celular só junta o que veio da nuvem; ele não percebe que algo foi apagado em outro aparelho, e um aparelho que ainda tem
 * a cópia reenvia e "ressuscita". Aqui o PC evita isso:
 *  1) o que estava na nuvem na última sincronização e sumiu de lá (e que não foi o PC que apagou) é tirado também daqui;
 *  2) fontes e categorias que não foram mexidas no PC passam a seguir o que está na nuvem (ex.: favorita/modelo de busca do celular),
 *     para o PC não reenviar a versão antiga por cima da nova.
 */
object SyncRules {
    fun keys(l: Library): Set<String> =
        l.sources.map { "s|" + it.baseUrl }.toSet() +
        l.items.filter { it.epOf.isEmpty() }.map { "i|" + it.pageUrl }.toSet() +
        l.categories.map { "c|" + it.name }.toSet()

    private fun kindsOf(s: String): List<Kind> =
        s.split(",").mapNotNull { p -> Kind.entries.firstOrNull { it.name == p.trim() } }.map { it.noImage() }.distinct().ifEmpty { listOf(Kind.VIDEO) }

    /** Segurança: se "sumiu" mais que isso de uma vez, algo estranho aconteceu (conta trocada, nuvem vazia por erro...): não apaga nada. */
    private fun tooMany(drop: Int, knownOfType: Int) = drop > maxOf(5, knownOfType * 3 / 10)

    /** Idempotente: pode ser aplicada de novo sobre o resultado. [failed] = tabelas que não deu para baixar (nelas nada é apagado). */
    fun reconcile(l: Library, r: Remote, known: Set<String>, dirtySources: Set<String>, failed: Set<String>): Library {
        var sources = l.sources
        if ("sources" !in failed) {
            val rs = r.sources.associateBy { it.base_url }
            val drop = sources.filter { it.baseUrl !in rs && it.baseUrl !in dirtySources && ("s|" + it.baseUrl) in known && ("sources|" + it.baseUrl) !in l.pendingDeletes }
            val dropSet = if (tooMany(drop.size, known.count { it.startsWith("s|") })) emptySet() else drop.map { it.baseUrl }.toHashSet()
            sources = sources.filter { it.baseUrl !in dropSet }.map { s ->
                val c = rs[s.baseUrl]
                if (c == null || s.baseUrl in dirtySources) s else {
                    val ks = kindsOf(c.kind)
                    s.copy(name = c.name, searchTemplate = c.search_template ?: s.searchTemplate, kind = ks.first(), extraKinds = ks.drop(1),
                        adult = c.adult, browserSearch = c.browser_search, favorite = c.favorite)
                }
            }
        }
        var items = l.items
        if ("items" !in failed) {
            val rs = r.items.map { it.page_url }.toHashSet()
            val drop = items.filter { it.epOf.isEmpty() && it.pageUrl !in rs && ("i|" + it.pageUrl) in known && ("items|" + it.pageUrl) !in l.pendingDeletes }
            if (!tooMany(drop.size, known.count { it.startsWith("i|") })) { val ds = drop.map { it.pageUrl }.toHashSet(); items = items.filter { it.pageUrl !in ds } }
        }
        var cats = l.categories
        if ("categories" !in failed) {
            val rc = r.categories.associateBy { it.name }
            val drop = cats.filter { it.name !in rc && ("c|" + it.name) in known && ("categories|" + it.name) !in l.pendingDeletes }
            val dropSet = if (tooMany(drop.size, known.count { it.startsWith("c|") })) emptySet() else drop.map { it.name }.toHashSet()
            cats = cats.filter { it.name !in dropSet }.map { c -> rc[c.name]?.let { c.copy(nsfw = it.nsfw) } ?: c }
        }
        return l.copy(sources = sources, items = items, categories = cats)
    }
}
