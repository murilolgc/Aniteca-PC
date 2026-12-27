package app.aniteca.desktop

import app.midiahub.Net

/** Players montados por JavaScript: abre a página no Edge/Chrome invisível e lê, no registro de rede, o endereço do vídeo. */
object Sniffer {
    private val needs = listOf("animesdigital.org")

    fun videos(page: String, cookie: String): List<String> {
        val plain = Net.resolveVideos(page, cookie)
        if (plain.isNotEmpty() && needs.none { it in page }) return plain
        return (sniff(page) + plain).distinct()
    }
    fun first(page: String, cookie: String): String? = videos(page, cookie).firstOrNull()

    private val media = Regex("\\.(m3u8|mp4)(\\?|$)")
    private fun sniff(page: String): List<String> =
        Browser.load(page, frames = true)?.requests.orEmpty().filter { media.containsMatchIn(it) && "bg.mp4" !in it }.sortedByDescending { ".m3u8" in it }
}
