package app.aniteca.desktop

import app.midiahub.Net
import java.io.File
import java.util.concurrent.TimeUnit

/** Players montados por JavaScript: abre a página no Edge/Chrome invisível e lê, no registro de rede, o endereço do vídeo. */
object Sniffer {
    private val needs = listOf("animesdigital.org")

    fun videos(page: String, cookie: String): List<String> {
        val plain = Net.resolveVideos(page, cookie)
        if (plain.isNotEmpty() && needs.none { it in page }) return plain
        return (sniff(page) + plain).distinct()
    }
    fun first(page: String, cookie: String): String? = videos(page, cookie).firstOrNull()

    private fun browser(): String? = listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA")
        .mapNotNull { System.getenv(it) }
        .flatMap { listOf("$it/Microsoft/Edge/Application/msedge.exe", "$it/Google/Chrome/Application/chrome.exe") }
        .plus(listOf("/usr/bin/chromium", "/usr/bin/google-chrome"))
        .firstOrNull { File(it).exists() }

    private fun sniff(page: String): List<String> {
        val exe = browser() ?: return emptyList()
        val dir = java.nio.file.Files.createTempDirectory("aniteca-sniff").toFile()
        val log = File(dir, "net.json")
        return try {
            val p = ProcessBuilder(exe, "--headless=new", "--mute-audio", "--autoplay-policy=no-user-gesture-required",
                "--user-data-dir=${File(dir, "p").path}", "--log-net-log=${log.path}", "--virtual-time-budget=15000", "--dump-dom", page)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            if (!p.waitFor(40, TimeUnit.SECONDS)) p.destroyForcibly().waitFor(5, TimeUnit.SECONDS)
            val found = if (log.exists()) Regex("\"url\":\"(https?://[^\"]+?\\.(?:m3u8|mp4)(?:\\?[^\"]*)?)\"").findAll(log.readText()).map { it.groupValues[1] }.distinct().toList() else emptyList()
            found.filter { "bg.mp4" !in it }.sortedByDescending { ".m3u8" in it }
        } catch (e: Exception) { emptyList() } finally { dir.deleteRecursively() }
    }
}
