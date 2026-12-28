package tr.galeriarama.ui

import android.app.Application
import android.database.ContentObserver
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.galeriarama.App
import tr.galeriarama.bench.Benchmark
import tr.galeriarama.index.Album
import tr.galeriarama.index.GalleryPhoto
import tr.galeriarama.index.IndexingWorker
import tr.galeriarama.index.MediaScanner
import tr.galeriarama.search.Mode
import tr.galeriarama.search.SearchResult
import java.io.File
import java.util.UUID

class SearchState(val title: String, val result: SearchResult, val loose: Boolean = false, val textQuery: Boolean = false, val previous: SearchState? = null)
class Indexing(val running: Boolean, val done: Int, val total: Int, val secondsLeft: Long? = null)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val crash = app.lastError
    fun dismissCrash() = app.dismissError()
    /** Akış değil Compose durumu: hızlı yazarken harf kaybolmaması için eşzamanlı güncellenir. */
    var text by mutableStateOf("")
    val mode = MutableStateFlow(Mode.HYBRID)
    val search = MutableStateFlow<SearchState?>(null)
    val searching = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val benchStep = MutableStateFlow<String?>(null)
    val benchFile = MutableStateFlow(File(app.cacheDir, "olcum").listFiles()?.maxByOrNull { it.name })
    private var job: Job? = null

    private var runId: UUID? = null; private var runDone = 0; private var runStart = 0L // kalan süre tahmini için

    val count = combine(app.db.dao().ids().conflate(), app.visible) { ids, v -> if (v == null) ids.size else ids.count { it in v } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val indexing = WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(IndexingWorker.TAG).map { l ->
        val w = l.lastOrNull()
        val done = w?.progress?.getInt(IndexingWorker.DONE, 0) ?: 0
        val total = w?.progress?.getInt(IndexingWorker.TOTAL, 0) ?: 0
        val now = SystemClock.elapsedRealtime()
        if (w?.id != runId || done < runDone) { runId = w?.id; runDone = done; runStart = now }
        val left = if (done - runDone >= 24) (now - runStart) * (total - done) / (done - runDone) / 1000 else null
        Indexing(w?.state == WorkInfo.State.RUNNING || w?.state == WorkInfo.State.ENQUEUED, done, total, left)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Indexing(false, 0, 0))

    var albumsChosen by mutableStateOf(app.albumsChosen)
        private set
    var albums by mutableStateOf(app.albums)
        private set

    /** Telefondaki bütün fotoğraflar; null = okunuyor. Fotoğraf eklenip silindikçe yenilenir. */
    var gallery by mutableStateOf<List<GalleryPhoto>?>(null)
        private set
    private val reload = MutableStateFlow(0)
    private val observer = object : ContentObserver(null) { override fun onChange(self: Boolean) { reload.update { it + 1 } } }
    init {
        app.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        viewModelScope.launch {
            reload.collectLatest {
                if (gallery != null) delay(700)
                gallery = withContext(Dispatchers.IO) { MediaScanner(app.contentResolver).photos() }
            }
        }
    }
    fun reloadGallery() { reload.update { it + 1 } }
    override fun onCleared() = app.contentResolver.unregisterContentObserver(observer)

    /** Tam ekran açık fotoğraf: gezilen liste ve sıra */
    var viewer by mutableStateOf<Pair<List<Long>, Int>?>(null)

    suspend fun allAlbums(): List<Album> = withContext(Dispatchers.IO) { MediaScanner(app.contentResolver).albums() }

    fun chooseAlbums(ids: Set<String>?) {
        albums = ids; albumsChosen = true
        viewModelScope.launch(Dispatchers.Default) {
            app.chooseAlbums(ids)
            IndexingWorker.start(app, restart = true)
            search.value?.let { if (it.textQuery) query(it.title, it.loose) else search.value = null }
        }
    }

    /** İlk açılışta önce albüm sorulur; seçim yapılmadan tarama başlamaz. */
    fun startIndexing() { if (albumsChosen) IndexingWorker.start(app) }
    fun stopIndexing() { IndexingWorker.stop(app) }

    fun query(q: String, loose: Boolean = false) {
        if (q.isBlank()) return
        remember(q.trim())
        launch { SearchState(q.trim(), app.search.search(q, mode.value, loose), loose, true) }
    }
    fun similar(id: Long) = search.value.let { p -> launch { SearchState("Benzer fotoğraflar", app.search.similar(id), previous = p) } }

    fun clearSearch() { job?.cancel(); text = ""; search.value = null }
    /** Yöntem değişince ekrandaki aramayı yineler. */
    fun rerun() { search.value?.let { if (it.textQuery) query(it.title, it.loose) } }

    /** Geri: benzerlerden önceki sonuca, sonuçtan başlangıç ekranına. */
    fun back() {
        job?.cancel()
        search.value = search.value?.previous.also { text = it?.title?.takeIf { _ -> it.textQuery } ?: "" }
    }

    private val history = app.getSharedPreferences("aramalar", Application.MODE_PRIVATE)
    var recent by mutableStateOf(history.getString("son", "").orEmpty().lines().filter { it.isNotEmpty() })
        private set
    private fun remember(q: String) = saveRecent((listOf(q) + (recent - q)).take(6))
    fun clearRecent() = saveRecent(emptyList())
    private fun saveRecent(l: List<String>) { recent = l; history.edit { putString("son", l.joinToString("\n")) } }

    /** null: fotoğraf henüz indekslenmedi */
    suspend fun tags(id: Long): List<String>? = if (app.search.isIndexed(id)) app.search.tagsOf(id) else null

    private fun launch(f: suspend () -> SearchState) {
        job?.cancel()
        job = viewModelScope.launch(Dispatchers.Default) { guarded(searching) { search.value = f() } }
    }

    private var benchJob: Job? = null
    /** Yarım kalan ölçüm kaydedilmez, önceki sonuç ekranda kalır. */
    fun stopBenchmark() { benchStep.value = "Durduruluyor"; benchJob?.cancel() }

    fun benchmark() {
        if (benchStep.value != null) return
        benchStep.value = "Başlıyor"
        thumbs.evictAll() // küçük resimler bellek ölçümüne karışmasın
        benchJob = viewModelScope.launch(Dispatchers.Default) {
            try { benchFile.value = Benchmark(app) { benchStep.value = it }.run() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "Ölçüm tamamlanamadı: ${e.message}" }
            finally { benchStep.value = null }
        }
    }

    private suspend fun guarded(flag: MutableStateFlow<Boolean>, f: suspend () -> Unit) {
        flag.value = true
        try { f() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = "Arama tamamlanamadı: ${e.message}" }
        finally { flag.value = false }
    }
}
