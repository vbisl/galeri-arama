package tr.galeriarama.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.galeriarama.index.MediaScanner

@Composable
fun PhotoViewer(vm: MainViewModel, ids: List<Long>, start: Int, close: () -> Unit, similar: (Long) -> Unit) {
    val ctx = LocalContext.current
    val pager = rememberPagerState(start) { ids.size }
    val id = ids[pager.currentPage.coerceIn(ids.indices)]
    var indexed by remember { mutableStateOf(true) }
    val tags by produceState<List<String>?>(emptyList(), id) { value = vm.tags(id); indexed = value != null }
    BackHandler(onBack = close)

    // Siyah zeminde sistem çubuklarının simgeleri açık renk olmalı.
    val window = LocalActivity.current?.window
    val dark = isSystemInDarkTheme()
    DisposableEffect(window, dark) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.isAppearanceLightStatusBars = false; bars?.isAppearanceLightNavigationBars = false
        window?.isNavigationBarContrastEnforced = false
        onDispose {
            window?.isNavigationBarContrastEnforced = true
            bars?.isAppearanceLightStatusBars = !dark; bars?.isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) {} // alttaki listeye dokunuş geçmesin
            .safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.Back, "Geri") }
                Text("${pager.currentPage + 1} / ${ids.size}", Modifier.padding(start = 8.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { ids[it] }) { Photo(ids[it]) }
            Text(tags?.let { t -> if (t.isEmpty()) "Etiket yok" else "Etiketler: ${t.joinToString(", ")}" } ?: "Bu fotoğraf henüz indekslenmedi, aramada çıkmaz.",
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = Color(0xFFC9D2CF), minLines = 2)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceEvenly) {
                if (indexed) Action(Icons.Photos, "Benzerleri") { similar(id) }
                Action(Icons.Share, "Paylaş") {
                    ctx.open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, MediaScanner.uri(id))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Fotoğrafı paylaş"))
                }
                Action(Icons.Open, "Galeride aç") {
                    ctx.open(Intent(Intent.ACTION_VIEW).setDataAndType(MediaScanner.uri(id), "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
        }
    }
}

private fun Context.open(i: Intent) {
    try { startActivity(i) } catch (_: ActivityNotFoundException) {
        android.widget.Toast.makeText(this, "Bunu açabilecek bir uygulama yok.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, run: () -> Unit) =
    Column(Modifier.clickable(onClick = run).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Icon(icon, null)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }

@Composable
private fun Photo(id: Long) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, MediaScanner.uri(id))) { d, info, _ ->
                    val scale = 2048f / maxOf(info.size.width, info.size.height)
                    if (scale < 1) d.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
            }.getOrNull()
        }
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun move(z: Float, by: Offset) {
        zoom = z.coerceIn(1f, 5f)
        val x = (zoom - 1) * size.width / 2; val y = (zoom - 1) * size.height / 2
        pan = Offset((pan.x + by.x).coerceIn(-x, x), (pan.y + by.y).coerceIn(-y, y))
    }
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
        .pointerInput(Unit) {
            // Tek parmak yalnızca yakınlaştırılmışken fotoğrafı taşır, yoksa sayfa çevirir.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val e = awaitPointerEvent()
                    if (zoom > 1f || e.changes.count { it.pressed } > 1) {
                        move(zoom * e.calculateZoom(), e.calculatePan())
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { move(if (zoom > 1f) 1f else 2.5f, Offset.Zero) }) }, Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), "Fotoğraf", Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }) } ?: CircularProgressIndicator(color = Color.White)
    }
}
