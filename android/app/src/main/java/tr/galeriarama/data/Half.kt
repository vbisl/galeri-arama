package tr.galeriarama.data

/** fp16 <-> fp32. Okuma tarafı 65536 girdilik tabloyla yapılır. */
object Half {
    val TABLE = FloatArray(65536) { decode(it) }

    private fun decode(h: Int): Float {
        val sign = if (h and 0x8000 != 0) -1f else 1f
        val exp = (h shr 10) and 0x1F
        val man = h and 0x3FF
        return when (exp) {
            0 -> sign * man * 5.9604645e-8f
            31 -> if (man == 0) sign * Float.POSITIVE_INFINITY else Float.NaN
            else -> Float.fromBits(((h and 0x8000) shl 16) or ((exp + 112) shl 23) or (man shl 13))
        }
    }

    /** En yakına (eşitlikte çifte) yuvarlar; vektörler birim normlu olduğundan taşma beklenmez. */
    fun encode(f: Float): Short {
        val b = f.toRawBits()
        val sign = (b ushr 16) and 0x8000
        val e = ((b ushr 23) and 0xFF) - 112
        val m = b and 0x7FFFFF
        if (e >= 31) return (sign or 0x7C00).toShort()
        if (e <= 0) {
            if (e < -10) return sign.toShort()
            return (sign or round(m or 0x800000, 14 - e)).toShort()
        }
        return (sign or ((e shl 10) + round(m, 13))).toShort()
    }

    private fun round(m: Int, shift: Int): Int {
        val q = m ushr shift
        val rem = m and ((1 shl shift) - 1)
        val half = 1 shl (shift - 1)
        return if (rem > half || (rem == half && q and 1 == 1)) q + 1 else q
    }
}
