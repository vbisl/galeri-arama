package tr.galeriarama.search

import android.os.SystemClock
import android.os.Trace
import tr.galeriarama.data.IndexDao
import tr.galeriarama.data.Tags
import tr.galeriarama.data.VectorStore
import tr.galeriarama.text.ConceptLexicon
import tr.galeriarama.text.TurkishQueryNormalizer

enum class Mode(val label: String) { HYBRID("Hibrit"), A("Yol A"), B("Yol B") }

/** ms cinsinden adım süreleri */
class Timing(val steps: Map<String, Double>) { val total get() = steps.values.sum() }
class SearchResult(val ids: List<Long>, val concepts: List<String>, val timing: Timing)

/** Sorgu alt sistemi. `index` paketine bağımlı değildir: burada görüntü modeli açılamaz. */
class SearchEngine(
    private val dao: IndexDao,
    private val vectors: VectorStore,
    val lexicon: ConceptLexicon,
    val text: TextEncoder,
    /** Aramanın kısıtlandığı fotoğraflar (seçili albümler); null = hepsi. */
    private val visible: suspend () -> Set<Long>? = { null },
) {
    private class Snapshot(val ids: LongArray, val rows: IntArray)
    @Volatile private var snap: Snapshot? = null

    fun invalidate() { snap = null }

    private suspend fun snapshot(): Snapshot = snap ?: visible().let { v -> dao.photos().filter { v == null || it.id in v } }.let { p ->
        Snapshot(LongArray(p.size) { p[it].id }, IntArray(p.size) { p[it].vecRow }).also { snap = it }
    }

    suspend fun search(query: String, mode: Mode, loose: Boolean = false, k: Int = 300): SearchResult {
        val t = LinkedHashMap<String, Double>()
        val norm = step(t, "normalize") { TurkishQueryNormalizer.normalize(query) }
        if (norm.isEmpty()) return SearchResult(emptyList(), emptyList(), Timing(t))
        val s = snapshot()
        val min = if (loose) LOOSE_SCORE else MIN_SCORE

        var matches = emptyList<ConceptLexicon.Match>()
        val a: List<Long> = if (mode == Mode.B) emptyList() else {
            matches = step(t, "conceptMatch") { lexicon.match(norm) }
            val hits = mark(t, "fts") { if (matches.isEmpty()) emptyList() else dao.search(ftsQuery(matches)) }
            val v = visible()
            step(t, "rankA") { rankA(if (v == null) hits else hits.filter { it.rowid in v }, matches).take(k) }
        }
        var agree = a // Hibrit'te etiket, istemin bütününe hiç benzemeyen fotoğrafı getiremez
        val b: List<Long> = if (mode == Mode.A) emptyList() else {
            val q = step(t, "textEncode") { text.encode(norm) }
            val sc = step(t, "similarity") { VectorSearcher.scores(q, vectors.view(), s.rows) }
            if (a.isNotEmpty()) step(t, "filterA") {
                val near = HashSet<Long>()
                for (i in sc.indices) if (sc[i] >= LOOSE_SCORE) near += s.ids[i]
                agree = a.filter { it in near }
            }
            step(t, "topK") { VectorSearcher.topK(sc, k).filter { sc[it] >= min }.map { s.ids[it] } }
        }
        val ids = when (mode) {
            Mode.A -> a
            Mode.B -> b
            Mode.HYBRID -> step(t, "fusion") { ResultFusion.rrf(listOf(agree, b), listOf(WEIGHT_A, 1.0)) }
        }
        return SearchResult(ids.take(k), matches.map { it.words }, Timing(t))
    }

    companion object {
        /** ml/results/e3_esik_ve_fuzyon.json: eşiğin altındaki fotoğraf gösterilmez. */
        const val MIN_SCORE = 0.075f
        const val LOOSE_SCORE = 0.05f
        const val WEIGHT_A = 0.5
    }

    /** Kayıtlı vektörle arama: hiçbir model çalışmaz. */
    suspend fun similar(id: Long, k: Int = 60): SearchResult {
        val t = LinkedHashMap<String, Double>()
        val p = dao.photo(id) ?: return SearchResult(emptyList(), emptyList(), Timing(t))
        val s = snapshot()
        val sc = step(t, "similarity") { VectorSearcher.scores(vectors.get(p.vecRow), vectors.view(), s.rows) }
        val ids = step(t, "topK") { VectorSearcher.topK(sc, k).map { s.ids[it] } }
        return SearchResult(ids, emptyList(), Timing(t))
    }

    suspend fun isIndexed(id: Long) = dao.photo(id) != null

    suspend fun tagsOf(id: Long): List<String> = dao.tags(id)?.let { keys(it).map { k -> lexicon.concepts[k].name } }.orEmpty()

    private fun ftsQuery(m: List<ConceptLexicon.Match>) = m.flatMap { it.conceptIds }.distinct().joinToString(" OR ") { "k$it" }
    private fun keys(t: Tags) = t.keys.split(' ').filter { it.isNotEmpty() }.map { it.drop(1).toInt() }

    /** Daha çok kavram grubu tutan önce; eşitlikte etiketin sırası (1. etiket > 8. etiket). */
    private fun rankA(hits: List<Tags>, m: List<ConceptLexicon.Match>): List<Long> = hits.map { h ->
        val pos = keys(h)
        val parts = m.map { g -> g.conceptIds.minOf { c -> pos.indexOf(c).let { if (it < 0) 99 else it } } }
        val found = parts.filter { it < 99 }
        h.rowid to found.size + found.sumOf { 1.0 / (it + 1) } / (m.size + 1)
    }.sortedByDescending { it.second }.map { it.first }

    private inline fun <T> step(t: MutableMap<String, Double>, name: String, f: () -> T): T {
        Trace.beginSection(name)
        try { return mark(t, name, f) } finally { Trace.endSection() }
    }

    /** Askıya alınan adımlar Trace dilimi açmaz (iş parçacığı değişebilir), yalnızca süre tutar. */
    private inline fun <T> mark(t: MutableMap<String, Double>, name: String, f: () -> T): T {
        val s = SystemClock.elapsedRealtimeNanos()
        val r = f()
        t[name] = (SystemClock.elapsedRealtimeNanos() - s) / 1e6
        return r
    }
}
