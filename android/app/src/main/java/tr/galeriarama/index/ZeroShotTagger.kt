package tr.galeriarama.index

import tr.galeriarama.data.DIM
import tr.galeriarama.data.Half
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Görüntü vektörü x kavram matrisi -> eşiği geçen en olası [TOP] Türkçe kavram. Model çalıştırmaz. */
class ZeroShotTagger(conceptEmb: ByteArray) {
    private val m = ByteBuffer.wrap(conceptEmb).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().let { b ->
        FloatArray(b.remaining()) { Half.TABLE[b.get(it).toInt() and 0xFFFF] }
    }
    val size = m.size / DIM

    fun tag(v: FloatArray): List<Int> {
        val s = FloatArray(size) { k -> var d = 0f; for (j in 0 until DIM) d += v[j] * m[k * DIM + j]; d }
        val best = s.indices.sortedByDescending { s[it] }.take(TOP)
        return best.filter { s[it] >= MIN_SCORE }
    }

    companion object { const val TOP = 8; const val MIN_SCORE = 0.07f }
}
