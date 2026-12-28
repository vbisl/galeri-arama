package tr.galeriarama.text

import java.util.Locale

/** Türkçe normalizasyon: İ/ı küçültme, noktalama temizliği ve sözlük kılavuzlu ek ayırma. */
object TurkishQueryNormalizer {
    private val TR = Locale.forLanguageTag("tr")

    /** Yol B'ye giden metin: anlam korunur, yalnızca küçük harf ve boşluk düzeltmesi. */
    fun normalize(q: String): String = nfc(q).lowercase(TR).trim().replace(Regex("\\s+"), " ")

    /** Yol A sözcükleri; kesme işaretinden sonraki ek atılır (Ankara'da -> ankara). */
    fun words(q: String): List<String> = normalize(q)
        .replace(Regex("['’]\\p{L}+"), "")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    // çoğul? + iyelik? + durum? ya da türetme (-lı, -sız, -daki ...). Ünlü uyumu denetlenmez, kök sözlükten gelir.
    private val SUFFIX = Regex(
        "(l[ae]r)?(l[ıiuü]|s[ıiuü]z|c[ıi]|ç[ıi])?" +
            "([ıiuü]m[ıiuü]z|[ıiuü]n[ıiuü]z|m[ıiuü]z|n[ıiuü]z|l[ae]r[ıi]|[ıiuü]m|[ıiuü]n|s[ıiuü]|[ıiuü]|m|n)?" +
            "(n?[ıiuü]n|[dt][ae]n|n[dt][ae]n|n?[dt][ae](ki(ler)?)?|n[ıiuüae]|y[ıiuüae]|[ae]|y?l[ae]|[ıiuü])?"
    )

    /** [word], [stem] kökünün Türkçe ek almış hâli mi? (köpek -> köpeği yumuşaması dahil) */
    fun matches(word: String, stem: String): Boolean {
        if (word == stem) return true
        if (stem.length < 2 || word.length <= stem.length) return false
        if (word.startsWith(stem) && suffixOk(stem, word.substring(stem.length))) return true
        val soft = when (stem.last()) { 'k' -> 'ğ'; 'ç' -> 'c'; 'p' -> 'b'; 't' -> 'd'; else -> return false }
        val tail = word.substring(stem.length)
        return stem.length >= 3 && word.startsWith(stem.dropLast(1) + soft) &&
            tail[0] in VOWELS && suffixOk(stem, tail)
    }

    private fun suffixOk(stem: String, tail: String): Boolean {
        // Kısa köklerde (at, et, ay, el) tek harflik kuyruk başka sözcük üretir (ata, eti...): yalnızca belirgin ekler.
        if (stem.length <= 2 && tail.length < 2) return false
        // Ünlüyle biten köke doğrudan ünlü eklenmez (araba+ı değil, araba+yı).
        if (stem.last() in VOWELS && tail[0] in VOWELS) return false
        // Kaynaştırma ünsüzleri (n, y, s, m) yalnızca ünlüden sonra gelir: ayna, "ay" değildir. İstisna: -sız.
        if (stem.last() !in VOWELS && (tail[0] in "nym" || tail[0] == 's' && tail.getOrNull(2) != 'z')) return false
        return harmonic(stem, tail) && SUFFIX.matches(tail)
    }

    /** Büyük ünlü uyumu (son ünlü kalın/ince). Alıntı sözcükler (saat -> saatler) için ince ek de kabul edilir. */
    private fun harmonic(stem: String, tail: String): Boolean {
        val s = stem.lastOrNull { it in VOWELS } ?: return true
        val t = tail.firstOrNull { it in VOWELS } ?: return true
        return s in BACK || t !in BACK
    }

    private const val BACK = "aıou"
    private const val VOWELS = "aeıioöuüâî"
}
