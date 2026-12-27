package app.aniteca.desktop

import app.midiahub.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.awt.Desktop
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** De onde saem as atualizações: o repositório do GitHub onde você publica as Releases do app de PC. Se publicar com outro nome, troque aqui. */
object UpdateConfig { const val REPO = "murilolgc/Aniteca-PC" }

data class UpdateInfo(val version: String, val notes: String, val url: String, val name: String, val size: Long,
    val sha256: String?, val pageUrl: String, val kind: String)   // kind: "msi" (Windows), "deb" (Debian/Ubuntu) ou "tar" (outras distros Linux)

sealed class UpdateCheck {
    data object UpToDate : UpdateCheck()
    data class Found(val info: UpdateInfo) : UpdateCheck()
    data class Failed(val msg: String) : UpdateCheck()
}

class InstallResult(val msg: String, val exitApp: Boolean)

/** Atualização pelo GitHub Releases: olha a última Release, baixa o instalador certo para este sistema e o abre. */
object Updater {
    private val os = System.getProperty("os.name", "").lowercase()
    private val isWindows = os.contains("win")

    private fun parts(v: String): List<Int> = v.removePrefix("v").split(".", "-", "+").map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(a: String, b: String): Boolean {
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun debBased(): Boolean = try {
        Regex("(?m)^(id|id_like)=.*(debian|ubuntu)").containsMatchIn(File("/etc/os-release").readText().lowercase())
    } catch (e: Exception) { false }

    private fun pick(assets: List<JSONObject>): Pair<JSONObject, String>? {
        fun find(suffix: String) = assets.firstOrNull { it.optString("name").endsWith(suffix, true) }
        return when {
            isWindows -> find(".msi")?.let { it to "msi" }
            os.contains("mac") -> null
            debBased() -> find(".deb")?.let { it to "deb" } ?: find("linux.tar.gz")?.let { it to "tar" }
            else -> find("linux.tar.gz")?.let { it to "tar" }
        }
    }

    suspend fun check(current: String): UpdateCheck = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("https://api.github.com/repos/${UpdateConfig.REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json").header("User-Agent", "Aniteca-PC").build()
            Net.http.newCall(req).execute().use { r ->
                if (r.code == 404) return@use UpdateCheck.Failed("Ainda não há nenhuma versão publicada em ${UpdateConfig.REPO} (Releases).")
                if (!r.isSuccessful) return@use UpdateCheck.Failed("O GitHub respondeu ${r.code}. Tente de novo mais tarde.")
                val o = JSONObject(r.body?.string() ?: return@use UpdateCheck.Failed("Resposta vazia do GitHub."))
                val ver = o.optString("tag_name").removePrefix("v")
                if (ver.isBlank() || !isNewer(ver, current)) return@use UpdateCheck.UpToDate
                val arr = o.optJSONArray("assets") ?: return@use UpdateCheck.Failed("A versão $ver não tem arquivos anexados.")
                val assets = (0 until arr.length()).map { arr.getJSONObject(it) }
                val (a, kind) = pick(assets) ?: return@use UpdateCheck.Failed("A versão $ver não tem arquivo para este sistema.")
                val url = a.optString("browser_download_url")
                if (!url.startsWith("https://")) return@use UpdateCheck.Failed("Link de download inválido na versão $ver.")
                val digest = a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                UpdateCheck.Found(UpdateInfo(ver, o.optString("body"), url, a.optString("name"), a.optLong("size"), digest, o.optString("html_url"), kind))
            }
        } catch (e: Exception) { UpdateCheck.Failed("Sem conexão com o GitHub.") }
    }

    /** Baixa para ~/.aniteca-desktop/updates (apaga o que sobrou de atualizações antigas) e confere tamanho e checksum quando o GitHub informa. */
    suspend fun download(info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(Store.dir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, info.name); val part = File(dir, info.name + ".part")
        val client = Net.http.newBuilder().readTimeout(60, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url(info.url).header("User-Agent", "Aniteca-PC").build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            val body = r.body ?: error("resposta vazia")
            val total = if (body.contentLength() > 0) body.contentLength() else info.size
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            body.byteStream().use { ins ->
                part.outputStream().use { outs ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        ensureActive()
                        outs.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (info.size > 0 && done != info.size) { part.delete(); error("download incompleto") }
            info.sha256?.let { exp ->
                val got = md.digest().joinToString("") { "%02x".format(it) }
                if (!got.equals(exp, true)) { part.delete(); error("o arquivo não confere com o checksum do GitHub") }
            }
        }
        if (!part.renameTo(out)) { part.copyTo(out, true); part.delete() }
        out
    }

    private fun openFile(f: File): Boolean = try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) { Desktop.getDesktop().open(f); true }
        else { ProcessBuilder("xdg-open", f.absolutePath).start(); true }
    } catch (e: Exception) { try { ProcessBuilder("xdg-open", f.absolutePath).start(); true } catch (e2: Exception) { false } }

    /** Abre o instalador. No Windows o app fecha para o instalador poder trocar os arquivos (o .msi atualiza por cima). */
    fun install(f: File, kind: String): InstallResult = when (kind) {
        "msi" -> try {
            ProcessBuilder("msiexec", "/i", f.absolutePath).start()
            InstallResult("Instalador aberto. O Aniteca vai fechar; ao terminar, abra de novo pelo menu Iniciar.", true)
        } catch (e: Exception) { InstallResult("Não consegui abrir o instalador. Ele está em ${f.absolutePath}", false) }
        "deb" ->
            if (openFile(f)) InstallResult("Abri o pacote no instalador do sistema. Instale e depois reabra o Aniteca.", false)
            else InstallResult("Baixei em ${f.absolutePath}. Instale com: sudo apt install \"${f.absolutePath}\"", false)
        else -> {
            openFile(f.parentFile)
            InstallResult("Baixei ${f.name} em ${f.parentFile.absolutePath}. Extraia, feche este app e abra Aniteca/bin/Aniteca (pode apagar a pasta antiga).", false)
        }
    }
}
