package tr.galeriarama.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.galeriarama.index.GalleryPhoto
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthName = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("tr"))

/** Fotoğrafların aya göre bölünmüş ızgarası. Yalnızca MediaStore'a dayanır, indekslemeyi beklemez. */
@Composable
fun PhotoGrid(photos: List<GalleryPhoto>, grid: LazyGridState, bottom: PaddingValues, view: (List<Long>, Int) -> Unit) {
    val months by produceState<List<Pair<YearMonth, List<IndexedValue<GalleryPhoto>>>>>(emptyList(), photos) {
        value = withContext(Dispatchers.Default) {
            val zone = ZoneId.systemDefault()
            photos.withIndex().groupBy { YearMonth.from(Instant.ofEpochMilli(it.value.taken).atZone(zone)) }.toList()
        }
    }
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), grid, contentPadding = bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((month, list) in months) {
            item("$month", { GridItemSpan(maxLineSpan) }, "ay") {
                Text(monthName.format(month), Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            items(list, { it.value.id }, contentType = { "foto" }) { p ->
                Thumb(p.value.id, Modifier.clickable { view(photos.map { it.id }, p.index) })
            }
        }
    }
}

@Composable
fun AlbumsScreen(vm: MainViewModel, open: String?, setOpen: (String?) -> Unit, view: (List<Long>, Int) -> Unit, searchIn: (String) -> Unit) {
    val all = vm.gallery
    val albums = remember(all) { all.orEmpty().groupBy { it.album }.values.sortedByDescending { it.size } }
    val shown = albums.firstOrNull { it[0].album == open }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        if (shown != null) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ setOpen(null) }) { Icon(Icons.Back, "Geri") }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(shown[0].albumName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${shown.size} fotoğraf", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton({ searchIn(shown[0].album) }) { Text("Bu albümde ara") }
            }
            key(open) { PhotoGrid(shown, androidx.compose.foundation.lazy.grid.rememberLazyGridState(), PaddingValues(), view) }
        } else {
            Text("Albümler", Modifier.padding(start = 20.dp, top = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(albums, { it[0].album }) { a ->
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { setOpen(a[0].album) }) {
                        Thumb(a[0].id, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
                        Text(a[0].albumName, Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.size}", Modifier.padding(start = 4.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
