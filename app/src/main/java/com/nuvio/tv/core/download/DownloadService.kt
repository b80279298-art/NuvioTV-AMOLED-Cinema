package com.nuvio.tv.core.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Downloads one file at a time, straight from the network to the file in 64 KB pieces, so memory
 * stays flat. Runs in the foreground with a notification until the queue is empty.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private var lastNotify = 0L
    private var lastSave = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Downloads.init(this)
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            Downloads.items.value.firstOrNull { it.status == DownloadStatus.RUNNING }?.let { Downloads.pause(this, it.id) }
        }
        goForeground(notification("Downloading", null, 0, true))
        if (worker?.isActive != true) {
            worker = scope.launch {
                while (isActive) {
                    val next = Downloads.items.value.firstOrNull { it.status == DownloadStatus.QUEUED } ?: break
                    run(next.id)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTE_ID, n)
        }
    }

    private fun notification(title: String, text: String?, percent: Int, indeterminate: Boolean): Notification {
        val cancel = android.app.PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(text)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, "Pause", cancel)
            .build()
    }

    private fun live(id: Long) = Downloads.get(id)?.takeIf { it.status == DownloadStatus.RUNNING }

    private fun run(id: Long) {
        Downloads.update(id) { it.copy(status = DownloadStatus.RUNNING, error = null) }
        var item = Downloads.get(id) ?: return
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).retryOnConnectionFailure(true).build()
        try {
            var have = DownloadFiles.size(this, item).takeIf { item.done > 0 } ?: 0L
            val req = Request.Builder().url(item.url).apply {
                item.headers.forEach { (k, v) -> runCatching { header(k, v) } }
                if (have > 0) header("Range", "bytes=$have-")
            }.build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 416 && have > 0) { // already complete
                    Downloads.update(id) { it.copy(status = DownloadStatus.DONE, total = have, done = have) }
                    return
                }
                if (!resp.isSuccessful) error("Server answered ${resp.code}")
                val resumed = resp.code == 206 && have > 0
                if (!resumed) have = 0
                val length = resp.body.contentLength()
                val total = if (length >= 0) length + have else -1L
                DownloadFiles.freeBytes(item)?.let { free ->
                    if (total > 0 && total - have > free - 50_000_000) error("Not enough free space on ${item.storageLabel}")
                }
                val (out, fileUri) = DownloadFiles.open(this, item, append = resumed)
                Downloads.update(id) { it.copy(total = total, done = have, fileUri = fileUri) }
                item = Downloads.get(id) ?: run { out.close(); return }
                var written = have
                out.use { sink ->
                    val buf = ByteArray(64 * 1024)
                    val src = resp.body.byteStream()
                    while (true) {
                        if (live(id) == null || !scope.isActive) break
                        val n = src.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        written += n
                        tick(id, item.title, written, total)
                    }
                }
                val cur = Downloads.get(id)
                if (cur == null) { DownloadFiles.delete(this, item); return }
                if (cur.status == DownloadStatus.RUNNING) {
                    if (total > 0 && written < total) error("Connection ended early")
                    Downloads.update(id) { it.copy(status = DownloadStatus.DONE, done = written, total = written) }
                } else {
                    Downloads.update(id) { it.copy(done = written) }
                }
            }
        } catch (e: Exception) {
            if (Downloads.get(id) != null) {
                Downloads.update(id) {
                    if (it.status == DownloadStatus.PAUSED) it
                    else it.copy(status = DownloadStatus.FAILED, error = e.message?.take(120) ?: "Download failed")
                }
            }
        } finally {
            Downloads.persist(this)
        }
    }

    private fun tick(id: Long, title: String, done: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastNotify < 700) return
        lastNotify = now
        Downloads.update(id) { it.copy(done = done) }
        val percent = if (total > 0) (done * 100 / total).toInt() else 0
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTE_ID, notification(title, if (total > 0) "$percent%" else null, percent, total <= 0))
        if (now - lastSave > 5000) { lastSave = now; Downloads.persist(this) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTE_ID = 4711
        private const val ACTION_CANCEL = "com.nuvio.tv.download.PAUSE"
    }
}
