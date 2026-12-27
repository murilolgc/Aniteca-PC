package app.aniteca.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.midiahub.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ReadReq(val book: Item, val url: String, val title: String, val ep: Episode?)

/** Leitor de mangá (e de imagens na conta liberada): páginas em coluna, continua de onde parou. */
@Composable fun ReaderScreen(m: Model, r: ReadReq) {
    var pages by remember(r.url) { mutableStateOf<List<String>?>(null) }
    var tries by remember(r.url) { mutableStateOf(0) }
    LaunchedEffect(r.url, tries) {
        pages = null
        pages = withContext(Dispatchers.IO) {
            try {
                val ck = m.cookieFor(r.url)
                if (r.book.kind == Kind.IMAGE && Gate.images) Net.resolveImages(r.url, ck) else Net.resolvePages(r.url, ck)
            } catch (e: Exception) { emptyList() }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ m.closeReader() }) { Text("← Voltar") }
                Text(r.title, Modifier.weight(1f), maxLines = 1)
                TextButton({ openUrl(r.url) }) { Text("Abrir no navegador") }
            }
            val list = pages
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (list.isEmpty()) Column(Modifier.padding(24.dp)) {
                Text("Não consegui ler as páginas.")
                Button({ tries++ }) { Text("Tentar de novo") }
            } else {
                val start = remember(r.url) { m.lib.progress.firstOrNull { it.pageUrl == r.url }?.pageIndex ?: 0 }
                val state = rememberLazyListState(start.coerceIn(0, list.lastIndex))
                val last by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
                LaunchedEffect(state.firstVisibleItemIndex, last) { m.saveReading(r, state.firstVisibleItemIndex, list.size, last >= list.lastIndex) }
                LazyColumn(Modifier.fillMaxSize(), state, horizontalAlignment = Alignment.CenterHorizontally) {
                    items(list.size) { i -> ReaderPage(list[i], r.url) }
                }
            }
        }
    }
}

@Composable private fun ReaderPage(url: String, referer: String) {
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) { bmp = Images.load(url, referer); failed = bmp == null }
    val b = bmp
    if (b != null) Image(b, null, Modifier.widthIn(max = 900.dp).fillMaxWidth(), contentScale = ContentScale.FillWidth)
    else Box(Modifier.fillMaxWidth().height(600.dp), contentAlignment = Alignment.Center) {
        if (failed) Text("Página não carregou") else CircularProgressIndicator()
    }
}
