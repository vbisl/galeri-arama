package tr.galeriarama.index

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import android.content.res.AssetManager
import android.os.Trace
import tr.galeriarama.data.l2
import tr.galeriarama.openModel
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * SigLIP 2 base/16 görüntü kodlayıcı. MİMARİ KURAL: yalnızca `index` paketi kullanır, sorgu tarafı asla.
 * [opened] ve [runs] sayaçları bu kuralın çalışma zamanı kanıtıdır (E7).
 */
class ImageEncoder(assets: AssetManager, threads: Int = 4) : AutoCloseable {
    private val session = openModel(assets, "image_encoder.onnx", threads).also { opened.incrementAndGet() }

    fun encode(chw: FloatArray): FloatArray {
        Trace.beginSection("imageEncode") // E7: sorgu izinde bu dilim görülmemeli
        try { return run(chw) } finally { Trace.endSection() }
    }

    private fun run(chw: FloatArray): FloatArray {
        runs.incrementAndGet()
        val shape = longArrayOf(1, 3, Resizer.SIZE.toLong(), Resizer.SIZE.toLong())
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(chw), shape).use { t ->
            session.run(mapOf("pixel_values" to t)).use { r ->
                @Suppress("UNCHECKED_CAST")
                return l2((r[0].value as Array<FloatArray>)[0])
            }
        }
    }

    override fun close() = session.close()

    companion object { val opened = AtomicInteger(); val runs = AtomicInteger() }
}
