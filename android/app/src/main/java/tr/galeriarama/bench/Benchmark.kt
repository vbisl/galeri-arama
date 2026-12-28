package tr.galeriarama.bench

import android.app.ActivityManager
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tr.galeriarama.App
import tr.galeriarama.data.DIM
import tr.galeriarama.data.VectorStore
import tr.galeriarama.data.l2
import tr.galeriarama.index.ImageEncoder
import tr.galeriarama.search.Mode
import tr.galeriarama.search.VectorSearcher
import java.io.File
import java.util.Random
import kotlin.math.sqrt

/** Cihaz ölçümleri: öz sınama (E1), sorgu gecikmesi ve ölçeklenme (E5), son indeksleme (E6), sayaç kanıtı (E7). */
class Benchmark(private val app: App, private val say: (String) -> Unit) {
    private val queries = listOf("sahilde gün batımı", "kırmızı araba", "uyuyan kedi", "karlı dağ", "doğum günü pastası",
        "ders notları", "gece şehir ışıkları", "arkadaşlarla yemek", "ekran görüntüsü", "ormanda yürüyen insanlar")

    suspend fun run(): File = withContext(Dispatchers.Default) {
        val out = JSONObject()
            .put("cihaz", "${Build.MANUFACTURER} ${Build.MODEL}").put("soc", soc())
            .put("android", Build.VERSION.RELEASE).put("cekirdek", Runtime.getRuntime().availableProcessors())
            .put("ram_mb", ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem / 1048576)
            .put("apk_mb", File(app.applicationInfo.sourceDir).length() / 1048576.0)
            .put("metin_modeli_mb", assetMb("text_encoder.onnx")).put("goruntu_modeli_mb", assetMb("image_encoder.onnx"))
            .put("model_surumu", App.MODEL_VERSION)
            .put("tarih", java.time.LocalDateTime.now().toString())
        out.put("fotograf_sayisi", app.db.dao().photos().size).put("indeks_bayt", app.vectors.bytes)
            .put("aranan_fotograf", app.visible.value?.let { v -> app.db.dao().photos().count { it.id in v } } ?: JSONObject.NULL)
            .put("son_indeksleme", app.lastIndexRun() ?: JSONObject.NULL)
            .put("en_buyuk_indeksleme", app.biggestIndexRun() ?: JSONObject.NULL)

        val opened = ImageEncoder.opened.get(); val runs = ImageEncoder.runs.get()
        val e = app.search
        val pss = JSONObject()

        say("Yol A ölçülüyor")
        e.text.release()
        pss.put("model_yokken_mb", pssMb())
        out.put("yol_a", latency(Mode.A))
        out.put("yol_a_sonunda_metin_modeli_yuklu", e.text.loaded)

        say("Yol B soğuk başlangıç")
        val s = SystemClock.elapsedRealtimeNanos()
        e.search(queries[0], Mode.B)
        out.put("yol_b_soguk_ms", (SystemClock.elapsedRealtimeNanos() - s) / 1e6)
        say("Yol B ölçülüyor"); out.put("yol_b", latency(Mode.B))
        say("Hibrit ölçülüyor"); out.put("hibrit", latency(Mode.HYBRID))
        pss.put("metin_modeli_yukluyken_mb", pssMb())
        out.put("pss", pss)

        out.put("e7", JSONObject().put("sorgularda_goruntu_modeli_acilisi", ImageEncoder.opened.get() - opened)
            .put("sorgularda_goruntu_modeli_cagrisi", ImageEncoder.runs.get() - runs))

        say("PC ile karşılaştırılıyor"); out.put("oz_sinama", parity())
        say("Ölçeklenme ölçülüyor"); out.put("olceklenme", scaling())

        File(app.cacheDir, "olcum").apply { mkdirs() }
            .resolve("olcum-${System.currentTimeMillis() / 1000}.json").apply { writeText(out.toString(2)) }
    }

    /** 10 ısınma + 100 sorgu x 3 tekrar */
    private suspend fun latency(mode: Mode): JSONObject {
        repeat(10) { app.search.search(queries[it % queries.size], mode) }
        val total = ArrayList<Double>()
        val steps = LinkedHashMap<String, ArrayList<Double>>()
        repeat(300) {
            currentCoroutineContext().ensureActive() // Durdur düğmesi; süre ölçümünün dışında
            val t = app.search.search(queries[it % queries.size], mode).timing
            total += t.total
            t.steps.forEach { (n, v) -> steps.getOrPut(n) { ArrayList() } += v }
        }
        return stats(total).put("adimlar_medyan_ms", JSONObject().apply { steps.forEach { (n, v) -> put(n, v.sorted()[v.size / 2]) } })
    }

    private fun stats(x: List<Double>): JSONObject {
        val s = x.sorted(); val mean = x.average()
        fun p(q: Double) = s[(q * (s.size - 1)).toInt()]
        return JSONObject().put("n", x.size).put("p50_ms", p(.5)).put("p95_ms", p(.95)).put("p99_ms", p(.99))
            .put("std_ms", sqrt(x.sumOf { (it - mean) * (it - mean) } / x.size))
    }

    private suspend fun parity(): JSONArray {
        val ref = JSONArray(app.assets.open("parity.json").bufferedReader().use { it.readText() })
        return JSONArray().apply {
            for (i in 0 until ref.length()) {
                currentCoroutineContext().ensureActive()
                val o = ref.getJSONObject(i)
                val ids = app.search.text.tokenizer.encode(o.getString("text"))
                val want = o.getJSONArray("ids"); val emb = o.getJSONArray("emb")
                val v = app.search.text.encode(o.getString("text"))
                put(JSONObject().put("istem", o.getString("text"))
                    .put("token_ayni", ids.size == want.length() && ids.indices.all { ids[it] == want.getLong(it) })
                    .put("kosinus_pc_fp32", (0 until DIM).sumOf { (v[it] * emb.getDouble(it)) }))
            }
        }
    }

    /** Sentetik rastgele vektörlerle benzerlik + top-K; galeri boyutundan bağımsız ölçek ölçümü. */
    private suspend fun scaling(): JSONArray {
        val f = File(app.cacheDir, "sentetik.f16")
        val store = VectorStore(f).apply { clear() }
        val rnd = Random(1)
        try {
        f.outputStream().buffered().use { o ->
            val buf = java.nio.ByteBuffer.allocate(VectorStore.BYTES).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            repeat(50_000) {
                if (it % 500 == 0) currentCoroutineContext().ensureActive()
                buf.clear()
                for (x in l2(FloatArray(DIM) { rnd.nextGaussian().toFloat() })) buf.putShort(tr.galeriarama.data.Half.encode(x))
                o.write(buf.array())
            }
        }
        val q = l2(FloatArray(DIM) { rnd.nextGaussian().toFloat() })
        val view = store.view()
        return JSONArray().apply {
            for (n in intArrayOf(1_000, 5_000, 10_000, 50_000)) {
                currentCoroutineContext().ensureActive()
                val rows = IntArray(n) { it }
                val x = ArrayList<Double>()
                repeat(60) {
                    val s = SystemClock.elapsedRealtimeNanos()
                    VectorSearcher.topK(VectorSearcher.scores(q, view, rows), 200)
                    if (it >= 10) x += (SystemClock.elapsedRealtimeNanos() - s) / 1e6
                }
                put(stats(x).put("vektor", n))
            }
        }
        } finally { store.clear() }
    }

    private fun assetMb(n: String) = app.assets.openFd(n).use { it.length / 1048576.0 }

    private fun pssMb(): Double { System.gc(); return Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024.0 }

    private fun soc() = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
}
