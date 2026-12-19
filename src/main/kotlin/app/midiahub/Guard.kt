package app.midiahub

/**
 * Mini IA de conteúdo +18 (versão do PC): só o texto (título, tags, endereço), igual ao celular.
 * A parte que olha a cor da miniatura usa Bitmap do Android e não existe aqui.
 */
object NsfwGuard {
    @Volatile var strict = false   // rigor alto

    private val strong = Regex("porn|hentai|xxx|nsfw|explicit|\\bnude|naked|uncensored|\\bsex\\b|\\bsexo\\b|erotic|hardcore|bdsm|fetish|milf|blowjob|creampie|orgy|\\br-?18\\b|18\\s?\\+|\\+\\s?18|\\bnuas?\\b|pelad[ao]s?|putaria|safada|transand|\\badult[oa]s?\\b|ahegao|futanari|incest")
    private val medium = Regex("ecchi|lewd|\\bmature\\b|\\bsexy\\b|boob|tits|panties|lingerie|bikini|oppai|harem|topless|cleavage|seductive|sensual|gostosa|calcinha|biquini|peitos|bunda|\\bass\\b|nipple")

    /** Nota do texto (títulos, tags, endereços, descrições): palavras fortes pesam 1, suaves 0,3. */
    fun textScore(vararg texts: String): Double {
        val t = Rel.norm(texts.joinToString(" "))
        val a = strong.findAll(t).map { it.value }.distinct().count()
        val b = medium.findAll(t).map { it.value }.distinct().count()
        return minOf(1.0, a * 1.0 + b * 0.3)
    }
    /** Junta a nota do texto (t) e a da imagem (v) em "é +18 ou não". */
    fun isAdult(t: Double, v: Double): Boolean =
        if (strict) (t >= 0.25 || v >= 0.6 || (t >= 0.1 && v >= 0.35)) else (t >= 0.5 || (t >= 0.25 && v >= 0.4) || v >= 0.95)
    /** Marca os resultados que parecem +18 pelo texto. */
    fun analyzeHits(hits: List<Hit>, referer: String): List<Hit> =
        hits.map { h -> if (h.adult || isAdult(textScore(h.title, h.pageUrl), 0.0)) h.copy(adult = true) else h }
}
