package tr.galeriarama.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.galeriarama.index.Album

@Composable
fun AlbumDialog(vm: MainViewModel, close: () -> Unit) {
    val list by produceState<List<Album>?>(null) { value = vm.allAlbums() }
    var sel by remember { mutableStateOf(vm.albums) }
    val first = !vm.albumsChosen
    AlertDialog({ if (!first) close() }, title = { Text("Hangi albümler taransın?") },
        text = {
            val l = list
            if (l == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LazyColumn {
                item { AlbumRow("Tüm galeri", l.sumOf { it.count }, null, sel == null) { sel = if (sel == null) emptySet() else null } }
                items(l, key = { it.id }) { a ->
                    AlbumRow(a.name, a.count, a.cover, sel?.contains(a.id) == true) {
                        val s = sel.orEmpty()
                        sel = if (a.id in s) s - a.id else s + a.id
                    }
                }
            }
        },
        confirmButton = { TextButton({ vm.chooseAlbums(sel); close() }, enabled = list != null && sel?.isEmpty() != true) { Text("Tara") } },
        dismissButton = { if (!first) TextButton(close) { Text("Vazgeç") } })
}

@Composable
private fun AlbumRow(name: String, count: Int, cover: Long?, on: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { toggle() }.padding(vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val box = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
        if (cover != null) Thumb(cover, box)
        else Box(box, Alignment.Center) { Icon(Icons.Photos, null, tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count fotoğraf", style = MaterialTheme.typography.bodySmall)
        }
        Checkbox(on, null)
    }
}
