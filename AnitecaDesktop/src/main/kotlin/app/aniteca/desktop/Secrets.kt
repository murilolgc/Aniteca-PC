package app.aniteca.desktop

import app.midiahub.SecretStore
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Cofre deste computador: login da conta (access/refresh/e-mail/apelido), chave de "esqueci a senha" e logins dos sites.
 * Fica em ~/.aniteca-desktop/secrets.json, legível só pelo seu usuário do computador (no Linux/macOS; no Windows vale a pasta do seu usuário).
 * Mesma interface que o cofre do Android (SecretStore), por isso a Cloud do celular roda aqui sem mudar.
 */
class FileSecrets(private val file: File) : SecretStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val map = LinkedHashMap<String, String>()

    init {
        try { if (file.exists()) map.putAll(json.decodeFromString<Map<String, String>>(file.readText())) } catch (e: Exception) { }
    }

    @Synchronized override fun get(k: String): String? = map[k]

    @Synchronized override fun put(k: String, v: String?) {
        if (v == null) map.remove(k) else map[k] = v
        save()
    }

    /** Apaga tudo cujo nome combina (ex.: os logins dos sites ao sair da conta). */
    @Synchronized fun removeWhere(p: (String) -> Boolean) {
        val ks = map.keys.filter(p)
        if (ks.isEmpty()) return
        ks.forEach { map.remove(it) }
        save()
    }

    private fun save() {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(map.toMap()))
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
            file.setReadable(false, false); file.setReadable(true, true)
            file.setWritable(false, false); file.setWritable(true, true)
        } catch (e: Exception) { }
    }
}
