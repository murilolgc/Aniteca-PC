package app.aniteca.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Capas: muitos sites só entregam a imagem se o pedido disser de qual página ele veio (Referer), então o app manda o endereço
 * do site da fonte (e, se recusar, o da própria página). O que já foi baixado fica em ~/.aniteca-desktop/covers.
 */
object Images {
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12))
        .followRedirects(HttpClient.Redirect.NORMAL).build()
    private val dir = File(Store.dir, "covers").apply { mkdirs() }
    private val mem = object : LinkedHashMap<String, ImageBitmap>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 400
    }
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val gate = Semaphore(6)
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36"

    fun peek(url: String): ImageBitmap? = synchronized(mem) { mem[url] }

    private fun key(u: String) = MessageDigest.getInstance("SHA-1").digest(u.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun download(url: String, referers: List<String>): ByteArray? {
        if (url.startsWith("data:image")) {
            return try { Base64.getDecoder().decode(url.substringAfter("base64,").trim()) } catch (e: Exception) { null }
        }
        if (!url.startsWith("http")) return null
        for (ref in referers.ifEmpty { listOf("") }) {
            try {
                val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25))
                    .header("User-Agent", UA).header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8")
                if (ref.isNotBlank()) b.header("Referer", ref)
                val r = http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
                val ct = r.headers().firstValue("content-type").orElse("").lowercase()
                if (r.statusCode() in 200..299 && !ct.startsWith("text/") && !ct.contains("html") && !ct.contains("json") && r.body().size in 300..12_000_000)
                    return r.body()
            } catch (e: java.io.IOException) { } catch (e: IllegalArgumentException) { return null }
        }
        return null
    }

    suspend fun load(url: String, vararg referers: String): ImageBitmap? {
        peek(url)?.let { return it }
        failedAt[url]?.let { if (System.currentTimeMillis() - it < 10 * 60_000L) return null }   // falhou há pouco: não insiste a cada rolagem
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                peek(url)?.let { return@withContext it }
                val f = File(dir, key(url))
                val bytes = if (f.exists() && f.length() > 100) f.readBytes()
                    else download(url, referers.toList())?.also { try { f.writeBytes(it) } catch (e: Exception) { } }
                val bmp = bytes?.let { try { Image.makeFromEncoded(it).toComposeImageBitmap() } catch (e: Throwable) { null } }
                if (bmp != null) { synchronized(mem) { mem[url] = bmp }; failedAt.remove(url) }
                else { failedAt[url] = System.currentTimeMillis(); if (f.exists()) f.delete() }
                bmp
            }
        }
    }
}
