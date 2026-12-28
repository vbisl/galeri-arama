package tr.galeriarama

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.system.Os
import androidx.core.content.edit
import androidx.room.Room
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import tr.galeriarama.data.Db
import tr.galeriarama.data.VectorStore
import tr.galeriarama.index.MediaScanner
import tr.galeriarama.index.ZeroShotTagger
import tr.galeriarama.search.SearchEngine
import tr.galeriarama.search.TextEncoder
import tr.galeriarama.text.ConceptLexicon
import java.io.File

class App : Application() {
    private val errorFile by lazy { File(filesDir, "hata.txt") }

    /** Son hata: telefon bilgisayara bağlanamadığı için hata kaydı ekranda gösterilip paylaşılır. */
    val lastError = MutableStateFlow<String?>(null)

    /** ONNX Runtime yüklenmeden önce telemetri kapatılır; ortam değişkeni yalnızca açılıştan önce okunur. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
    }

    override fun onCreate() {
        super.onCreate()
        lastError.value = errorFile.takeIf { it.exists() }?.readText() ?: nativeCrash()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { reportError(e) }; old?.uncaughtException(t, e) }
    }

    fun reportError(e: Throwable) { e.stackTraceToString().take(6000).let { errorFile.writeText(it); lastError.value = it } }
    fun dismissError() { errorFile.delete(); lastError.value = null }

    /** Java istisnası bırakmayan ölümler (yerel çökme, bellek yetersizliği); her kayıt bir kez gösterilir. */
    private fun nativeCrash(): String? {
        val x = getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return null
        if (x.timestamp <= prefs.getLong("exitSeen", 0)) return null
        prefs.edit { putLong("exitSeen", x.timestamp) }
        val bad = setOf(ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_ANR)
        return if (x.reason in bad) "Çıkış nedeni ${x.reason}: ${x.description}, PSS ${x.pss / 1024} MB" else null
    }

    private val prefs by lazy { getSharedPreferences("indeks", MODE_PRIVATE) }

    /** Taranacak albümlerin kimlikleri; null = tüm galeri. */
    var albums: Set<String>?
        get() = prefs.getStringSet("albums", null)?.toSet()
        private set(v) = prefs.edit { putStringSet("albums", v) }
    val albumsChosen get() = prefs.getBoolean("albumsChosen", false)

    /** Seçili albümlerdeki fotoğraflar; null = kısıt yok. */
    val visible = MutableStateFlow<Set<Long>?>(null)
    @Volatile private var visibleReady = false

    fun chooseAlbums(ids: Set<String>?) {
        albums = ids
        prefs.edit { putBoolean("albumsChosen", true) }
        refreshVisible()
    }

    fun refreshVisible(gallery: Map<Long, MediaScanner.Entry>? = null) {
        val a = albums
        visible.value = a?.let { (gallery ?: MediaScanner(contentResolver).scan()).filterValues { e -> e.album in it }.keys.toHashSet() }
        visibleReady = true
        search.invalidate()
    }

    val db by lazy { Room.databaseBuilder(this, Db::class.java, "indeks.db").build() }
    val vectors by lazy { VectorStore(File(filesDir, "vektorler.f16")) }
    val tagger by lazy { ZeroShotTagger(assets.open("concept_emb.bin").use { it.readBytes() }) }
    val search by lazy {
        val lexicon = assets.open("concepts.tsv").bufferedReader().use { ConceptLexicon(it.readText().splitToSequence('\n')) }
        SearchEngine(db.dao(), vectors, lexicon, TextEncoder(assets)) { if (!visibleReady) refreshVisible(); visible.value }
    }

    /** Model ya da sözlük değiştiyse eski vektör ve etiketler geçersizdir. */
    suspend fun ensureModelVersion() {
        if (prefs.getInt("modelVersion", 0) == MODEL_VERSION) return
        clearIndex()
        prefs.edit { putInt("modelVersion", MODEL_VERSION) }
    }

    suspend fun clearIndex() { db.dao().clear(); vectors.clear(); search.invalidate(); prefs.edit { remove("run"); remove("bigRun") } }

    /** Küçük artımlı çalışmalar, hız ölçümü için asıl kaynak olan en büyük çalışmayı ezmez. */
    fun saveIndexRun(j: JSONObject) {
        val big = biggestIndexRun()
        prefs.edit {
            putString("run", j.toString())
            putString("bigRun", (if (big == null || j.getInt("fotograf") >= big.getInt("fotograf")) j else big).toString())
        }
    }
    fun biggestIndexRun(): JSONObject? = prefs.getString("bigRun", null)?.let { JSONObject(it) } ?: lastIndexRun()
    fun lastIndexRun(): JSONObject? = prefs.getString("run", null)?.let { JSONObject(it) }

    /** 1: CLIP ViT-B/32 + çok dilli DistilmBERT, 2: SigLIP 2 base/16-224 */
    companion object { const val MODEL_VERSION = 2 }
}
