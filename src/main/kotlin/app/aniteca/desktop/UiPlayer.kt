package app.aniteca.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

private fun clockText(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000; val h = s / 3600; val mi = (s % 3600) / 60; val se = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, mi, se) else "%d:%02d".format(mi, se)
}

/**
 * Player próprio do Aniteca (usa o VLC instalado no computador como motor): toca o vídeo achado na página, lembra onde você parou
 * (vai para a nuvem e aparece no celular), passa para o próximo episódio e tem tela cheia.
 * Teclas: espaço pausa · ← → pulam 10 s · ↑ ↓ volume · F tela cheia · M mudo · N próximo · Esc sai da tela cheia/fecha.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable fun PlayerScreen(m: Model, req: PlayReq) {
    val comp = remember(req.url) { EmbeddedMediaPlayerComponent() }
    var idx by remember(req.url) { mutableStateOf(0) }
    var resumeAt by remember(req.url) { mutableStateOf(req.startMs) }
    var timeMs by remember(req.url) { mutableStateOf(0L) }
    var lenMs by remember(req.url) { mutableStateOf(0L) }
    var isPlaying by remember(req.url) { mutableStateOf(false) }
    var started by remember(req.url) { mutableStateOf(false) }
    var failed by remember(req.url) { mutableStateOf(false) }
    var ended by remember(req.url) { mutableStateOf(false) }
    var countdown by remember(req.url) { mutableStateOf(0) }
    var seekTo by remember(req.url) { mutableStateOf<Float?>(null) }
    var vol by remember { mutableStateOf(80) }
    var muted by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf(1f) }
    var qMenu by remember { mutableStateOf(false) }; var rMenu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val next = remember(req.url, m.details) { m.nextEpisode(req) }

    DisposableEffect(req.url) {
        val mp = comp.mediaPlayer()
        mp.input().enableMouseInputHandling(false); mp.input().enableKeyInputHandling(false)   // o foco fica com o app (teclas funcionam)
        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun playing(mediaPlayer: MediaPlayer) { started = true; mediaPlayer.audio().setVolume(vol) }
            override fun finished(mediaPlayer: MediaPlayer) { ended = true }
            override fun error(mediaPlayer: MediaPlayer) { failed = true }
        })
        onDispose {
            val pos = try { mp.status().time() } catch (e: Throwable) { 0L }
            val len = try { mp.status().length() } catch (e: Throwable) { 0L }
            m.saveProgress(req, pos, len, ended, true)
            Thread { try { comp.release() } catch (e: Throwable) { } }.start()   // soltar o VLC fora da tela evita travar
        }
    }

    // liga o vídeo (de novo quando troca a qualidade, voltando ao mesmo ponto)
    LaunchedEffect(req.url, idx) {
        started = false; failed = false
        val v = req.variants[idx.coerceIn(0, req.variants.lastIndex)]
        val ref = Net.streamRef[v.url] ?: req.url
        val opts = mutableListOf(":http-referrer=$ref", ":http-user-agent=${Net.UA}")
        if (resumeAt > 1500) opts += ":start-time=" + String.format(java.util.Locale.US, "%.1f", resumeAt / 1000.0)
        withContext(Dispatchers.IO) { try { comp.mediaPlayer().media().play(v.url, *opts.toTypedArray()) } catch (e: Throwable) { failed = true } }
    }

    // acompanha o tempo e guarda onde você parou a cada ~5 segundos
    LaunchedEffect(req.url) {
        var tick = 0
        while (true) {
            delay(300)
            val st = comp.mediaPlayer().status()
            timeMs = st.time().coerceAtLeast(0L); lenMs = st.length().coerceAtLeast(0L); isPlaying = st.isPlaying
            tick++
            if (tick % 17 == 0 && lenMs > 0 && started && !ended) m.saveProgress(req, timeMs, lenMs, false, false)
        }
    }

    // acabou: conta como visto e, se tem próximo, passa sozinho em 6 segundos
    LaunchedEffect(ended) {
        if (!ended) return@LaunchedEffect
        m.saveProgress(req, maxOf(timeMs, lenMs), lenMs, true, true)
        if (next != null) { for (s in 6 downTo 1) { countdown = s; delay(1000) }; countdown = 0; m.playNext(req) }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun toggle() { comp.mediaPlayer().controls().setPause(isPlaying) }
    fun skip(ms: Long) { comp.mediaPlayer().controls().skipTime(ms) }
    fun setVol(v: Int) { vol = v.coerceIn(0, 120); comp.mediaPlayer().audio().setVolume(vol) }
    fun toggleMute() { muted = !muted; comp.mediaPlayer().audio().setMute(muted) }

    val keys = Modifier.focusRequester(focus).focusable().onKeyEvent { ev ->
        if (ev.type != KeyEventType.KeyDown) false else when (ev.key) {
            Key.Spacebar -> { toggle(); true }
            Key.DirectionRight -> { skip(10_000); true }
            Key.DirectionLeft -> { skip(-10_000); true }
            Key.DirectionUp -> { setVol(vol + 5); true }
            Key.DirectionDown -> { setVol(vol - 5); true }
            Key.F -> { m.fullscreen = !m.fullscreen; true }
            Key.M -> { toggleMute(); true }
            Key.N -> { if (next != null) m.playNext(req); true }
            Key.Escape -> { if (m.fullscreen) m.fullscreen = false else m.closePlayer(); true }
            else -> false
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).then(keys)) {
        if (!m.fullscreen) Surface(color = Color(0xFF111318)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ m.closePlayer() }) { Text("←  Voltar", color = Color.White) }
                Text(req.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
            SwingPanel(factory = { comp }, modifier = Modifier.fillMaxSize())
        }
        Surface(color = Color(0xFF111318)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                val msg = when {
                    failed -> "Não deu para tocar esta versão. Tente outra qualidade no menu ou abra o vídeo no navegador."
                    !started -> "Carregando o vídeo…"
                    ended && next != null && countdown > 0 -> "Próximo episódio em ${countdown}s · ⏭ para ir já · ✕ para ficar"
                    else -> ""
                }
                if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.labelLarge, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clockText(if (seekTo != null && lenMs > 0) (seekTo!! * lenMs).toLong() else timeMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    val frac = if (lenMs > 0) (seekTo ?: (timeMs.toFloat() / lenMs)).coerceIn(0f, 1f) else 0f
                    Slider(value = frac, onValueChange = { seekTo = it }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), enabled = lenMs > 0,
                        onValueChangeFinished = { seekTo?.let { f -> if (lenMs > 0) comp.mediaPlayer().controls().setTime((f * lenMs).toLong()) }; seekTo = null })
                    Text(clockText(lenMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton({ skip(-10_000) }) { Text("⏪ 10", color = Color.White) }
                    TextButton({ toggle() }) { Text(if (isPlaying) "⏸  Pausar" else "▶  Tocar", color = Color.White) }
                    TextButton({ skip(10_000) }) { Text("10 ⏩", color = Color.White) }
                    Box {
                        TextButton({ rMenu = true }) { Text("${rate}x", color = Color.White) }
                        DropdownMenu(rMenu, { rMenu = false }) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { r ->
                                DropdownMenuItem({ Text((if (r == rate) "✓ " else "    ") + "${r}x") }, { rate = r; rMenu = false; comp.mediaPlayer().controls().setRate(r) })
                            }
                        }
                    }
                    if (req.variants.size > 1) Box {
                        TextButton({ qMenu = true }) { Text("Qualidade", color = Color.White) }
                        DropdownMenu(qMenu, { qMenu = false }) {
                            req.variants.forEachIndexed { i, v ->
                                DropdownMenuItem({ Text((if (i == idx) "✓ " else "    ") + (v.height?.let { "${it}p" } ?: "Automática") + (if (v.hls) " (HLS)" else "")) },
                                    { qMenu = false; if (i != idx) { resumeAt = timeMs; idx = i } })
                            }
                        }
                    }
                    TextButton({ toggleMute() }) { Text(if (muted) "🔇" else "🔊", color = Color.White) }
                    Slider(value = vol.toFloat(), onValueChange = { setVol(it.toInt()) }, valueRange = 0f..120f, modifier = Modifier.width(110.dp))
                    Spacer(Modifier.weight(1f))
                    if (next != null) TextButton({ m.playNext(req) }) { Text("⏭ Próximo", color = Color.White) }
                    TextButton({ openUrl(req.url) }) { Text("🌐 Navegador", color = Color.White) }
                    TextButton({ m.fullscreen = !m.fullscreen }) { Text(if (m.fullscreen) "🗗 Sair" else "⛶ Tela cheia", color = Color.White) }
                    TextButton({ m.closePlayer() }) { Text("✕", color = Color.White) }
                }
            }
        }
    }
}
