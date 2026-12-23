package app.aniteca.desktop

import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*

/** Motor de leitura: controla o Edge/Chrome do PC, sem janela, pelo protocolo DevTools. */
object Browser {
    class Page(val html: String, val requests: List<String>)

    private fun exe(): String? = listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA").mapNotNull { System.getenv(it) }
        .flatMap { listOf("$it/Microsoft/Edge/Application/msedge.exe", "$it/Google/Chrome/Application/chrome.exe") }
        .plus(listOf("/usr/bin/chromium", "/usr/bin/google-chrome", "/usr/bin/microsoft-edge")).firstOrNull { File(it).exists() }

    /** Uma página por vez, para não abrir vários navegadores juntos. */
    @Synchronized fun load(url: String, frames: Boolean = false): Page? {
        val bin = exe() ?: return null
        if (!url.startsWith("http")) return null
        val dir = java.nio.file.Files.createTempDirectory("aniteca-web").toFile()
        val args = mutableListOf(bin, "--headless=new", "--mute-audio", "--no-first-run", "--remote-debugging-port=0",
            "--autoplay-policy=no-user-gesture-required", "--user-data-dir=${dir.path}")
        if (frames) args += listOf("--disable-features=IsolateOrigins,site-per-process", "--disable-site-isolation-trials")   // ver o vídeo dentro de quadros
        args += "about:blank"
        var proc: Process? = null
        return try {
            proc = ProcessBuilder(args).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val portFile = File(dir, "DevToolsActivePort")
            var port: String? = null
            for (i in 0..100) { port = if (portFile.exists()) portFile.readLines().firstOrNull() else null; if (port != null) break; Thread.sleep(100) }
            val client = HttpClient.newHttpClient()
            val list = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:${port!!}/json/list")).build(), HttpResponse.BodyHandlers.ofString()).body()
            val target = Json.parseToJsonElement(list).jsonArray.first { it.jsonObject["type"]?.jsonPrimitive?.content == "page" }
            val seen = ConcurrentHashMap.newKeySet<String>()
            val answer = java.util.concurrent.CompletableFuture<String>()
            val ws = client.newWebSocketBuilder().buildAsync(URI(target.jsonObject["webSocketDebuggerUrl"]!!.jsonPrimitive.content), object : WebSocket.Listener {
                private val buf = StringBuilder()
                override fun onText(w: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                    buf.append(data)
                    if (last) {
                        try {
                            val j = Json.parseToJsonElement(buf.toString()).jsonObject
                            j["params"]?.jsonObject?.get("request")?.jsonObject?.get("url")?.jsonPrimitive?.content?.let { seen.add(it) }
                            if (j["id"]?.jsonPrimitive?.intOrNull == 3) answer.complete(j["result"]!!.jsonObject["result"]!!.jsonObject["value"]!!.jsonPrimitive.content)
                        } catch (e: Exception) { }
                        buf.clear()
                    }
                    w.request(1); return null
                }
            }).get(10, TimeUnit.SECONDS)
            fun cmd(id: Int, method: String, params: JsonObject) {
                ws.sendText(buildJsonObject { put("id", id); put("method", method); put("params", params) }.toString(), true).get(5, TimeUnit.SECONDS)
            }
            cmd(1, "Network.enable", buildJsonObject { })
            cmd(2, "Page.navigate", buildJsonObject { put("url", url) })
            Thread.sleep(9000)
            cmd(3, "Runtime.evaluate", buildJsonObject { put("expression", "document.documentElement.outerHTML"); put("returnByValue", true) })
            Page(answer.get(10, TimeUnit.SECONDS), seen.toList())
        } catch (e: Exception) { null } finally {
            proc?.let { p -> p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly().waitFor(5, TimeUnit.SECONDS) }
            dir.deleteRecursively()
        }
    }
}
