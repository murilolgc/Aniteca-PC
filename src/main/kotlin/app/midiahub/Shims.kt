package app.midiahub

import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

/**
 * Peças que o núcleo do Android (Net, Cloud, Sync, Models...) espera encontrar e que no PC são mais simples.
 * Os arquivos Models.kt, Sync.kt, Net.kt, Social.kt, Rel.kt e Nsfw.kt são CÓPIAS EXATAS dos do app Android (pasta app/midiahub).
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
}
