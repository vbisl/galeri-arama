package tr.galeriarama.search

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import tr.galeriarama.data.l2
import tr.galeriarama.openModel
import tr.galeriarama.text.BpeTokenizer
import java.nio.LongBuffer

/** Yol B: SigLIP 2'nin çok dilli metin kodlayıcısı. İlk kullanımda açılır. */
class TextEncoder(private val assets: AssetManager) {
    private var session: OrtSession? = null
    val tokenizer by lazy {
        BpeTokenizer(assets.open("vocab.txt").bufferedReader().use { it.readText() }.splitToSequence('\n'))
    }

    @Synchronized fun warm() { tokenizer; if (session == null) session = openModel(assets, "text_encoder.onnx", 4) }
    @Synchronized fun release() { session?.close(); session = null }
    val loaded: Boolean get() = session != null

    @Synchronized fun encode(text: String): FloatArray {
        warm()
        val ids = tokenizer.encode(text)
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { i ->
            session!!.run(mapOf("input_ids" to i)).use { r ->
                @Suppress("UNCHECKED_CAST")
                return l2((r[0].value as Array<FloatArray>)[0])
            }
        }
    }
}
