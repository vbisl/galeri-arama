package tr.galeriarama.text

import java.text.Normalizer

/**
 * SigLIP 2'nin (Gemma) BPE belirteçleyicisi, Latin alfabesine budanmış sözlükle.
 * Sözlük eğitimdeki birleştirme sırasıyla dizilidir: en küçük kimlikli komşu çift önce birleşir.
 * Eşlik ParityTest ile HF çıktısına karşı sınanır.
 */
class BpeTokenizer(vocabLines: Sequence<String>, private val length: Int = 64) {
    private val vocab = HashMap<String, Int>(240_000).also { m -> vocabLines.forEachIndexed { i, t -> m[t] = i } }
    private val pad = vocab.getValue("<pad>").toLong()
    private val eos = vocab.getValue("<eos>").toLong()

    /** Model sabit uzunluk ve dolgu ister: metin + <eos> + <pad>... */
    fun encode(text: String): LongArray {
        val s = ArrayList<String>()
        val t = text.replace(' ', '▁')
        var i = 0
        while (i < t.length) {
            val c = String(Character.toChars(t.codePointAt(i)))
            i += c.length
            if (c in vocab) s += c else c.toByteArray().forEach { s += "<0x%02X>".format(it.toInt() and 0xFF) }
        }
        while (s.size > 1) {
            var best = Int.MAX_VALUE; var at = -1
            for (k in 0 until s.size - 1) {
                if (s[k].length == 6 && s[k][0] == '<') continue
                val id = vocab[s[k] + s[k + 1]] ?: continue
                if (id < best) { best = id; at = k }
            }
            if (at < 0) break
            s[at] = s[at] + s.removeAt(at + 1)
        }
        val n = minOf(s.size, length - 1)
        return LongArray(length) { if (it < n) vocab.getValue(s[it]).toLong() else if (it == n) eos else pad }
    }
}

/** Klavyelerin ürettiği ayrık aksanları (i + ̇ gibi) tek karaktere toplar. */
fun nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)
