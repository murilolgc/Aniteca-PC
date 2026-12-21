package app.aniteca.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.midiahub.*
import kotlinx.coroutines.delay

private val GREEN = Color(0xFF2E7D32)
private val RED = Color(0xFFC62828)

/** Ícone do amigo: emoji sobre a cor que ele escolheu, ou a inicial do apelido. */
@Composable fun FriendAvatar(emoji: String, color: Long, nick: String, size: Dp = 40.dp) {
    val bg = if (color != 0L) Color(color) else MaterialTheme.colorScheme.primary
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        if (emoji.isNotBlank()) Text(emoji, fontSize = (size.value * 0.5f).sp)
        else Text(nick.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.45f).sp)
    }
}

@Composable private fun FriendRow(emoji: String, color: Long, nick: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FriendAvatar(emoji, color, nick)
        Text(nick, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyLarge)
        trailing()
    }
}

/** Capa com título embaixo e o botão de pôr na biblioteca (usada no que os amigos veem e leem). */
@Composable private fun Poster(m: Model, title: String, pageUrl: String, thumb: String?, kind: String, adult: Boolean, sourceBase: String, author: String?, sub: String?, width: Dp = 130.dp) {
    val item = friendItem(title, pageUrl, thumb, kind, adult, sourceBase, author)
    val mine = m.lib.items.firstOrNull { it.pageUrl == pageUrl }
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).clickable { m.openItem(mine ?: item) }) {
            Cover(thumb, sourceBase, pageUrl, Modifier.fillMaxSize()); CoverTitle(title)
        }
        sub?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary) }
        if (mine != null) Text("✓ Na biblioteca", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        else TextButton({ m.addItem(item, emptyList()) }, contentPadding = PaddingValues(0.dp)) { Text("＋ Biblioteca") }
    }
}

@Composable fun NickDialog(m: Model, onClose: () -> Unit) {
    var n by remember { mutableStateOf(m.nick ?: "") }; var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(onClose, title = { Text("Seu apelido") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("É como seus amigos te encontram e te veem. Pode ser trocado quando quiser.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(n, { n = it }, label = { Text("Apelido") }, singleLine = true)
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        } },
        confirmButton = { TextButton({ m.setNick(n) { e -> if (e == null) onClose() else err = e } }, enabled = n.trim().length >= 3 && !m.busy) { Text("Salvar") } },
        dismissButton = { TextButton(onClose) { Text("Cancelar") } })
}

