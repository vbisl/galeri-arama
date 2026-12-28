package tr.galeriarama.search

import tr.galeriarama.data.DIM
import tr.galeriarama.data.Half
import java.nio.ShortBuffer

object VectorSearcher {
    /** Kaba kuvvet kosinüs: rows[i] satırının skoru sonuç[i]. Vektörler birim normlu olduğundan nokta çarpımı yeterli. */
    fun scores(q: FloatArray, store: ShortBuffer, rows: IntArray): FloatArray {
        val table = Half.TABLE
        val block = ShortArray(DIM)
        return FloatArray(rows.size) { i ->
            store.get(rows[i] * DIM, block)
            var s0 = 0f; var s1 = 0f; var s2 = 0f; var s3 = 0f
            var j = 0
            while (j < DIM) {
                s0 += q[j] * table[block[j].toInt() and 0xFFFF]
                s1 += q[j + 1] * table[block[j + 1].toInt() and 0xFFFF]
                s2 += q[j + 2] * table[block[j + 2].toInt() and 0xFFFF]
                s3 += q[j + 3] * table[block[j + 3].toInt() and 0xFFFF]
                j += 4
            }
            s0 + s1 + s2 + s3
        }
    }

    /** En yüksek k skorun dizinleri, büyükten küçüğe (O(N log k)). */
    fun topK(s: FloatArray, k: Int): IntArray {
        val heap = java.util.PriorityQueue<Int>(k + 1) { a, b -> s[a].compareTo(s[b]) }
        for (i in s.indices) {
            if (heap.size < k) heap += i
            else if (s[i] > s[heap.peek()!!]) { heap.poll(); heap += i }
        }
        val out = IntArray(heap.size)
        for (i in out.indices.reversed()) out[i] = heap.poll()!!
        return out
    }
}
