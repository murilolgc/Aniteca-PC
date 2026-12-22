package app.aniteca.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.midiahub.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent
import java.awt.BorderLayout
import java.awt.Color as AwtColor
import java.awt.Cursor
import java.awt.GraphicsEnvironment
import java.awt.IllegalComponentStateException
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import javax.swing.JFrame
import javax.swing.JWindow
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

private const val TOP_H = 52
private const val BOT_H = 124

private fun clockText(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000; val h = s / 3600; val mi = (s % 3600) / 60; val se = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, mi, se) else "%d:%02d".format(mi, se)
}

/** O que a barra de controles mostra (a janela do player atualiza, a barra só lê). */
class HudState {
    var title by mutableStateOf("")
    var timeMs by mutableStateOf(0L)
    var lenMs by mutableStateOf(0L)
    var playing by mutableStateOf(false)
    var status by mutableStateOf("")
    var vol by mutableStateOf(80)
    var muted by mutableStateOf(false)
    var rate by mutableStateOf(1f)
    var full by mutableStateOf(true)
    var quality by mutableStateOf("")
    var qCount by mutableStateOf(1)
    var hasNext by mutableStateOf(false)
    var seek by mutableStateOf<Float?>(null)
}

class HudActions(val toggle: () -> Unit, val skip: (Long) -> Unit, val seekTo: (Float) -> Unit, val setVol: (Int) -> Unit, val mute: () -> Unit,
    val cycleRate: () -> Unit, val cycleQuality: () -> Unit, val toggleFull: () -> Unit, val next: () -> Unit, val back: () -> Unit,
    val browser: () -> Unit, val touch: () -> Unit)

private val HUD_BG = Color(0xFF0B0D11)

