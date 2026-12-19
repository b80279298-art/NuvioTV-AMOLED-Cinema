package com.nuvio.tv.core.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.OutputStream

/** Opens and removes the file a download writes to, in a plain folder or a picked one. */
internal object DownloadFiles {
    private fun mime(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "webm" -> "video/webm"
        "ts" -> "video/mp2t"
        else -> "application/octet-stream"
    }

    /** The bytes already on disk. */
    fun size(context: Context, item: DownloadItem): Long {
        item.dirPath?.let { return File(it, item.fileName).takeIf(File::exists)?.length() ?: 0L }
        val uri = item.fileUri?.let(Uri::parse) ?: return 0L
        return runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
    }

    fun freeBytes(item: DownloadItem): Long? = item.dirPath?.let { runCatching { android.os.StatFs(it).availableBytes }.getOrNull() }

    /** Opens for writing at the end ([append]) or from the start. Returns the stream and the file's address. */
    fun open(context: Context, item: DownloadItem, append: Boolean): Pair<OutputStream, String> {
        item.dirPath?.let {
            val file = File(it, item.fileName)
            file.parentFile?.mkdirs()
            return java.io.FileOutputStream(file, append) to Uri.fromFile(file).toString()
        }
        val tree = Uri.parse(requireNotNull(item.treeUri))
        val resolver = context.contentResolver
        var doc = item.fileUri?.let(Uri::parse)
        if (doc == null) {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            doc = requireNotNull(DocumentsContract.createDocument(resolver, parent, mime(item.fileName), item.fileName)) {
                "Could not create the file in that folder"
            }
        }
        val out = requireNotNull(resolver.openOutputStream(doc, if (append) "wa" else "wt"))
        return out to doc.toString()
    }

    fun delete(context: Context, item: DownloadItem) {
        runCatching {
            item.dirPath?.let { File(it, item.fileName).delete(); return }
            item.fileUri?.let { DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(it)) }
        }
    }
}
