package app.aniteca.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.net.URI

/** Abre um link no navegador do computador. */
fun openUrl(u: String) {
    fun viaShell() { try { ProcessBuilder("xdg-open", u).start() } catch (e: Exception) { } }
    try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) Desktop.getDesktop().browse(URI(u)) else viaShell()
    } catch (e: Exception) { viaShell() }
}

@Composable fun App(m: Model) {
    AnitecaTheme { Surface(Modifier.fillMaxSize()) { if (!m.loggedIn) LoginScreen(m) else Box { MainScreen(m); m.reading?.let { ReaderScreen(m, it) } } } }
}

// ------------------------------------------------------------------ entrar
@Composable fun LoginScreen(m: Model) {
    var mail by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    var novo by remember { mutableStateOf(false) }; var confirm by remember { mutableStateOf("") }
    val ok = !m.busy && mail.isNotBlank() && pass.isNotEmpty() && (!novo || (pass.length >= 6 && pass == confirm))
    val go = { if (ok) m.signIn(mail, pass, novo) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.width(400.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Aniteca", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("Entre com a mesma conta do celular: a biblioteca e o progresso são os mesmos nos dois.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(mail, { mail = it }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { go() }))
                if (novo) OutlinedTextField(confirm, { confirm = it }, Modifier.fillMaxWidth(), label = { Text("Repita a senha (mínimo 6 caracteres)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), isError = confirm.isNotEmpty() && confirm != pass)
                m.loginError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button({ go() }, Modifier.fillMaxWidth(), enabled = ok) {
                    if (m.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(if (novo) "Criar conta" else "Entrar")
                }
                TextButton({ novo = !novo; confirm = "" }) { Text(if (novo) "Já tenho conta" else "Criar uma conta") }
            }
        }
    }
}

// ------------------------------------------------------------------ tela principal
@Composable fun MainScreen(m: Model) {
    LaunchedEffect(Unit) { while (true) { m.sync(); delay(2 * 60_000L) } }                 // ao abrir e a cada 2 minutos
    LaunchedEffect(Unit) { while (true) { m.checkUpdate(false); delay(6 * 3_600_000L) } }  // versão nova do app: ao abrir e a cada 6 horas
    LaunchedEffect(Unit) { m.loadNick() }
    val v = m.viewing
    if (m.vlcMissing) AlertDialog({ m.vlcMissing = false }, title = { Text("Falta o VLC") },
        text = { Text("O player do Aniteca usa o VLC para tocar os vídeos. Instale o VLC (versão 64 bits, gratuito, videolan.org) e abra o Aniteca de novo. Enquanto isso, dá para abrir o vídeo no navegador.") },
        confirmButton = { TextButton({ m.vlcMissing = false; openUrl("https://www.videolan.org/vlc/") }) { Text("Baixar o VLC") } },
        dismissButton = { Row { TextButton({ m.vlcMissing = false; v?.let { b -> m.browserOpen(b, null) } }) { Text("Abrir no navegador") }; TextButton({ m.vlcMissing = false }) { Text("Fechar") } } })
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Aniteca", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(18.dp))
            listOf("📚 Biblioteca", "🔎 Buscar", "🔗 Fontes", "👥 Amigos", "⚙ Ajustes").forEachIndexed { i, t ->
                TextButton({ m.tab = i; m.viewing = null; m.groupKey = null }) {
                    Text(t, fontWeight = if (m.tab == i) FontWeight.Bold else FontWeight.Normal, color = if (m.tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            if (m.syncing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(m.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(340.dp))
            TextButton({ m.sync() }, enabled = !m.syncing) { Text("🔄") }
        }
        HorizontalDivider()
        UpdateBanner(m)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val gk = m.groupKey
            when {
                v != null -> DetailScreen(m, v)
                gk != null && m.tab == 0 -> GroupScreen(m, gk)
                m.tab == 0 -> LibraryScreen(m)
                m.tab == 1 -> SearchScreen(m)
                m.tab == 2 -> SourcesScreen(m)
                m.tab == 3 -> FriendsScreen(m)
                else -> SettingsScreen(m)
            }
        }
        if (m.playLoading.isNotEmpty()) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Text(m.playLoading, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (m.toastMsg.isNotBlank()) {
            HorizontalDivider()
            Text(m.toastMsg, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ------------------------------------------------------------------ aviso de versão nova
@Composable fun UpdateBanner(m: Model) {
    val u = m.update ?: return
    if (m.updDismissed) return
    val p = m.updProgress
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("🆕 Versão ${u.version} do Aniteca disponível (você tem a ${AppInfo.VERSION}).", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, Modifier.width(180.dp))
                    Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                } else {
                    Button({ m.installUpdate() }) { Text(when (u.kind) { "msi" -> "Baixar e instalar"; "deb" -> "Baixar e abrir instalador"; else -> "Baixar" }) }
                    TextButton({ m.showNotes = true }) { Text("Novidades") }
                    TextButton({ m.updDismissed = true }) { Text("Depois") }
                }
            }
            if (m.updMsg.isNotBlank()) Text(m.updMsg, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (m.showNotes) AlertDialog(onDismissRequest = { m.showNotes = false },
        title = { Text("Aniteca ${u.version}") },
        text = { SelectionContainer { Text(u.notes.ifBlank { "Sem notas nesta versão." }, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = { TextButton({ m.showNotes = false; m.installUpdate() }) { Text("Baixar e atualizar") } },
        dismissButton = { Row { TextButton({ openUrl(u.pageUrl) }) { Text("Página da versão") }; TextButton({ m.showNotes = false }) { Text("Fechar") } } })
}
