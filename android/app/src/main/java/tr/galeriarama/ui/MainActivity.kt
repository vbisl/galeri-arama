package tr.galeriarama.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GaleriTheme { Surface(Modifier.fillMaxSize()) { Main(vm) } }
        }
    }
}

private val PHOTO_PERMISSION =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

fun shareText(ctx: Context, title: String, text: String) = ctx.startActivity(
    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))

@Composable
private fun Main(vm: MainViewModel) {
    val ctx = LocalContext.current
    fun granted() = ctx.checkSelfPermission(PHOTO_PERMISSION) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 &&
            ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
    var ok by remember { mutableStateOf(granted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ok = granted()
        if (ok) { vm.reloadGallery(); vm.startIndexing() }
    }
    // İzin varsa her açılışta artımlı eşitleme: yalnızca yeni/değişen fotoğraflar işlenir.
    LaunchedEffect(Unit) { if (ok) vm.startIndexing() }

    val error by vm.error.collectAsStateWithLifecycle()
    error?.let { AlertDialog({ vm.error.value = null }, { TextButton({ vm.error.value = null }) { Text("Tamam") } }, text = { Text(it) }) }

    val crash by vm.crash.collectAsStateWithLifecycle()
    crash?.let { c ->
        AlertDialog({ vm.dismissCrash() }, title = { Text("Bir hata oluştu") },
            text = { Text(c.take(400)) },
            confirmButton = { TextButton({ shareText(ctx, "Hata kaydını gönder", c); vm.dismissCrash() }) { Text("Hata kaydını paylaş") } },
            dismissButton = { TextButton({ vm.dismissCrash() }) { Text("Kapat") } })
    }

    if (!ok) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Icon(Icons.Photos, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Fotoğraflarını Türkçe ara", style = MaterialTheme.typography.headlineMedium)
            Text("Uygulama fotoğraflarını telefonunda bir kez analiz eder. İnternet izni yoktur, hiçbir fotoğraf telefondan çıkmaz.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({
                ask.launch(buildList {
                    add(PHOTO_PERMISSION)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                }.toTypedArray())
            }) { Text("Fotoğraflara izin ver") }
        }
    } else Home(vm)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Home(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var album by rememberSaveable { mutableStateOf<String?>(null) }
    var measuring by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val state by vm.search.collectAsStateWithLifecycle()
    val grid = rememberLazyGridState()
    val view = { ids: List<Long>, i: Int -> vm.viewer = ids to i }

    Box(Modifier.fillMaxSize()) {
        if (measuring) {
            BackHandler { measuring = false }
            MeasureScreen(vm) { measuring = false }
        } else Column {
            Box(Modifier.weight(1f)) {
                // Arama sonucu her sekmenin üstünde açılır; geri dönünce kalınan albüm yerinde durur.
                if (state != null || tab == 0) {
                    BackHandler(state != null) { vm.back() }
                    SearchScreen(vm, grid, pickAlbums = { picking = true }, measure = { measuring = true }, view)
                } else {
                    BackHandler { if (album != null) album = null else tab = 0 }
                    AlbumsScreen(vm, album, { album = it }, view) { vm.chooseAlbums(setOf(it)); album = null; tab = 0 }
                }
            }
            if (state == null && !WindowInsets.isImeVisible) NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Photos, null) }, label = { Text("Fotoğraflar") })
                NavigationBarItem(tab == 1, { if (tab == 1) album = null; tab = 1 }, { Icon(Icons.Folder, null) }, label = { Text("Albümler") })
            }
        }
        vm.viewer?.let { (ids, i) ->
            PhotoViewer(vm, ids, i, close = { vm.viewer = null }) { vm.viewer = null; vm.similar(it) }
        }
    }
    if (picking || !vm.albumsChosen) AlbumDialog(vm) { picking = false }
}
