package app.aniteca.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.midiahub.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Amizades: as mesmas funções do banco (RPC) e os mesmos formatos do app do celular.

@Serializable data class FriendUser(@SerialName("user_id") val id: String, val nick: String,
    @SerialName("avatar_emoji") val emoji: String = "", @SerialName("avatar_color") val color: Long = 0L)
@Serializable data class FriendReq(val id: String, val direction: String, @SerialName("other_id") val otherId: String, val nick: String,
    @SerialName("avatar_emoji") val emoji: String = "", @SerialName("avatar_color") val color: Long = 0L, val status: String,
    @SerialName("notified_to") val notifiedTo: Boolean = false, @SerialName("notified_from") val notifiedFrom: Boolean = false, val seen: Boolean = false)
@Serializable data class FriendFav(val title: String, @SerialName("page_url") val pageUrl: String, val thumb: String? = null, val kind: String = "VIDEO",
    val adult: Boolean = false, @SerialName("source_base_url") val sourceBase: String = "", val author: String? = null)
@Serializable data class FriendAct(@SerialName("friend_id") val friendId: String, val nick: String,
    @SerialName("avatar_emoji") val emoji: String = "", @SerialName("avatar_color") val color: Long = 0L,
    val title: String, @SerialName("page_url") val pageUrl: String, val thumb: String? = null, val kind: String = "VIDEO",
    val adult: Boolean = false, @SerialName("source_base_url") val sourceBase: String = "", val label: String = "", @SerialName("updated_ms") val updatedMs: Long = 0L)

private fun kindOfName(k: String) = if (k.equals("COMIC", true)) Kind.COMIC else Kind.VIDEO
fun friendItem(title: String, pageUrl: String, thumb: String?, kind: String, adult: Boolean, sourceBase: String, author: String?) =
    Item(pageUrl, sourceBase, title, thumb, kindOfName(kind), adult, author = author ?: "")

class FriendsState(private val cloud: Cloud, private val scope: CoroutineScope) {
    var requests by mutableStateOf<List<FriendReq>>(emptyList())
    var friends by mutableStateOf<List<FriendUser>>(emptyList())
    var activity by mutableStateOf<List<FriendAct>>(emptyList())
    var results by mutableStateOf<List<FriendUser>>(emptyList())
    var searched by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var msg by mutableStateOf("")
    var view by mutableStateOf<FriendUser?>(null)
    var viewFavs by mutableStateOf<List<FriendFav>?>(null)
    var viewAct by mutableStateOf<List<FriendAct>>(emptyList())
    private val json = Json { ignoreUnknownKeys = true }

    private suspend inline fun <reified T> list(name: String, args: String = "{}"): List<T>? {
        val r = cloud.rpc(name, args)
        if (r.first !in 200..299) return null
        return try { json.decodeFromString<List<T>>(r.second) } catch (e: Exception) { null }
    }

    fun clear() { requests = emptyList(); friends = emptyList(); activity = emptyList(); results = emptyList(); searched = false; msg = ""; view = null; viewFavs = null; viewAct = emptyList() }

    /** Atualiza pedidos, amizades e o que os amigos estão vendo/lendo. */
    suspend fun refresh() {
        list<FriendReq>("friend_requests_list")?.let { requests = it }
        list<FriendUser>("friends_list")?.let { friends = it }
        list<FriendAct>("friend_activity")?.let { activity = it }
    }

    fun search(q: String) = scope.launch {
        busy = true; msg = ""
        val l = list<FriendUser>("friends_search", buildJsonObject { put("q", q.trim()) }.toString())
        results = l.orEmpty(); searched = true
        if (l == null) msg = "Não consegui buscar. Confira a internet e se o supabase_completo.sql mais novo foi rodado no Supabase."
        busy = false
    }

    fun send(u: FriendUser) = scope.launch {
        busy = true
        val r = cloud.rpc("friend_request_send", buildJsonObject { put("target", u.id) }.toString())
        msg = if (r.first !in 200..299) "Não consegui enviar o pedido. Confira a internet e o supabase_completo.sql no Supabase."
        else when (r.second.trim().trim('"')) {
            "sent" -> "Solicitação enviada para ${u.nick}."
            "accepted" -> "${u.nick} já tinha pedido a sua amizade: agora vocês são amigos!"
            "pending" -> "Você já enviou um pedido para ${u.nick}."
            "friends" -> "Vocês já são amigos."
            "self" -> "Você não pode adicionar a si mesmo."
            "nonick" -> "Escolha seu apelido (aba Ajustes) para a outra pessoa te ver e receber o pedido."
            else -> "Não encontrei essa pessoa."
        }
        refresh(); busy = false
    }

    fun respond(q: FriendReq, accept: Boolean) = scope.launch {
        busy = true
        cloud.rpc("friend_request_respond", buildJsonObject { put("req", q.id); put("accept", accept) }.toString())
        requests = requests.filter { it.id != q.id }
        msg = if (accept) "Agora você e ${q.nick} são amigos." else "Pedido de ${q.nick} recusado."
        refresh(); busy = false
    }

    /** Quem enviou já viu a resposta (aceita ou recusada): a solicitação some da lista. */
    fun ack(q: FriendReq) = scope.launch {
        cloud.rpc("friend_request_mark", buildJsonObject { put("req", q.id); put("what", "seen") }.toString())
        requests = requests.filter { it.id != q.id }
    }

    fun remove(u: FriendUser) = scope.launch {
        cloud.rpc("friend_remove", buildJsonObject { put("friend", u.id) }.toString())
        friends = friends.filter { it.id != u.id }; activity = activity.filter { it.friendId != u.id }
        if (view?.id == u.id) view = null
        refresh()
    }

    fun open(u: FriendUser) {
        view = u; viewFavs = null; viewAct = activity.filter { it.friendId == u.id }
        scope.launch {
            viewFavs = list<FriendFav>("friend_favs", buildJsonObject { put("friend", u.id) }.toString()).orEmpty()
            list<FriendAct>("friend_activity", buildJsonObject { put("friend", u.id) }.toString())?.let { viewAct = it }
        }
    }
}
