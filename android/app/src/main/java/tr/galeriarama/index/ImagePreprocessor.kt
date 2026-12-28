package tr.galeriarama.index

import android.content.ContentResolver
import android.graphics.ImageDecoder
import android.net.Uri
import kotlin.math.max
import kotlin.math.min

class ImagePreprocessor(private val resolver: ContentResolver) {
    /** Kısa kenar en az 448 kalacak şekilde örneklemeli çözer (EXIF yönü uygulanır), sonra [Resizer]. */
    fun load(uri: Uri): FloatArray {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(max(1, min(info.size.width, info.size.height) / (2 * Resizer.SIZE)))
        }
        try {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return Resizer.toTensor(px, bmp.width, bmp.height)
        } finally {
            bmp.recycle()
        }
    }
}
