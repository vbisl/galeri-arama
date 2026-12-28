package tr.galeriarama.text

/** Türkçe kavram sözlüğü (Yol A). Satır numarası = kavram kimliği = concept_emb.bin satırı. */
class ConceptLexicon(tsv: Sequence<String>) {
    class Concept(val id: Int, val name: String, val forms: List<List<String>>)

    /** İstemde bulunan bir grup: aynı sözcüklere uyan kavramlar birbirinin seçeneğidir (VEYA). */
    class Match(val words: String, val conceptIds: List<Int>)

    val concepts: List<Concept> = tsv.filter { it.isNotBlank() }.mapIndexed { i, line ->
        val (name, syn) = line.split('\t').let { it[0] to it.getOrElse(1) { "" } }
        val forms = (listOf(name) + syn.split(',')).filter { it.isNotBlank() }.map { TurkishQueryNormalizer.words(it) }
        Concept(i, name, forms)
    }.toList()

    private val maxLen = concepts.maxOf { c -> c.forms.maxOf { it.size } }

    /** Soldan sağa en uzun eşleşme. "sahilde gün batımı" -> [sahil], [gün batımı]. */
    fun match(query: String): List<Match> {
        val w = TurkishQueryNormalizer.words(query)
        val out = ArrayList<Match>()
        var i = 0
        while (i < w.size) {
            var step = 1
            for (n in minOf(maxLen, w.size - i) downTo 1) {
                val ids = concepts.filter { c -> c.forms.any { f -> f.size == n && fits(w, i, f) } }.map { it.id }
                if (ids.isNotEmpty()) { out += Match(w.subList(i, i + n).joinToString(" "), ids); step = n; break }
            }
            i += step
        }
        return out
    }

    private fun fits(w: List<String>, at: Int, form: List<String>): Boolean = form.indices.all { k ->
        if (k < form.lastIndex) w[at + k] == form[k] else TurkishQueryNormalizer.matches(w[at + k], form[k])
    }
}
