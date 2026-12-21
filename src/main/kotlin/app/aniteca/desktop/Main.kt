package app.aniteca.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    val scope = rememberCoroutineScope()
    val model = remember { Model(scope) }
    val state = rememberWindowState(width = 1280.dp, height = 820.dp)
    LaunchedEffect(model.exitRequested) { if (model.exitRequested) exitApplication() }   // fecha sozinho quando o instalador da atualização abre
    LaunchedEffect(model.fullscreen) { state.placement = if (model.fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating }   // tela cheia do player
    LaunchedEffect(state.placement) { val fs = state.placement == WindowPlacement.Fullscreen; if (model.fullscreen != fs) model.fullscreen = fs }
    Window(onCloseRequest = { model.shutdown(); exitApplication() }, title = "Aniteca", state = state) {
        App(model)
    }
}
