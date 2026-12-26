package app.midiahub

/** Completar o nome enquanto digita: acha um título que começa com o que foi escrito (ignora maiúsculas e acentos). */
object Suggest {
    private fun fold(s: String): String = buildString(s.length) {
        for (c in s) append(java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD)[0].lowercaseChar())
    }
    /** Título completo que continua o texto digitado, ou null. A ordem de [pool] é a prioridade (histórico primeiro). */
    fun complete(typed: String, pool: List<String>): String? {
        if (typed.trim().length < 2) return null
        val f = fold(typed)
        for (t in pool) { val title = t.trim(); if (title.length > typed.length && fold(title).startsWith(f)) return title }
        return null
    }
}
