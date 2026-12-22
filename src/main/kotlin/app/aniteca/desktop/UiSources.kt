package app.aniteca.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*

/** Tipos da fonte depois de ligar/desligar [k] (sempre sobra pelo menos um). */
private fun toggled(s: Source, k: Kind): List<Kind> {
    val cur = s.kindList
    return if (k in cur) cur.filter { it != k }.ifEmpty { cur } else cur + k
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun SourcesScreen(m: Model) {
    val lib = m.lib
    var url by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
    var forced by remember { mutableStateOf<Kind?>(null) }
    var toRemove by remember { mutableStateOf<Source?>(null) }
    var loginFor by remember { mutableStateOf<Source?>(null) }
    val counts = remember(lib.items) { lib.items.groupingBy { it.sourceUrl }.eachCount() }
    val list = remember(lib.sources, lib.settings.showAdult) { lib.sources.filter { lib.settings.showAdult || !it.adult }.sortedBy { Rel.norm(it.name) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                Text("Adicionar fonte", style = MaterialTheme.typography.titleMedium)
                Text("Cole o link do site. O app procura a busca, o tipo e se é +18 sozinho (como no celular). Se não achar a busca, cole o link de busca com {q}, ex.: https://site.com/?s={q}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(url, { url = it }, Modifier.weight(2f), label = { Text("Link do site") }, singleLine = true)
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), label = { Text("Nome (opcional)") }, singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(forced == null, { forced = null }, { Text("Detectar tipo") })
                    FilterChip(forced == Kind.VIDEO, { forced = Kind.VIDEO }, { Text("Anime") })
                    FilterChip(forced == Kind.COMIC, { forced = Kind.COMIC }, { Text("Mangá") })
                    if (Gate.images) FilterChip(forced == Kind.IMAGE, { forced = Kind.IMAGE }, { Text("Imagens") })
                    Spacer(Modifier.weight(1f))
                    Button({ m.addSource(url, name, forced); url = ""; name = "" }, enabled = url.isNotBlank() && !m.busy) {
                        if (m.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("＋ Adicionar")
                    }
                }
                HorizontalDivider(Modifier.padding(top = 6.dp))
                Text("${list.size} fonte(s) na conta (as mudanças aqui chegam ao celular e vice-versa).", style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(list, key = { it.baseUrl }) { s ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text((if (s.favorite) "★ " else "") + s.name, style = MaterialTheme.typography.titleSmall)
                Text(s.kindList.joinToString(" + ") { kindLabel(it) } + " · ${counts[s.baseUrl] ?: 0} na biblioteca" + (if (s.adult) " · +18" else "") +
                    (if (m.hasSiteLogin(s)) " · login neste PC ✓" else "") + (if (s.searchTemplate == null) " · sem busca automática" else ""),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.baseUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    OutlinedButton({ m.editSource(s) { it.copy(favorite = !it.favorite) } }) { Text(if (s.favorite) "★ Favorita" else "☆ Favoritar") }
                    FilterChip(s.has(Kind.VIDEO), { m.setSourceKinds(s, toggled(s, Kind.VIDEO)) }, { Text("Anime") })
                    FilterChip(s.has(Kind.COMIC), { m.setSourceKinds(s, toggled(s, Kind.COMIC)) }, { Text("Mangá") })
                    if (Gate.images) FilterChip(s.has(Kind.IMAGE), { m.setSourceKinds(s, toggled(s, Kind.IMAGE)) }, { Text("Imagens") })
                    FilterChip(s.adult, { m.editSource(s) { it.copy(adult = !it.adult) } }, { Text("+18") })
                    TextButton({ if (m.hasSiteLogin(s)) m.siteLogout(s) else loginFor = s }) { Text(if (m.hasSiteLogin(s)) "Sair do site" else "🔑 Entrar no site") }
                    TextButton({ openUrl(s.baseUrl) }) { Text("Abrir") }
                    TextButton({ toRemove = s }) { Text("Remover", color = MaterialTheme.colorScheme.error) }
                }
            }
            HorizontalDivider()
        }
    }
    toRemove?.let { s ->
        val n = counts[s.baseUrl] ?: 0
        AlertDialog(onDismissRequest = { toRemove = null }, title = { Text("Remover a fonte \"${s.name}\"?") },
            text = { Text(if (n > 0) "Os $n item(ns) da biblioteca que vieram dela também saem (aqui e no celular), como no app do celular." else "Ela some daqui e do celular.") },
            confirmButton = { TextButton({ toRemove = null; m.removeSource(s) }) { Text("Remover") } },
            dismissButton = { TextButton({ toRemove = null }) { Text("Cancelar") } })
    }
    loginFor?.let { s ->
        var user by remember(s.baseUrl) { mutableStateOf("") }; var pass by remember(s.baseUrl) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { loginFor = null }, title = { Text("Entrar em ${s.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fica só neste computador (o do celular é separado).", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(user, { user = it }, label = { Text("Usuário ou e-mail") }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, label = { Text("Senha") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = { TextButton({ loginFor = null; m.siteLogin(s, user, pass) }, enabled = user.isNotBlank() && pass.isNotEmpty()) { Text("Entrar") } },
            dismissButton = { TextButton({ loginFor = null }) { Text("Cancelar") } })
    }
}
