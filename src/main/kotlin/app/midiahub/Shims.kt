package app.midiahub

import java.io.ByteArrayInputStream
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * Peças que o núcleo do Android (Net, Cloud, Sync, Models...) espera encontrar e que no PC são mais simples.
 * Os arquivos Models.kt, Sync.kt, Net.kt, SiteCatalog.kt, Engines.kt, Content.kt, ErrorLog.kt, Social.kt, Rel.kt e Nsfw.kt são CÓPIAS EXATAS dos do app Android (pasta app/midiahub).
 * Diferenças só em: Cloud.kt (um gancho a mais em exchange), AdBlock.kt (sem WebView) e Guard.kt (só texto).
 */
object Config {
    const val SUPABASE_URL = "https://wyztmxuhccjoekdijezy.supabase.co"
    const val ANON_KEY = "sb_publishable_OXHY6A5UYrpEU_47Ibq_qQ_AePwHrHD"   // chave publishable: pode ficar no app
}

/** Confere se uma miniatura abre (a versão do Android usa BitmapFactory; aqui, ImageIO, e o tipo do arquivo quando o formato é webp/avif). */
object Thumbs {
    private val ok = ConcurrentHashMap<String, Boolean>()

    fun loads(url: String, referer: String): Boolean {
        if (url.startsWith("data:image")) return url.length > 400
        if (!url.startsWith("http")) return false
        ok[url]?.let { return it }
        val v = try {
            Net.http.newCall(Net.req(url, "", referer)).execute().use { r ->
                if (!r.isSuccessful) return@use false
                val ct = r.header("Content-Type")?.lowercase() ?: ""
                if (ct.startsWith("text/") || ct.contains("html") || ct.contains("svg") || ct.contains("json")) return@use false
                if ((r.body?.contentLength() ?: 0L) > 6_000_000L) return@use ct.startsWith("image/")
                val bytes = r.body?.bytes() ?: return@use false
                if (bytes.size < 300) return@use false
                val img = try { ImageIO.read(ByteArrayInputStream(bytes)) } catch (e: Exception) { null }
                if (img != null) img.width > 8 && img.height > 8
                else ct.startsWith("image/") && bytes.size > 2000
            }
        } catch (e: Exception) { false }
        ok[url] = v
        return v
    }

    /** Um endereço de miniatura que abre para este resultado, ou null. */
    fun best(h: Hit, referer: String, cookie: String): String? {
        for (c in (listOfNotNull(h.thumb) + h.alts).distinct()) if (loads(c, referer)) return c
        return try {
            val d = Net.html(h.pageUrl, cookie)
            val og = d.selectFirst("meta[property=og:image], meta[property=og:image:secure_url], meta[name=twitter:image]")?.absUrl("content")
            if (!og.isNullOrBlank() && loads(og, h.pageUrl)) og else null
        } catch (e: Exception) { null }
    }

    /** Confere todos os resultados ao mesmo tempo e devolve só os que têm miniatura que abre (já trocando pelo endereço que funcionou). */
    fun verify(hits: List<Hit>, referer: String, cookieOf: (String) -> String): List<Hit> {
        if (hits.isEmpty()) return hits
        val ex = Executors.newFixedThreadPool(8)
        try {
            val tasks = hits.map { h -> Callable<Hit?> { best(h, referer, cookieOf(h.pageUrl))?.let { h.copy(thumb = it) } } }
            val futs = ex.invokeAll(tasks, 20, TimeUnit.SECONDS)
            return hits.indices.mapNotNull { i -> try { futs[i].get() } catch (e: Exception) { null } }
        } finally { ex.shutdownNow() }
    }
}
