package tr.galeriarama

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Modeli APK içinden mmap ederek açar; diske ikinci kopya yazılmaz. */
fun openModel(assets: AssetManager, name: String, threads: Int): OrtSession {
    val buf: ByteBuffer = assets.openFd(name).use { fd ->
        fd.createInputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length) }
    }
    val opt = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) }
    return OrtEnvironment.getEnvironment().createSession(buf, opt)
}
