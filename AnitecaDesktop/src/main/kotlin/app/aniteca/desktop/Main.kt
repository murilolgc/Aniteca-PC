package app.aniteca.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun bundledVlc(): java.io.File? = System.getProperty("compose.application.resources.dir")
    ?.let { java.io.File(it, "vlc") }?.takeIf { java.io.File(it, "libvlc.dll").exists() }

/** Usa o VLC que vem dentro do instalador (Windows); sem ele, o vlcj procura o VLC do sistema. */
private fun useBundledVlc() {
    val dir = bundledVlc() ?: return
    listOf("libvlccore", "libvlc").forEach { com.sun.jna.NativeLibrary.addSearchPath(it, dir.absolutePath) }
}

fun main() = useBundledVlc().also { app.midiahub.Net.renderer = { url, cookie -> Browser.render(url, cookie) } }.let { application {
    val scope = rememberCoroutineScope()
    val model = remember { Model(scope) }
    val state = rememberWindowState(placement = WindowPlacement.Maximized)   // o app abre ocupando a tela toda
    LaunchedEffect(model.exitRequested) { if (model.exitRequested) exitApplication() }   // fecha sozinho quando o instalador da atualização abre
    // o player é uma janela própria, sem bordas, em tela cheia: existe enquanto houver um vídeo aberto (trocar de episódio não a recria)
    if (model.playing != null) DisposableEffect(Unit) {
        val w = PlayerWindow(model, model.playing!!)
        w.open()
        onDispose { w.close() }
    }
    Window(onCloseRequest = { model.shutdown(); exitApplication() }, title = "Aniteca", state = state, icon = androidx.compose.ui.res.painterResource("aniteca_logo.png")) {
        App(model)
    }
} }
