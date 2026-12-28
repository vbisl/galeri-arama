package tr.galeriarama.search

/** Reciprocal Rank Fusion: skor(d) = Σ ağırlık / (k + sıra). */
object ResultFusion {
    fun rrf(lists: List<List<Long>>, weights: List<Double>, k: Int = 60): List<Long> {
        val s = LinkedHashMap<Long, Double>()
        for ((n, l) in lists.withIndex()) l.forEachIndexed { i, id -> s[id] = (s[id] ?: 0.0) + weights[n] / (k + i + 1) }
        return s.entries.sortedByDescending { it.value }.map { it.key }
    }
}
