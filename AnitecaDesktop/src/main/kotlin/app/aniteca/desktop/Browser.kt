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
import app.midiahub.Engines
import app.midiahub.Net
import app.midiahub.WebJs
import kotlinx.serialization.json.*

/** Motor de leitura: controla o Edge/Chrome do PC, sem janela, pelo protocolo DevTools. */
object Browser {
    class Page(val html: String, val requests: List<String>)

    private fun exe(): String? = listOf("ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA").mapNotNull { System.getenv(it) }
        .flatMap { listOf("$it/Microsoft/Edge/Application/msedge.exe", "$it/Google/Chrome/Application/chrome.exe") }
        .plus(listOf("/usr/bin/chromium", "/usr/bin/google-chrome", "/usr/bin/microsoft-edge")).firstOrNull { File(it).exists() }

    /** Conversa com uma aba do navegador: comandos do DevTools com resposta, e os endereços que a página pediu. */
    private class Tab(client: HttpClient, wsUrl: String) {
        val requests: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val waiting = ConcurrentHashMap<Int, java.util.concurrent.CompletableFuture<JsonObject>>()
        private var seq = 0
        private val ws: WebSocket = client.newWebSocketBuilder().buildAsync(URI(wsUrl), object : WebSocket.Listener {
            private val buf = StringBuilder()
            override fun onText(w: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                buf.append(data)
                if (last) {
                    try {
                        val j = Json.parseToJsonElement(buf.toString()).jsonObject
                        j["params"]?.jsonObject?.get("request")?.jsonObject?.get("url")?.jsonPrimitive?.content?.let { requests.add(it) }
                        j["id"]?.jsonPrimitive?.intOrNull?.let { waiting.remove(it)?.complete(j) }
                    } catch (e: Exception) { }
                    buf.clear()
                }
                w.request(1); return null
            }
        }).get(10, TimeUnit.SECONDS)

        fun cmd(method: String, params: JsonObject = JsonObject(emptyMap())): JsonObject {
            val id = ++seq
            val answer = java.util.concurrent.CompletableFuture<JsonObject>()
            waiting[id] = answer
            ws.sendText(buildJsonObject { put("id", id); put("method", method); put("params", params) }.toString(), true).get(5, TimeUnit.SECONDS)
            return answer.get(10, TimeUnit.SECONDS)
        }
        /** Roda JavaScript na página; "" se a página estiver trocando de endereço naquele instante. */
        fun eval(js: String): String = try {
            cmd("Runtime.evaluate", buildJsonObject { put("expression", js); put("returnByValue", true) })["result"]
                ?.jsonObject?.get("result")?.jsonObject?.get("value")?.jsonPrimitive?.content.orEmpty()
        } catch (e: Exception) { "" }
        fun html() = eval("document.documentElement.outerHTML")
        fun navigate(url: String) { cmd("Page.navigate", buildJsonObject { put("url", url) }) }
        fun waitLoad(max: Long = 20000) {
            val t0 = System.currentTimeMillis()
            Thread.sleep(500)
            while (System.currentTimeMillis() - t0 < max && (eval("location.href+' '+document.readyState").let { it.startsWith("about:") || !it.endsWith("complete") })) Thread.sleep(300)
        }
        /** Identifica o navegador como comum e entrega o login do site, só para o endereço dele. */
        fun prepare(url: String, cookie: String) {
            cmd("Network.setUserAgentOverride", buildJsonObject { put("userAgent", Net.UA) })
            cookie.split(";").map { it.trim() }.filter { '=' in it }.forEach { c ->
                cmd("Network.setCookie", buildJsonObject { put("name", c.substringBefore('=')); put("value", c.substringAfter('=')); put("url", url) })
            }
        }
    }

    /** Uma página por vez, para não abrir vários navegadores juntos. */
    @Synchronized private fun <T> session(url: String, frames: Boolean, work: (Tab) -> T): T? {
        val bin = exe() ?: return null
        if (!url.startsWith("http")) return null
        val dir = java.nio.file.Files.createTempDirectory("aniteca-web").toFile()
        val args = mutableListOf(bin, "--headless=new", "--mute-audio", "--no-first-run", "--remote-debugging-port=0", "--window-size=1366,900",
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
            val tab = Tab(client, target.jsonObject["webSocketDebuggerUrl"]!!.jsonPrimitive.content)
            tab.cmd("Network.enable")
            work(tab)
        } catch (e: Exception) { null } finally {
            proc?.let { p -> p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly().waitFor(5, TimeUnit.SECONDS) }
            dir.deleteRecursively()
        }
    }

    /** Página e tudo que ela pediu à rede (usado para achar o vídeo). */
    fun load(url: String, frames: Boolean = false): Page? = session(url, frames) { t ->
        t.navigate(url)
        Thread.sleep(9000)
        Page(t.html(), t.requests.toList())
    }

    /** Como o navegador invisível do celular: rola, abre "Ver mais" e espera o conteúdo parar de mudar. Devolve (html, endereço final). */
    fun render(url: String, cookie: String): Pair<String, String>? = session(url, false) { t ->
        t.prepare(url, cookie); t.navigate(url); t.waitLoad()
        var lastKey = ""; var stable = 0; var limit = 30000L; var extended = false
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < limit) {
            t.eval("window.scrollTo(0, document.body.scrollHeight)")
            if (Net.adultOk) t.eval(WebJs.AGE_GATE)
            t.eval(WebJs.CLICK_MORE); Thread.sleep(1200)
            val key = t.eval("document.querySelectorAll('img').length+'~~'+document.querySelectorAll('a').length+'~~'+(document.body?document.body.innerText.length:0)+'~~'+(/verifica[cç][aã]o de seguran[cç]a|checking your browser|just a moment|carregando\\s*\\(?\\d+%/i.test((document.body?document.body.innerText:'').slice(0,600))?1:0)")
            val waiting = key.endsWith("~~1")
            if (waiting && !extended) { extended = true; limit += 16000L }
            if (key == lastKey && !waiting) stable++ else { stable = 0; lastKey = key }
            if (stable >= 2) break
        }
        val html = t.html()
        if (html.isBlank()) null else html to t.eval("location.href").ifBlank { url }
    }

    /** Digita a pesquisa na barra do próprio site e devolve (html, endereço) da página de resultados. */
    fun search(base: String, q: String, cookie: String): Pair<String, String>? = session(base, false) { t ->
        t.prepare(base, cookie)
        t.navigate(Engines.profile(base)?.entry?.let { base.trimEnd('/') + it } ?: base)
        t.waitLoad(); Thread.sleep(900)
        val start = t.eval("location.href")
        val res = t.eval(WebJs.FILL + "(" + JsonPrimitive(q).toString() + ")")
        if (res.isEmpty() || "NOINPUT" in res) return@session null
        var lastKey = ""; var stable = 0
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 15000) {
            Thread.sleep(600)
            val p = t.eval("location.href+'~~'+document.readyState+'~~'+document.querySelectorAll('a img').length+'~~'+(document.body?document.body.innerText.length:0)").split("~~")
            if (p.size < 4) continue
            if (p[1] == "complete" && (p[0] != start || System.currentTimeMillis() - t0 > 4000)) {
                val key = p[2] + "~" + p[3]
                if (key == lastKey) stable++ else { stable = 0; lastKey = key }
                if (stable >= 2) break
            }
        }
        val html = t.html()
        if (html.isBlank()) null else html to t.eval("location.href").ifBlank { base }
    }
}
