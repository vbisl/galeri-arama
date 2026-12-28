package tr.galeriarama.index

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** SiglipImageProcessor'ın saf Kotlin karşılığı: 224x224 (PIL çift doğrusal, en-boy korunmaz), [-1, 1], CHW. */
object Resizer {
    const val SIZE = 224

    private class Kernel(val start: IntArray, val w: Array<FloatArray>)

    /** PIL ile aynı kenar yumuşatmalı (antialias) üçgen süzgeç. */
    private fun kernel(inSize: Int): Kernel {
        val scale = inSize.toDouble() / SIZE
        val support = max(scale, 1.0)
        val start = IntArray(SIZE)
        val w = Array(SIZE) { k ->
            val center = (k + 0.5) * scale
            val lo = max(0, floor(center - support + 0.5).toInt())
            val hi = min(inSize, floor(center + support + 0.5).toInt())
            start[k] = lo
            val d = DoubleArray(hi - lo) { max(0.0, 1 - abs((it + lo - center + 0.5) / support)) }
            val sum = d.sum()
            FloatArray(d.size) { (d[it] / sum).toFloat() }
        }
        return Kernel(start, w)
    }

    fun toTensor(argb: IntArray, width: Int, height: Int): FloatArray {
        val kx = kernel(width)
        val ky = kernel(height)
        val out = FloatArray(3 * SIZE * SIZE)
        val tmp = FloatArray(height * SIZE)
        for (c in 0 until 3) {
            val shift = 16 - 8 * c
            for (y in 0 until height) for (x in 0 until SIZE) {
                val w = kx.w[x]; var p = y * width + kx.start[x]; var s = 0f
                for (v in w) { s += v * ((argb[p++] shr shift) and 0xFF) }
                tmp[y * SIZE + x] = clamp8(s)
            }
            for (y in 0 until SIZE) {
                val w = ky.w[y]
                for (x in 0 until SIZE) {
                    var s = 0f; var p = ky.start[y] * SIZE + x
                    for (v in w) { s += v * tmp[p]; p += SIZE }
                    out[c * SIZE * SIZE + y * SIZE + x] = clamp8(s) / 127.5f - 1f
                }
            }
        }
        return out
    }

    private fun clamp8(v: Float): Float = floor(v + 0.5f).coerceIn(0f, 255f)
}
