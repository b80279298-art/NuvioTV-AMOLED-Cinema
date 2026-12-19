package com.nuvio.tv.core.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class DownloadStatus { QUEUED, RUNNING, PAUSED, DONE, FAILED }

/** One saved or saving file. [treeUri] set means a folder picked with the system picker, else [dirPath] is a plain folder. */
data class DownloadItem(
    val id: Long,
    val title: String,
    val fileName: String,
    val url: String,
    val headers: Map<String, String>,
    val dirPath: String?,
    val treeUri: String?,
    val storageLabel: String,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val done: Long = 0,
    val total: Long = -1,
    val error: String? = null,
    /** file:// or content:// of the file, once it exists. */
    val fileUri: String? = null
)

/** A place a download can go. */
data class DownloadDest(val label: String, val detail: String, val dir: File?, val removable: Boolean)

/** The list of downloads. Kept small on disk (one JSON text) and in memory (no buffers). */
object Downloads {
    private const val PREFS = "downloads"
    private const val KEY = "items"
    private const val DEST_TREE = "last_tree"

    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items
    private var loaded = false

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        runCatching {
            val arr = JSONArray(text)
            _items.value = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val h = o.optJSONObject("h")
                val status = DownloadStatus.valueOf(o.getString("s"))
                DownloadItem(
                    id = o.getLong("id"), title = o.getString("t"), fileName = o.getString("f"),
                    url = o.getString("u"),
                    headers = h?.keys()?.asSequence()?.associateWith { h.getString(it) }.orEmpty(),
                    dirPath = o.optString("d").ifEmpty { null }, treeUri = o.optString("tr").ifEmpty { null },
                    storageLabel = o.optString("sl"),
                    // A download that was running when the app died is waiting again.
                    status = if (status == DownloadStatus.RUNNING || status == DownloadStatus.QUEUED) DownloadStatus.PAUSED else status,
                    done = o.optLong("dn"), total = o.optLong("tt", -1),
                    error = o.optString("e").ifEmpty { null }, fileUri = o.optString("fu").ifEmpty { null }
                )
            }
        }
    }

    fun init(context: Context) = load(context.applicationContext)

    @Synchronized
    fun persist(context: Context) {
        val arr = JSONArray()
        _items.value.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("t", it.title); put("f", it.fileName); put("u", it.url)
                put("h", JSONObject(it.headers)); put("d", it.dirPath ?: ""); put("tr", it.treeUri ?: "")
                put("sl", it.storageLabel); put("s", it.status.name); put("dn", it.done); put("tt", it.total)
                put("e", it.error ?: ""); put("fu", it.fileUri ?: "")
            })
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Changes one item without saving: the service saves on its own pace. */
    fun update(id: Long, change: (DownloadItem) -> DownloadItem) {
        _items.value = _items.value.map { if (it.id == id) change(it) else it }
    }

    fun get(id: Long) = _items.value.firstOrNull { it.id == id }

    fun enqueue(
        context: Context, title: String, fileName: String, url: String, headers: Map<String, String>,
        dest: DownloadDest?, treeUri: String?, treeLabel: String?
    ) {
        val app = context.applicationContext
        load(app)
        val item = DownloadItem(
            id = System.currentTimeMillis(), title = title, fileName = uniqueName(fileName), url = url, headers = headers,
            dirPath = dest?.dir?.absolutePath, treeUri = treeUri, storageLabel = dest?.label ?: treeLabel.orEmpty()
        )
        _items.value = _items.value + item
        persist(app)
        start(app)
    }

    private fun uniqueName(name: String): String {
        val taken = _items.value.map { it.fileName }.toSet()
        if (name !in taken) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var n = 2
        while ("${name.substring(0, dot)} ($n)${name.substring(dot)}" in taken) n++
        return "${name.substring(0, dot)} ($n)${name.substring(dot)}"
    }

    fun start(context: Context) {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
    }

    fun resume(context: Context, id: Long) {
        update(id) { it.copy(status = DownloadStatus.QUEUED, error = null) }
        persist(context); start(context)
    }

    fun pause(context: Context, id: Long) {
        update(id) { it.copy(status = DownloadStatus.PAUSED) }
        persist(context)
    }

    /** Removes the entry; [deleteFile] also deletes what was saved so far. */
    fun remove(context: Context, id: Long, deleteFile: Boolean = true) {
        val item = get(id) ?: return
        _items.value = _items.value.filterNot { it.id == id }
        persist(context)
        if (deleteFile) DownloadFiles.delete(context, item)
    }

    fun lastTree(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DEST_TREE, null)

    fun rememberTree(context: Context, uri: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(DEST_TREE, uri).apply()
    }

    /** Internal storage, then each SD card or USB drive that is plugged in. */
    fun destinations(context: Context): List<DownloadDest> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        return context.getExternalFilesDirs(android.os.Environment.DIRECTORY_MOVIES).filterNotNull().mapNotNull { base ->
            val dir = File(base, "Nuvio").also { it.mkdirs() }
            if (!dir.isDirectory) return@mapNotNull null
            val vol = runCatching { sm.getStorageVolume(dir) }.getOrNull()
            val removable = vol?.isRemovable == true
            val free = runCatching { StatFs(dir.path).availableBytes }.getOrDefault(0L)
            val label = if (vol == null || vol.isPrimary) "Internal storage" else vol.getDescription(context) ?: "External storage"
            DownloadDest(label, "${gb(free)} free", dir, removable)
        }
    }

    private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1_073_741_824.0)

    fun uri(item: DownloadItem): Uri? = item.fileUri?.let(Uri::parse)
}