/** Amigos: buscar por apelido ou e-mail, solicitações, lista de amigos e o que eles estão assistindo e lendo. */
@Composable fun FriendsScreen(m: Model) {
    val fr = m.fr
    var q by remember { mutableStateOf("") }; var nickDlg by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (m.nick == null) m.loadNick(); while (true) { fr.refresh(); delay(30_000) } }
    if (fr.view != null) { FriendProfile(m, fr.view!!); return }
    if (nickDlg) NickDialog(m) { nickDlg = false }
    val hasNick = m.nick != null
    val incoming = fr.requests.filter { it.direction == "in" && it.status == "pending" }
    val outgoing = fr.requests.filter { it.direction == "out" }
    val adultOk = m.lib.settings.showAdult
    val act = fr.activity.filter { adultOk || !it.adult }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 980.dp).fillMaxHeight(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item { Text("Amigos", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
            if (!hasNick) item {
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Escolha seu apelido primeiro", fontWeight = FontWeight.Bold)
                    Text("Sem apelido, seus amigos não te encontram na busca e o seu pedido de amizade não aparece para eles.", style = MaterialTheme.typography.bodyMedium)
                    Button({ nickDlg = true }) { Text("✎ Escolher apelido") }
                } }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(q, { q = it }, Modifier.weight(1f), label = { Text("Buscar por apelido ou e-mail") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { if (hasNick && q.trim().length >= 2) fr.search(q) }))
                    Button({ fr.search(q) }, enabled = hasNick && q.trim().length >= 2 && !fr.busy) { Text("Buscar") }
                }
            }
            if (fr.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (fr.msg.isNotBlank()) item { Text(fr.msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
            if (fr.searched) {
                item { Text("Resultado da busca", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                if (fr.results.isEmpty()) item { Text("Ninguém encontrado. No e-mail, digite o endereço completo.", style = MaterialTheme.typography.labelMedium) }
                items(fr.results, key = { "res|" + it.id }) { u ->
                    FriendRow(u.emoji, u.color, u.nick) {
                        val inReq = incoming.firstOrNull { it.otherId == u.id }
                        when {
                            fr.friends.any { it.id == u.id } -> Text("Amigos ✓", color = GREEN)
                            outgoing.any { it.otherId == u.id && it.status == "pending" } -> Text("⏳ Aguardando")
                            inReq != null -> Button({ fr.respond(inReq, true) }, colors = ButtonDefaults.buttonColors(containerColor = GREEN, contentColor = Color.White)) { Text("Aceitar") }
                            else -> Button({ fr.send(u) }, enabled = !fr.busy) { Text("Adicionar") }
                        }
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(top = 8.dp)); Text("Solicitações recebidas", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            if (incoming.isEmpty()) item { Text("Nenhuma solicitação recebida.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(incoming, key = { "in|" + it.id }) { r ->
                FriendRow(r.emoji, r.color, r.nick) {
                    Button({ fr.respond(r, true) }, enabled = !fr.busy, colors = ButtonDefaults.buttonColors(containerColor = GREEN, contentColor = Color.White)) { Text("Aceitar") }
                    Spacer(Modifier.width(6.dp))
                    Button({ fr.respond(r, false) }, enabled = !fr.busy, colors = ButtonDefaults.buttonColors(containerColor = RED, contentColor = Color.White)) { Text("Recusar") }
                }
            }
            item { HorizontalDivider(Modifier.padding(top = 8.dp)); Text("Solicitações enviadas", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            if (outgoing.isEmpty()) item { Text("Nenhuma solicitação enviada.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(outgoing, key = { "out|" + it.id }) { r ->
                if (r.status != "pending") LaunchedEffect(r.id, r.status) { delay(4000); fr.ack(r) }   // respondida: aparece ✓/✗ por alguns segundos e some
                FriendRow(r.emoji, r.color, r.nick) {
                    when (r.status) {
                        "accepted" -> Text("✓", color = GREEN, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        "declined" -> Text("✕", color = RED, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        else -> Text("⏳")
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(top = 8.dp)); Text("Amizades", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            if (fr.friends.isEmpty()) item { Text("Você ainda não tem amizades. Busque um apelido ou e-mail acima.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(fr.friends, key = { "fr|" + it.id }) { u -> FriendRow(u.emoji, u.color, u.nick) { OutlinedButton({ fr.open(u) }) { Text("Ver perfil") } } }
            // ---- o que os amigos estão vendo e lendo
            if (fr.friends.isNotEmpty()) {
                item { HorizontalDivider(Modifier.padding(top = 8.dp)); Text("O que seus amigos estão vendo e lendo", Modifier.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                if (act.isEmpty()) item { Text("Seus amigos ainda não têm nada em andamento.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                for (f in fr.friends) for ((kind, sub) in listOf("VIDEO" to "assistindo", "COMIC" to "lendo")) {
                    val rows = act.filter { it.friendId == f.id && it.kind == kind }
                    if (rows.isEmpty()) continue
                    item(key = "ff|" + f.id + "|" + kind) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FriendAvatar(f.emoji, f.color, f.nick, 28.dp); Text("${f.nick} está $sub", style = MaterialTheme.typography.titleSmall)
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(rows, key = { it.pageUrl }) { a -> Poster(m, a.title, a.pageUrl, a.thumb, a.kind, a.adult, a.sourceBase, null, a.label.ifBlank { null }) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Perfil de um amigo: favoritos e o que está assistindo e lendo. */
@Composable fun FriendProfile(m: Model, u: FriendUser) {
    val fr = m.fr
    var confirm by remember { mutableStateOf(false) }
    val adultOk = m.lib.settings.showAdult
    val favs = fr.viewFavs?.filter { adultOk || !it.adult }
    val act = fr.viewAct.filter { adultOk || !it.adult }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 980.dp).fillMaxHeight(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { TextButton({ fr.view = null }) { Text("←  Voltar") } }
            item {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    FriendAvatar(u.emoji, u.color, u.nick, 72.dp)
                    Column {
                        Text(u.nick, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("${favs?.size ?: 0} favorito(s) · ${act.size} em andamento", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("⭐ Favoritos", style = MaterialTheme.typography.titleMedium)
                    when {
                        favs == null -> Text("Carregando…", style = MaterialTheme.typography.labelMedium)
                        favs.isEmpty() -> Text("Nenhum favorito ainda.", style = MaterialTheme.typography.labelMedium)
                        else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(favs, key = { it.pageUrl }) { f -> Poster(m, f.title, f.pageUrl, f.thumb, f.kind, f.adult, f.sourceBase, f.author, null) } }
                    }
                }
            }
            for ((title, kind) in listOf("🎬 Assistindo" to "VIDEO", "📖 Lendo" to "COMIC")) {
                val rows = act.filter { it.kind == kind }
                if (rows.isNotEmpty()) item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(rows, key = { it.pageUrl }) { a -> Poster(m, a.title, a.pageUrl, a.thumb, a.kind, a.adult, a.sourceBase, null, a.label.ifBlank { null }) } }
                    }
                }
            }
            item { TextButton({ confirm = true }, Modifier.padding(horizontal = 8.dp)) { Text("Desfazer amizade", color = RED) } }
        }
    }
    if (confirm) AlertDialog({ confirm = false }, title = { Text("Desfazer amizade?") },
        text = { Text("Você e ${u.nick} deixam de ser amigos e de ver o que o outro está assistindo e lendo.") },
        confirmButton = { TextButton({ confirm = false; fr.remove(u) }) { Text("Desfazer", color = RED) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancelar") } })
}
