package tr.galeriarama.index

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import tr.galeriarama.App
import tr.galeriarama.data.Photo
import tr.galeriarama.data.Tags
import java.util.concurrent.atomic.AtomicLong

/** Artımlı indeksleme: yalnızca yeni ya da değişen fotoğraflar kodlanır, silinenler indeksten çıkarılır. */
class IndexingWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val app = ctx.applicationContext as App

    override suspend fun doWork(): Result = try { index() } catch (e: CancellationException) { throw e } catch (e: Exception) {
        app.reportError(e)
        Result.failure()
    }

    private suspend fun index(): Result = withContext(Dispatchers.Default) {
        try { setForeground(info(0, 0)) } catch (e: IllegalStateException) { Log.w(TAG, "ön plan servisi başlatılamadı", e) }
        app.ensureModelVersion()
        val dao = app.db.dao()
        val known = dao.photos().associate { it.id to it.dateModified }
        val gallery = MediaScanner(app.contentResolver).scan()
        val gone = known.keys - gallery.keys
        gone.forEach { dao.remove(it) }
        // Seçili olmayan albümlerin eski kayıtları silinmez, yalnızca aramada gizlenir: yeniden seçilince tekrar kodlanmaz.
        val albums = app.albums
        val todo = gallery.filter { (id, e) -> (albums == null || e.album in albums) && known[id] != e.date }.map { (id, e) -> id to e.date }
        app.refreshVisible(gallery)
        if (todo.isEmpty()) return@withContext Result.success()

        val pre = ImagePreprocessor(app.contentResolver)
        val battery = app.getSystemService(BatteryManager::class.java)
        val power = app.getSystemService(PowerManager::class.java)
        val bat0 = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val prepNs = AtomicLong()
        var encNs = 0L; var tagNs = 0L; var done = 0; var failed = 0
        val t0 = SystemClock.elapsedRealtimeNanos()
        ImageEncoder(app.assets).use { encoder ->
            val loadMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            val start = SystemClock.elapsedRealtimeNanos()
            for (batch in todo.chunked(8)) {
                if (isStopped) break
                coroutineScope {
                    val inputs = batch.map { (id, date) ->
                        Triple(id, date, async {
                            val s = SystemClock.elapsedRealtimeNanos()
                            try { pre.load(MediaScanner.uri(id)) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { Log.w(TAG, "çözülemedi: $id", e); null }
                            finally { prepNs.addAndGet(SystemClock.elapsedRealtimeNanos() - s) }
                        })
                    }
                    for ((id, date, px) in inputs) {
                        val x = px.await()
                        if (x == null) { failed++; continue }
                        val a = SystemClock.elapsedRealtimeNanos()
                        val v = encoder.encode(x)
                        val b = SystemClock.elapsedRealtimeNanos()
                        val tags = app.tagger.tag(v)
                        tagNs += SystemClock.elapsedRealtimeNanos() - b
                        encNs += b - a
                        dao.save(Photo(id, date, app.vectors.append(v)), Tags(id, tags.joinToString(" ") { "k$it" }))
                        done++
                    }
                }
                setProgress(workDataOf(DONE to done + failed, TOTAL to todo.size))
                if ((done + failed) % 40 == 0) runCatching { setForeground(info(done + failed, todo.size)) }
            }
            val sec = (SystemClock.elapsedRealtimeNanos() - start) / 1e9
            app.saveIndexRun(JSONObject()
                .put("fotograf", done).put("cozulemeyen", failed).put("silinen", gone.size)
                .put("sure_s", sec).put("fotograf_per_s", done / sec)
                .put("model_acilis_ms", loadMs)
                .put("on_isleme_ms_ort", prepNs.get() / 1e6 / (done + failed).coerceAtLeast(1))
                .put("kodlama_ms_ort", encNs / 1e6 / done.coerceAtLeast(1))
                .put("etiketleme_ms_ort", tagNs / 1e6 / done.coerceAtLeast(1))
                .put("pil_once", bat0).put("pil_sonra", battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
                .put("termal_durum", power.currentThermalStatus))
        }
        app.search.invalidate()
        Result.success()
    }

    override suspend fun getForegroundInfo() = info(0, 0)

    private fun info(done: Int, total: Int): ForegroundInfo {
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(TAG, "İndeksleme", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(app, TAG)
            .setSmallIcon(android.R.drawable.ic_menu_gallery).setContentTitle("Fotoğraflar indeksleniyor")
            .setContentText(if (total > 0) "$done / $total" else "Hazırlanıyor").setProgress(total, done, total == 0)
            .setOngoing(true).build()
        return ForegroundInfo(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val TAG = "indeksleme"; const val DONE = "done"; const val TOTAL = "total"
        /** restart: albüm seçimi değişince süren iş yeni seçimle baştan kurulur. */
        fun start(ctx: Context, restart: Boolean = false) = WorkManager.getInstance(ctx).enqueueUniqueWork(
            TAG, if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<IndexingWorker>().build())
        fun stop(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(TAG)
    }
}
