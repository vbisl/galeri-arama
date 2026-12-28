package tr.galeriarama.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

const val DIM = 768

fun l2(v: FloatArray): FloatArray {
    var s = 0f
    for (x in v) s += x * x
    val n = 1f / sqrt(s).coerceAtLeast(1e-12f)
    return FloatArray(v.size) { v[it] * n }
}

/** Yalnızca sona eklenen fp16 dosyası (satır başına 1536 bayt); sorguda mmap ile okunur. */
class VectorStore(private val file: File) {
    @Volatile private var mapped: ShortBuffer? = null

    val rows: Int get() = (file.length() / BYTES).toInt()
    val bytes: Long get() = file.length()

    @Synchronized fun append(v: FloatArray): Int {
        val row = rows
        val buf = ByteBuffer.allocate(BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (x in v) buf.putShort(Half.encode(x))
        RandomAccessFile(file, "rw").use { it.seek(row.toLong() * BYTES); it.write(buf.array()) }
        return row
    }

    @Synchronized fun clear() { mapped = null; RandomAccessFile(file, "rw").use { it.setLength(0) } }

    @Synchronized fun view(): ShortBuffer {
        mapped?.let { if (it.capacity() == rows * DIM) return it }
        if (rows == 0) return ShortBuffer.allocate(0)
        return RandomAccessFile(file, "r").use {
            it.channel.map(FileChannel.MapMode.READ_ONLY, 0, rows.toLong() * BYTES)
        }.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().also { mapped = it }
    }

    fun get(row: Int): FloatArray = view().let { b -> FloatArray(DIM) { Half.TABLE[b.get(row * DIM + it).toInt() and 0xFFFF] } }

    companion object { const val BYTES = DIM * 2 }
}
