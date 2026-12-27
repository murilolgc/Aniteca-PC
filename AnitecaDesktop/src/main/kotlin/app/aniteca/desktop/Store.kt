package app.aniteca.desktop

import app.midiahub.Library
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Login da versão 1.0 (só de leitura). Na primeira abertura da 1.1 ele é passado para o cofre novo e o arquivo antigo some. */
@Serializable data class Session(val access: String, val refresh: String, val email: String)

/** Escolhas só deste computador (não vão para a nuvem). */
@Serializable data class Prefs(val showAdult: Boolean = false, val dark: Boolean = true)

/**
 * Lembrete da última sincronização que deu certo: [known] = o que já estava na nuvem (fontes "s|", itens "i|", categorias "c|"),
 * para saber quando algo sumiu da nuvem porque foi apagado em outro aparelho; [dirtySources] = fontes mexidas aqui e ainda não enviadas.
 */
@Serializable data class SyncState(val known: List<String> = emptyList(), val dirtySources: List<String> = emptyList())

/** Pasta do app no computador: ~/.aniteca-desktop (cofre do login, biblioteca, capas já baixadas e escolhas). */
object Store {
    val dir: File = File(System.getProperty("user.home"), ".aniteca-desktop").apply { mkdirs() }
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun file(name: String) = File(dir, name)

    private inline fun <reified T> read(name: String): T? = try {
        file(name).takeIf { it.exists() }?.readText()?.let { json.decodeFromString<T>(it) }
    } catch (e: Exception) { null }

    private inline fun <reified T> write(name: String, value: T) {
        try {
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(json.encodeToString(value))
            tmp.copyTo(file(name), overwrite = true)
            tmp.delete()
        } catch (e: Exception) { }
    }

    fun loadLegacySession(): Session? = read("session.json")
    fun deleteLegacy() { file("session.json").delete(); file("library.json").delete() }

    /** A biblioteca no MESMO formato do app do celular (library.json de lá). Nome novo para não misturar com a cópia só-leitura da 1.0. */
    fun loadLibrary(): Library? = read("library2.json")
    fun saveLibrary(l: Library) = write("library2.json", l)

    fun loadSyncState(): SyncState = read("syncstate.json") ?: SyncState()
    fun saveSyncState(s: SyncState) = write("syncstate.json", s)

    fun loadPrefs(): Prefs = read("prefs.json") ?: Prefs()
    fun savePrefs(p: Prefs) = write("prefs.json", p)

    /** Sair da conta: apaga a biblioteca e o lembrete de sincronização deste computador (as capas guardadas e as escolhas ficam). */
    fun clearAccount() {
        file("library2.json").delete(); file("syncstate.json").delete(); deleteLegacy()
    }
}
