package tr.galeriarama.index

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

class Album(val id: String, val name: String, val count: Int, val cover: Long)

/** taken: çekim zamanı (ms), yoksa eklenme zamanı */
class GalleryPhoto(val id: Long, val album: String, val albumName: String, val taken: Long)

class MediaScanner(private val resolver: ContentResolver) {
    class Entry(val date: Long, val album: String)

    /** id -> son değişiklik zamanı ve albüm, yeniden eskiye */
    fun scan(): LinkedHashMap<Long, Entry> {
        val out = LinkedHashMap<Long, Entry>()
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_MODIFIED, MediaStore.Images.Media.BUCKET_ID)
        resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, null, null,
            "${MediaStore.Images.Media.DATE_MODIFIED} DESC")?.use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = Entry(c.getLong(1), c.getString(2).orEmpty())
        }
        return out
    }

    /** Gezinme ekranı için bütün fotoğraflar, yeniden eskiye */
    fun photos(): List<GalleryPhoto> = buildList {
        val c = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        resolver.query(c, arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED), null, null, null)?.use {
            while (it.moveToNext()) add(GalleryPhoto(it.getLong(0), it.getString(1).orEmpty(), it.getString(2) ?: "Adsız",
                it.getLong(3).takeIf { t -> t > 0 } ?: (it.getLong(4) * 1000)))
        }
    }.sortedWith(compareByDescending<GalleryPhoto> { it.taken }.thenByDescending { it.id })

    /** Galerideki albümler (klasörler), çok fotoğraflıdan aza */
    fun albums(): List<Album> {
        val names = HashMap<String, String>()
        val counts = HashMap<String, Int>()
        val covers = HashMap<String, Long>()
        resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media._ID),
            null, null, "${MediaStore.Images.Media.DATE_MODIFIED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0).orEmpty()
                names[id] = c.getString(1) ?: "Adsız"
                covers.putIfAbsent(id, c.getLong(2))
                counts[id] = (counts[id] ?: 0) + 1
            }
        }
        return names.map { (id, n) -> Album(id, n, counts.getValue(id), covers.getValue(id)) }.sortedByDescending { it.count }
    }

    companion object {
        fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }
}
