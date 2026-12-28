package tr.galeriarama.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject

@Composable
fun MeasureScreen(vm: MainViewModel, back: () -> Unit) {
    val ctx = LocalContext.current
    val count by vm.count.collectAsStateWithLifecycle()
    val idx by vm.indexing.collectAsStateWithLifecycle()
    val step by vm.benchStep.collectAsStateWithLifecycle()
    val file by vm.benchFile.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.Back, "Geri") }
            Text("İndeks ve ölçüm", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            Section("İndeks") {
                Value("Aranabilir fotoğraf", "$count")
                if (idx.running) {
                    Value("İşlenen", "${idx.done} / ${idx.total}")
                    idx.secondsLeft?.let { Value("Kalan süre", left(it)) }
                    OutlinedButton({ vm.stopIndexing() }) { Text("Durdur") }
                } else Button({ vm.startIndexing() }) { Text("Yeni fotoğrafları indeksle") }
            }
            Section("Ölçüm") {
                Text("Yaklaşık bir dakika sürer. İndeksleme bitince, telefon şarjda değilken ve uçak modundayken başlat.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (step != null) {
                    Text(step!!)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    OutlinedButton({ vm.stopBenchmark() }) { Text("Durdur") }
                } else Button({ vm.benchmark() }, enabled = !idx.running && count > 0) { Text("Ölçümü başlat") }
            }
            val raw = remember(file) { file?.let { f -> runCatching { f.readText() }.getOrNull() } }
            val json = remember(raw) { raw?.let { runCatching { JSONObject(it) }.getOrNull() } }
            if (raw != null && json != null) Report(json, raw) { shareText(ctx, "Ölçümü gönder", raw) }
        }
    }
}

@Composable
private fun Report(j: JSONObject, raw: String, share: () -> Unit) {
    var all by remember(raw) { mutableStateOf(false) }
    fun n(o: JSONObject?, k: String, unit: String, digits: Int = 1) = o?.optDouble(k)?.takeIf { !it.isNaN() }?.let { "%.${digits}f $unit".format(it) } ?: "yok"
    Section("Son ölçüm") {
        Value("Cihaz", j.optString("cihaz"))
        Value("Tarih", j.optString("tarih").take(16).replace('T', ' '))
        Heading("Arama süresi (ortanca, en yavaş %5)")
        for ((k, name) in listOf("hibrit" to "Hibrit", "yol_a" to "Yol A", "yol_b" to "Yol B")) j.optJSONObject(k).let {
            Value(name, "${n(it, "p50_ms", "ms")}, ${n(it, "p95_ms", "ms")}")
        }
        val run = j.optJSONObject("en_buyuk_indeksleme") ?: j.optJSONObject("son_indeksleme")
        if (run != null) {
            Heading("İndeksleme")
            Value("Fotoğraf", run.optString("fotograf"))
            Value("Süre", n(run, "sure_s", "sn", 0))
            Value("Hız", n(run, "fotograf_per_s", "fotoğraf/sn"))
        }
        Heading("Boyut")
        Value("İndeks", "%.2f MB".format(j.optLong("indeks_bayt") / 1048576.0))
        Value("Modeller", "%.0f MB".format(j.optDouble("metin_modeli_mb") + j.optDouble("goruntu_modeli_mb")))
        val e7 = j.optJSONObject("e7")
        Value("Aramada görüntü modeli", if (e7?.optInt("sorgularda_goruntu_modeli_cagrisi", -1) == 0) "Çalışmadı" else "Çalıştı")
        Button(share) { Text("Sonucu paylaş") }
        TextButton({ all = !all }) { Text(if (all) "Ham veriyi gizle" else "Ham veriyi göster") }
        if (all) Text(raw, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun Heading(t: String) =
    Text(t, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Value(name: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value)
}
