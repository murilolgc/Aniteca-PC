package app.aniteca.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable private fun SettingSwitch(title: String, desc: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); Text(desc, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(on, change)
    }
}

@Composable private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        content()
    }
}

/** Ajustes: conta e apelido, biblioteca, bloqueador de anúncios, pedidos e ideias, atualizações do app. */
@Composable fun SettingsScreen(m: Model) {
    val lib = m.lib; val st = lib.settings
    var nickDlg by remember { mutableStateOf(false) }; var passDlg by remember { mutableStateOf(false) }
    var idea by remember { mutableStateOf("") }; var ideaMsg by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Ajustes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Section("Conta e nuvem") {
                Text("Conectado: ${m.email}", style = MaterialTheme.typography.bodyLarge)
                Text("Apelido: " + (m.nick ?: "ainda não escolhido"), style = MaterialTheme.typography.bodyMedium)
                Text("${lib.items.count { it.epOf.isEmpty() }} obras · ${lib.sources.size} fontes · ${lib.categories.size} categorias · ${lib.progress.size} registros de progresso", style = MaterialTheme.typography.bodyMedium)
                if (m.status.isNotBlank()) Text(m.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (m.unsynced) Text("Há mudanças que ainda vão subir para a nuvem (acontece sozinho em alguns segundos; ao fechar o app ele tenta mandar tudo).", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ m.sync() }, enabled = !m.syncing) { Text("🔄 Sincronizar agora") }
                    OutlinedButton({ nickDlg = true }) { Text("✎ Apelido") }
                    OutlinedButton({ passDlg = true }) { Text("🔑 Trocar senha") }
                    OutlinedButton({ m.signOut() }) { Text("Sair da conta") }
                }
            }
            Section("Biblioteca") {
                SettingSwitch("Mostrar conteúdo adulto (+18)", "Só vale neste computador. Desligado, obras, fontes e categorias +18 ficam escondidas (também na busca).", st.showAdult) { m.setShowAdult(it) }
                SettingSwitch("Agrupar semelhantes", "Junta na biblioteca obras com nomes parecidos (temporadas, versões). As continuações numeradas sempre são agrupadas.", st.groupSimilar) { m.setGroupSimilar(it) }
                SettingSwitch("Filtrar a busca pelo nome", "Na busca, esconde o que não tem relação com o que você digitou.", st.filterByName) { m.setFilterByName(it) }
            }
            Section("Rede") {
                SettingSwitch("Bloqueador de anúncios", "Impede o app de abrir servidores de propaganda ao pesquisar e ler as páginas.", st.adBlock) { m.setAdBlock(it) }
            }
            Section("Pedidos e ideias") {
                Text("Mande uma ideia ou um pedido para quem faz o Aniteca.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(idea, { idea = it }, Modifier.fillMaxWidth(), label = { Text("Sua ideia") }, minLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ m.sendIdea(idea) { e -> if (e == null) { ideaMsg = "Enviado, obrigado!"; idea = "" } else ideaMsg = e } }, enabled = idea.isNotBlank() && !m.busy) { Text("Enviar") }
                    if (ideaMsg.isNotBlank()) Text(ideaMsg, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (m.email.trim().lowercase() == "murilolgc@gmail.com") Section("Ideias recebidas") {
                androidx.compose.runtime.LaunchedEffect(Unit) { m.loadIdeas() }
                TextButton({ m.loadIdeas() }) { Text("Atualizar") }
                m.inboxError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (m.inbox.isEmpty() && m.inboxError == null) Text("Nenhuma ideia por enquanto.")
                m.inbox.forEach { i ->
                    Text("${i.nick.ifBlank { i.email ?: "Sem apelido" }} · ${i.created_at.take(10)}", style = MaterialTheme.typography.labelMedium)
                    Text(i.text)
                    TextButton({ m.removeIdea(i.id) }) { Text("Apagar") }
                }
            }
            Section("Atualizações") {
                Text("Versão instalada: ${AppInfo.VERSION}. O app olha sozinho se há versão nova (ao abrir e a cada 6 horas) e avisa no topo.", style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ m.checkUpdate(true) }, enabled = !m.checkingUpd && m.updProgress == null) { Text(if (m.checkingUpd) "Verificando…" else "🔄 Verificar atualizações") }
                    m.update?.let { u -> Button({ m.updDismissed = false; m.installUpdate() }, enabled = m.updProgress == null) { Text("Atualizar para a ${u.version}") } }
                }
                if (m.updMsg.isNotBlank()) Text(m.updMsg, style = MaterialTheme.typography.labelMedium)
            }
            Section("Sobre") {
                Text("Aniteca para PC ${AppInfo.VERSION}. Biblioteca, fontes, categorias, favoritos, progresso e amizades são os mesmos do celular, nos dois sentidos. " +
                    "Ficam só em cada aparelho: logins de sites, +18 ligado/desligado e as escolhas de visualização. Ainda não baixa, não assiste e não lê dentro do app: abre no navegador.",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (nickDlg) NickDialog(m) { nickDlg = false }
    if (passDlg) {
        var p1 by remember { mutableStateOf("") }; var proof by remember { mutableStateOf("") }; var byCode by remember { mutableStateOf(false) }; var p2 by remember { mutableStateOf("") }; var err by remember { mutableStateOf<String?>(null) }
        AlertDialog({ passDlg = false }, title = { Text("Trocar a senha") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(proof, { proof = it }, label = { Text(if (byCode) "Código recebido no e-mail" else "Senha atual") }, singleLine = true,
                    visualTransformation = if (byCode) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation())
                TextButton({ byCode = true; proof = ""; m.sendPasswordCode { e -> err = e ?: "Código enviado para o seu e-mail." } }) { Text(if (byCode) "Reenviar código" else "Confirmar com código por e-mail") }
                OutlinedTextField(p1, { p1 = it }, label = { Text("Senha nova") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(p2, { p2 = it }, label = { Text("Repita a senha nova") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
            } },
            confirmButton = { TextButton({
                if (p1 != p2) err = "As senhas não são iguais." else if (p1.length < 6) err = "Use pelo menos 6 caracteres."
                else m.changePasswordChecked(proof, byCode, p1) { e -> if (e == null) { passDlg = false; m.toast("Senha trocada ✓") } else err = e }
            }, enabled = proof.isNotBlank() && p1.isNotEmpty() && !m.busy) { Text("Trocar") } },
            dismissButton = { TextButton({ passDlg = false }) { Text("Cancelar") } })
    }
}
