package tr.galeriarama.ui

import android.graphics.Bitmap
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.galeriarama.index.MediaScanner
import tr.galeriarama.search.Mode

private val examples = listOf("sahilde gün batımı", "kırmızı araba", "uyuyan kedi", "doğum günü pastası", "karlı dağ", "masada pizza")
private val Mode.hint get() = when (this) {
    Mode.HYBRID -> "Etiket ve anlam birlikte"
    Mode.A -> "Yalnızca etiketler, en hızlısı"
    Mode.B -> "Yalnızca cümlenin anlamı"
}

@Composable
fun SearchScreen(vm: MainViewModel, gallery: LazyGridState, pickAlbums: () -> Unit, measure: () -> Unit, view: (List<Long>, Int) -> Unit) {
    val focus = LocalFocusManager.current
    val mode by vm.mode.collectAsStateWithLifecycle()
    val state by vm.search.collectAsStateWithLifecycle()
    val busy by vm.searching.collectAsStateWithLifecycle()
    val idx by vm.indexing.collectAsStateWithLifecycle()
    var typing by remember { mutableStateOf(false) }
    BackHandler(typing && state == null) { focus.clearFocus() }
    val run = { q: String -> focus.clearFocus(); vm.text = q; vm.query(q) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Galeri Arama", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(measure) { Icon(Icons.Chart, "İndeks ve ölçüm") }
        }
        TextField(vm.text, { vm.text = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).onFocusChanged { typing = it.isFocused }, singleLine = true,
            placeholder = { Text("Fotoğrafı anlat") }, shape = CircleShape,
            leadingIcon = { Icon(Icons.Search, null) },
            trailingIcon = { if (vm.text.isNotEmpty()) IconButton({ vm.clearSearch() }) { Icon(Icons.Close, "Aramayı temizle") } },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { run(vm.text) }))
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            AssistChip(pickAlbums, { Text(vm.albums?.let { "${it.size} albüm" } ?: "Tüm galeri") },
                leadingIcon = { Icon(Icons.Folder, null, Modifier.size(18.dp)) }, trailingIcon = { Icon(Icons.Down, null, Modifier.size(18.dp)) })
            ModeChip(mode) { vm.mode.value = it; vm.rerun() }
        }
        if (idx.running) IndexingCard(idx)
        Box(Modifier.fillMaxWidth().height(4.dp)) { if (busy) LinearProgressIndicator(Modifier.fillMaxWidth()) }
        val s = state
        val photos = remember(vm.gallery, vm.albums) { vm.albums.let { a -> vm.gallery?.filter { p -> a == null || p.album in a } } }
        when {
            s != null -> Results(s, mode, { view(s.result.ids, it) }, looser = { vm.query(s.title, loose = true) })
            typing -> Start(vm, run)
            photos == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            photos.isEmpty() -> Text("Bu seçimde fotoğraf yok. Yukarıdan başka bir albüm seç.", Modifier.padding(20.dp))
            else -> PhotoGrid(photos, gallery, PaddingValues(), view)
        }
    }
}

@Composable
private fun ModeChip(mode: Mode, set: (Mode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip({ open = true }, { Text("Yöntem: ${mode.label}") }, trailingIcon = { Icon(Icons.Down, null, Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            Mode.entries.forEach { m ->
                DropdownMenuItem({
                    Column {
                        Text(m.label, color = if (m == mode) MaterialTheme.colorScheme.primary else Color.Unspecified)
                        Text(m.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }, { open = false; set(m) })
            }
        }
    }
}

@Composable
private fun IndexingCard(idx: Indexing) = Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
        if (idx.total == 0) { Text("Galeri taranıyor"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else {
            Row {
                Text("${idx.done} / ${idx.total} fotoğraf işlendi", Modifier.weight(1f))
                idx.secondsLeft?.let { Text(left(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            LinearProgressIndicator({ idx.done.toFloat() / idx.total }, Modifier.fillMaxWidth())
        }
    }
}

fun left(s: Long) = when {
    s < 60 -> "1 dakikadan az"
    s < 3600 -> "yaklaşık ${(s + 30) / 60} dk"
    else -> "yaklaşık ${s / 3600} sa ${s % 3600 / 60} dk"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Start(vm: MainViewModel, run: (String) -> Unit) {
    val count by vm.count.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(8.dp)) {
        Text("$count fotoğraf aranabilir", style = MaterialTheme.typography.titleMedium)
        Text("Aradığın fotoğrafı kendi cümlenle yaz ya da bir örnekle başla.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            examples.forEach { SuggestionChip({ run(it) }, { Text(it) }) }
        }
        if (vm.recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Son aramalar", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ vm.clearRecent() }) { Text("Temizle") }
            }
            vm.recent.forEach { q ->
                Row(Modifier.fillMaxWidth().clickable { run(q) }.padding(vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Icon(Icons.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Results(s: SearchState, mode: Mode, view: (Int) -> Unit, looser: () -> Unit) {
    val ids = s.result.ids
    val canLoosen = s.textQuery && !s.loose && mode != Mode.A
    val grid = rememberLazyGridState()
    LaunchedEffect(s) { grid.scrollToItem(0) }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), grid,
        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(when {
                    ids.isEmpty() -> "Uygun fotoğraf bulunamadı"
                    s.textQuery -> "${ids.size} fotoğraf bulundu"
                    else -> "${s.title}: ${ids.size}"
                }, style = MaterialTheme.typography.titleMedium)
                Text(buildString {
                    append("%.0f ms".format(s.result.timing.total))
                    if (s.result.concepts.isNotEmpty()) append(", eşleşen etiketler: ${s.result.concepts.joinToString(", ")}")
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ids.isEmpty()) Text(
                    if (mode == Mode.A) "Yol A yalnızca etiketlere bakar. Hibrit ya da Yol B ile dene." else "Başka sözcüklerle anlatmayı dene.",
                    Modifier.padding(top = 12.dp))
            }
        }
        itemsIndexed(ids, key = { _, id -> id }) { i, id -> Thumb(id, Modifier.clickable { view(i) }) }
        if (canLoosen) item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) {
                OutlinedButton(looser) { Text("Daha az benzeyenleri de göster") }
            }
        }
    }
}

val thumbs = LruCache<Long, Bitmap>(300)
/** Hızlı kaydırmada yüzlerce çözme işinin birikmesini önler. */
private val thumbLoader = Dispatchers.IO.limitedParallelism(6)

@Composable
fun Thumb(id: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState(thumbs[id], id) {
        if (value == null) value = withContext(thumbLoader) {
            runCatching { ctx.contentResolver.loadThumbnail(MediaScanner.uri(id), Size(320, 320), null) }.getOrNull()
        }?.also { thumbs.put(id, it) }
    }
    Box(modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        bmp?.let { Image(it.asImageBitmap(), "Fotoğraf", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