@Composable private fun TopHud(ui: HudState, a: HudActions) {
    Row(Modifier.fillMaxSize().background(HUD_BG).padding(horizontal = 8.dp).pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); a.touch() } } },
        verticalAlignment = Alignment.CenterVertically) {
        TextButton(a.back) { Text("←  Voltar", color = Color.White) }
        Text(ui.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable private fun BottomHud(ui: HudState, a: HudActions) {
    Column(Modifier.fillMaxSize().background(HUD_BG).padding(horizontal = 14.dp, vertical = 4.dp).pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); a.touch() } } },
        verticalArrangement = Arrangement.Center) {
        if (ui.status.isNotEmpty()) Text(ui.status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(clockText(if (ui.seek != null && ui.lenMs > 0) (ui.seek!! * ui.lenMs).toLong() else ui.timeMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
            val frac = if (ui.lenMs > 0) (ui.seek ?: (ui.timeMs.toFloat() / ui.lenMs)).coerceIn(0f, 1f) else 0f
            Slider(value = frac, onValueChange = { ui.seek = it }, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), enabled = ui.lenMs > 0,
                onValueChangeFinished = { ui.seek?.let { f -> a.seekTo(f) }; ui.seek = null })
            Text(clockText(ui.lenMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton({ a.skip(-10_000) }) { Text("⏪ 10", color = Color.White) }
            TextButton(a.toggle) { Text(if (ui.playing) "⏸  Pausar" else "▶  Tocar", color = Color.White) }
            TextButton({ a.skip(10_000) }) { Text("10 ⏩", color = Color.White) }
            TextButton(a.cycleRate) { Text("${ui.rate}x", color = Color.White) }
            if (ui.qCount > 1) TextButton(a.cycleQuality) { Text("🎞 " + ui.quality, color = Color.White) }
            TextButton(a.mute) { Text(if (ui.muted) "🔇" else "🔊", color = Color.White) }
            Slider(value = ui.vol.toFloat(), onValueChange = { a.setVol(it.toInt()) }, valueRange = 0f..120f, modifier = Modifier.width(110.dp))
            Spacer(Modifier.weight(1f))
            if (ui.hasNext) TextButton(a.next) { Text("⏭ Próximo", color = Color.White) }
            TextButton(a.browser) { Text("🌐", color = Color.White) }
            TextButton(a.toggleFull) { Text(if (ui.full) "🗗 Sair da tela cheia" else "⛶ Tela cheia", color = Color.White) }
            TextButton(a.back) { Text("✕", color = Color.White) }
        }
    }
}

/**
 * Player próprio do Aniteca (VLC como motor): janela sem bordas que ocupa a tela toda (ou a área útil, sem a barra de tarefas), vídeo sempre
 * inteiro e na proporção certa (sem esticar), controles que somem sozinhos depois de alguns segundos sem mexer o mouse e voltam ao mexer,
 * e "próximo episódio" que troca o vídeo aqui mesmo, já preparado com antecedência.
 * Teclas: espaço pausa · ← → pulam 10 s · ↑ ↓ volume · F ou F11 tela cheia · M mudo · N próximo · Esc sai da tela cheia / fecha.
 */
class PlayerWindow(private val m: Model, first: PlayReq) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val comp = EmbeddedMediaPlayerComponent()
    private val surf get() = comp.videoSurfaceComponent()
    private val frame = JFrame("Aniteca")
    private val ui = HudState()
    private var req: PlayReq = first
    private var full = true
    private var closed = false
    private var hudShown = false
    @Volatile private var lastTouch = System.currentTimeMillis()
    @Volatile private var startedFlag = false
    @Volatile private var failedFlag = false
    @Volatile private var endedFlag = false
    private var endHandled = false
    private var qIdx = 0
    private var nextReq: PlayReq? = null
    private var prefetching = false
    private var endJob: Job? = null
    private val rates = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private val blank = Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "blank")

    private val act = HudActions(
        toggle = { toggle() }, skip = { skip(it) }, seekTo = { f -> if (ui.lenMs > 0) comp.mediaPlayer().controls().setTime((f * ui.lenMs).toLong()) },
        setVol = { setVol(it) }, mute = { toggleMute() }, cycleRate = { cycleRate() }, cycleQuality = { cycleQuality() },
        toggleFull = { setFull(!full) }, next = { playNext() }, back = { m.closePlayer() }, browser = { openUrl(req.url) }, touch = { touch() })

    private fun hudWindow(content: @Composable () -> Unit): JWindow {
        val w = JWindow(frame)
        w.focusableWindowState = false
        w.background = AwtColor(0x0B, 0x0D, 0x11)
        val p = ComposePanel()
        p.setContent { AnitecaTheme { content() } }
        w.contentPane.layout = BorderLayout()
        w.contentPane.add(p, BorderLayout.CENTER)
        return w
    }

    private val topWin = hudWindow { TopHud(ui, act) }
    private val botWin = hudWindow { BottomHud(ui, act) }

    private val keys = KeyEventDispatcher { e ->
        if (closed || !(frame.isActive || frame.isFocused) || e.id != KeyEvent.KEY_PRESSED) false else when (e.keyCode) {
            KeyEvent.VK_SPACE -> { toggle(); touch(); true }
            KeyEvent.VK_RIGHT -> { skip(if (e.isShiftDown) 60_000 else 10_000); touch(); true }
            KeyEvent.VK_LEFT -> { skip(if (e.isShiftDown) -60_000 else -10_000); touch(); true }
            KeyEvent.VK_UP -> { setVol(ui.vol + 5); touch(); true }
            KeyEvent.VK_DOWN -> { setVol(ui.vol - 5); touch(); true }
            KeyEvent.VK_F, KeyEvent.VK_F11 -> { setFull(!full); true }
            KeyEvent.VK_M -> { toggleMute(); touch(); true }
            KeyEvent.VK_N -> { playNext(); true }
            KeyEvent.VK_ESCAPE -> { if (full) setFull(false) else m.closePlayer(); true }
            else -> false
        }
    }

    fun open() {
        frame.isUndecorated = true
        frame.defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
        frame.background = AwtColor.BLACK
        frame.contentPane.background = AwtColor.BLACK
        frame.contentPane.layout = BorderLayout()
        frame.contentPane.add(comp, BorderLayout.CENTER)     // o vídeo ocupa tudo; o VLC mantém a proporção (sem esticar)
        frame.addWindowListener(object : WindowAdapter() { override fun windowClosing(e: WindowEvent) { m.closePlayer() } })
        frame.addComponentListener(object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) { layoutHud() }
            override fun componentMoved(e: ComponentEvent) { layoutHud() }
        })
        val mp = comp.mediaPlayer()
        mp.input().enableMouseInputHandling(false); mp.input().enableKeyInputHandling(false)   // o mouse e as teclas ficam com o app
        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun playing(mediaPlayer: MediaPlayer) { startedFlag = true; mediaPlayer.audio().setVolume(ui.vol) }
            override fun finished(mediaPlayer: MediaPlayer) { endedFlag = true }
            override fun error(mediaPlayer: MediaPlayer) { failedFlag = true }
        })
        surf.addMouseMotionListener(object : MouseMotionAdapter() {
            override fun mouseMoved(e: MouseEvent) { touch() }
            override fun mouseDragged(e: MouseEvent) { touch() }
        })
        surf.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) { touch(); if (e.clickCount >= 2) setFull(!full) else toggle() }
            override fun mouseEntered(e: MouseEvent) { touch() }
        })
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys)
        setFull(true)
        frame.isVisible = true
        frame.toFront(); frame.requestFocus()
        SwingUtilities.invokeLater { layoutHud() }
        startMedia(first = true)
        scope.launch { loop() }
    }

    // ---- tela: cheia (cobre tudo, até a barra de tarefas) ou janela sem bordas na área útil
    private fun setFull(f: Boolean) {
        full = f; ui.full = f
        val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
        frame.isAlwaysOnTop = f
        frame.bounds = if (f) ge.defaultScreenDevice.defaultConfiguration.bounds else ge.maximumWindowBounds
        SwingUtilities.invokeLater { layoutHud() }
        touch()
    }

    private fun layoutHud() {
        try {
            val p = surf.locationOnScreen; val w = surf.width; val h = surf.height
            if (w <= 0 || h <= 0) return
            topWin.setBounds(p.x, p.y, w, TOP_H)
            botWin.setBounds(p.x, p.y + h - BOT_H, w, BOT_H)
        } catch (e: IllegalComponentStateException) { }
    }

    private fun touch() { lastTouch = System.currentTimeMillis() }

    private fun setHud(show: Boolean) {
        if (show == hudShown) return
        hudShown = show
        if (show) layoutHud()
        topWin.isVisible = show; botWin.isVisible = show
        surf.cursor = if (show) Cursor.getDefaultCursor() else blank   // sem controles, o ponteiro some também
        if (!show) frame.requestFocus()
    }

    // ---- reprodução
    private fun startMedia(first: Boolean = false, resumeMs: Long = req.startMs, idx: Int = 0) {
        startedFlag = false; failedFlag = false; endedFlag = false; endHandled = false; qIdx = idx
        val v = req.variants[idx.coerceIn(0, req.variants.lastIndex)]
        val ref = Net.streamRef[v.url] ?: req.url
        val opts = mutableListOf(":http-referrer=$ref", ":http-user-agent=${Net.UA}")
        if (resumeMs > 1500) opts += ":start-time=" + String.format(java.util.Locale.US, "%.1f", resumeMs / 1000.0)
        ui.title = req.title; ui.qCount = req.variants.size; ui.quality = v.height?.let { "${it}p" } ?: "Auto"
        ui.hasNext = m.nextEpisode(req) != null; ui.status = "Carregando o vídeo…"; ui.timeMs = 0; ui.lenMs = 0
        scope.launch(Dispatchers.IO) { try { comp.mediaPlayer().media().play(v.url, *opts.toTypedArray()) } catch (e: Throwable) { failedFlag = true } }
    }

    private fun toggle() { comp.mediaPlayer().controls().setPause(ui.playing) }
    private fun skip(ms: Long) { comp.mediaPlayer().controls().skipTime(ms) }
    private fun setVol(v: Int) { ui.vol = v.coerceIn(0, 120); comp.mediaPlayer().audio().setVolume(ui.vol) }
    private fun toggleMute() { ui.muted = !ui.muted; comp.mediaPlayer().audio().setMute(ui.muted) }
    private fun cycleRate() { val i = rates.indexOf(ui.rate); ui.rate = rates[(i + 1) % rates.size]; comp.mediaPlayer().controls().setRate(ui.rate) }
    private fun cycleQuality() { if (req.variants.size > 1) startMedia(resumeMs = ui.timeMs, idx = (qIdx + 1) % req.variants.size) }

    // ---- próximo episódio sem sair do player (o vídeo seguinte é achado com antecedência)
    private fun prefetch() {
        if (prefetching || nextReq != null) return
        val ep = m.nextEpisode(req) ?: return
        prefetching = true
        scope.launch { try { nextReq = m.resolvePlay(req.book, ep) } catch (e: Exception) { } finally { prefetching = false } }
    }

    private fun playNext() {
        val ep = m.nextEpisode(req) ?: return
        endJob?.cancel()
        scope.launch {
            ui.status = "Carregando o próximo episódio…"
            val r = nextReq ?: try { m.resolvePlay(req.book, ep) } catch (e: Exception) { null }
            if (r == null) { ui.status = "Não achei o vídeo do próximo episódio; abri no navegador."; m.browserOpen(req.book, ep); return@launch }
            m.saveProgress(req, ui.timeMs, ui.lenMs, endedFlag, true)
            req = r; m.playing = r; nextReq = null
            m.noteOpened(r)
            startMedia()
        }
    }

    private fun onEnded() {
        m.saveProgress(req, maxOf(ui.timeMs, ui.lenMs), ui.lenMs, true, true)
        if (m.nextEpisode(req) != null) endJob = scope.launch {
            for (s in 6 downTo 1) { ui.status = "Próximo episódio em ${s}s · ⏭ para ir agora · ✕ para ficar"; delay(1000) }
            playNext()
        } else ui.status = "Fim."
    }

    private suspend fun loop() {
        var tick = 0
        while (scope.isActive) {
            delay(250)
            val st = comp.mediaPlayer().status()
            ui.timeMs = st.time().coerceAtLeast(0L); ui.lenMs = st.length().coerceAtLeast(0L); ui.playing = st.isPlaying
            if (startedFlag && ui.status == "Carregando o vídeo…") ui.status = ""
            if (failedFlag) ui.status = "Não deu para tocar esta versão. Tente outra qualidade (🎞) ou abra no navegador (🌐)."
            tick++
            if (tick % 20 == 0 && ui.lenMs > 0 && startedFlag && !endedFlag) m.saveProgress(req, ui.timeMs, ui.lenMs, false, false)   // a cada ~5 s
            if (startedFlag && tick % 40 == 8) prefetch()
            if (endedFlag && !endHandled) { endHandled = true; onEnded() }
            val idle = System.currentTimeMillis() - lastTouch
            setHud(idle < 3000 || !ui.playing || !startedFlag || failedFlag)   // some após 3 s parado; volta ao mexer o mouse
        }
    }

    fun close() {
        if (closed) return
        closed = true
        val pos = try { comp.mediaPlayer().status().time() } catch (e: Throwable) { 0L }
        val len = try { comp.mediaPlayer().status().length() } catch (e: Throwable) { 0L }
        m.saveProgress(req, pos, len, endedFlag, true)
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys)
        scope.cancel()
        topWin.dispose(); botWin.dispose(); frame.dispose()
        Thread { try { comp.release() } catch (e: Throwable) { } }.start()   // soltar o VLC fora da tela evita travar
    }
}
