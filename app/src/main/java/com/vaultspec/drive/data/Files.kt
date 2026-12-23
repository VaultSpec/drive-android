package com.vaultspec.drive.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.vaultspec.drive.core.DriveException
import me.vaultspec.drive.core.Entry
import me.vaultspec.drive.core.Link
import me.vaultspec.drive.core.Storage
import me.vaultspec.drive.core.Transfer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Which list is showing. */
enum class Place { Files, Trash }

/** One upload or download, shown in the transfer bar until it finishes. */
class TransferState(val id: Long, val name: String, val upload: Boolean, total: Long) {
    var done by mutableStateOf(0L)
    var total by mutableStateOf(total)
    var failed by mutableStateOf<String?>(null)
    val cancel = AtomicBoolean(false)
}

/**
 * The screen's state for an open drive: the folder being looked at, its contents, transfers in progress, and every
 * action on files. Calls into the Drive core run on the IO dispatcher; results land back in Compose state.
 */
class Files(val live: DriveSession, private val context: Context, private val scope: CoroutineScope) {
    private val client get() = live.client
    private val resolver: ContentResolver get() = context.contentResolver

    var place by mutableStateOf(Place.Files)
        private set
    /** The folders from My files down to the one showing. */
    val path = mutableStateListOf(live.root)
    val folder: Entry get() = path.last()
    var items by mutableStateOf<List<Entry>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    /** Why the list couldn't load (offline, signed out), shown in place of it. */
    var problem by mutableStateOf<String?>(null)
        private set
    /** A short message after an action ("Moved to Trash"), with an optional undo. */
    var note by mutableStateOf<Note?>(null)
    var storage by mutableStateOf<Storage?>(null)
        private set
    val transfers = mutableStateListOf<TransferState>()
    /** The links this account has made, by node id (to show "Link" on a row and copy it again). */
    var links by mutableStateOf<Map<String, Link>>(emptyMap())
        private set

    class Note(val text: String, val undo: (() -> Unit)? = null)

    private var loadJob: Job? = null
    private var nextTransfer = 1L
    private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val thumbMisses = HashSet<String>()

    init {
        openDir().deleteRecursively()
        refresh()
    }

    // ─── Moving around ───────────────────────────────────────────────────────

    fun show(p: Place) {
        place = p
        if (p == Place.Files && path.size > 1) path.removeRange(1, path.size)
        refresh()
    }

    fun open(entry: Entry) {
        if (!entry.folder) return
        path.add(entry)
        refresh()
    }

    /** Back one folder; false at the top (the system then leaves the app). */
    fun up(): Boolean {
        if (place == Place.Trash) { show(Place.Files); return true }
        if (path.size <= 1) return false
        path.removeAt(path.lastIndex)
        refresh()
        return true
    }

    fun jump(index: Int) {
        if (index < path.lastIndex) { path.removeRange(index + 1, path.size); refresh() }
    }

    fun refresh() {
        loadJob?.cancel()
        loading = true
        val showing = place to folder.id
        loadJob = scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { if (place == Place.Trash) client.trashList() else client.children(folder.id) }
            }
            if (showing != (place to folder.id)) return@launch
            result.onSuccess { items = sorted(it); problem = null }.onFailure { problem = say(it) }
            loading = false
            withContext(Dispatchers.IO) {
                runCatching { client.storage() }.getOrNull()?.let { storage = it }
                runCatching { client.links() }.getOrNull()?.let { l -> links = l.associateBy { it.nodeId } }
            }
        }
    }

    private fun sorted(list: List<Entry>) =
        list.sortedWith(compareByDescending<Entry> { it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    // ─── Thumbnails ──────────────────────────────────────────────────────────

    fun cachedThumbnail(e: Entry): Bitmap? = e.revisionId?.let { thumbs.get(it) }

    /** Decrypts the file's thumbnail (sealed like the file) the first time a row shows it. */
    suspend fun thumbnail(e: Entry): Bitmap? {
        val rev = e.revisionId ?: return null
        if (!e.hasThumbnail || rev in thumbMisses) return null
        thumbs.get(rev)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            runCatching { client.thumbnail(e.id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
        }
        if (bmp != null) thumbs.put(rev, bmp) else thumbMisses.add(rev)
        return bmp
    }

    // ─── Changing things ─────────────────────────────────────────────────────

    fun newFolder(name: String) = act("Folder made") {
        client.createFolder(folder.id, name.trim())
    }

    fun rename(e: Entry, name: String) = act("Renamed") { client.rename(e.id, name.trim()) }

    fun move(e: Entry, to: Entry) = act("Moved to ${to.name}") { client.moveTo(e.id, to.id) }

    fun trash(e: Entry) {
        act("${e.name} moved to Trash", undo = { act("Restored") { client.restore(e.id) } }) { client.trash(e.id) }
    }

    fun restore(e: Entry) = act("Restored") { client.restore(e.id) }

    /** The folders inside one, for the "Move to" picker. */
    suspend fun foldersIn(id: String): List<Entry> = withContext(Dispatchers.IO) {
        sorted(client.children(id).filter { it.folder })
    }

    /** Runs a change, then reloads the list; failures become the note. */
    private fun act(done: String, undo: (() -> Unit)? = null, block: () -> Unit) {
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { block() } }
            note = Note(r.exceptionOrNull()?.let(::say) ?: done, if (r.isSuccess) undo else null)
            refresh()
        }
    }

    // ─── Links and sharing ───────────────────────────────────────────────────

    /** The item's link, made the first time. */
    suspend fun linkFor(e: Entry, password: String? = null): String = withContext(Dispatchers.IO) {
        links[e.id]?.takeIf { password.isNullOrEmpty() }?.url ?: client.createLink(e.id, password, null, null).also {
            runCatching { client.links() }.getOrNull()?.let { l -> links = l.associateBy { it.nodeId } }
        }
    }

    suspend fun removeLink(e: Entry) = withContext(Dispatchers.IO) {
        links[e.id]?.let { client.removeLink(it.id) }
        links = links - e.id
    }

    suspend fun shareWith(e: Entry, address: String, edit: Boolean) = withContext(Dispatchers.IO) {
        client.shareWith(e.id, address, if (edit) "edit" else "view")
    }

    // ─── Uploads ─────────────────────────────────────────────────────────────

    /** Files picked or shared from another app go into the folder showing now. */
    fun upload(uris: List<Uri>, into: Entry = folder) {
        for (uri in uris) {
            val info = describe(uri)
            val t = TransferState(nextTransfer++, info.name, upload = true, total = info.size)
            transfers.add(t)
            scope.launch {
                val r = runCatching {
                    withContext(Dispatchers.IO) {
                        val thumb = if (info.type.startsWith("image/")) thumbnailOf(uri) else null
                        resolver.openFileDescriptor(uri, "r")!!.use { fd ->
                            if (fd.statSize >= 0) client.uploadFd(fd.fd, info.name, info.type, info.modified, into.id, null, thumb, progress(t))
                            else {
                                // A stream with no size (some apps share through a pipe): copy it into the app's own
                                // cache first, upload that, then remove it
                                val tmp = File.createTempFile("upload", null, context.cacheDir)
                                try {
                                    android.os.ParcelFileDescriptor.AutoCloseInputStream(fd.dup()).use { i -> tmp.outputStream().use { i.copyTo(it) } }
                                    client.upload(tmp.path, info.name, info.type, info.modified, into.id, null, thumb, progress(t))
                                } finally { tmp.delete() }
                            }
                        }
                    }
                }
                finish(t, r.exceptionOrNull())
                if (r.isSuccess && into.id == folder.id) refresh()
            }
        }
    }

    private class Described(val name: String, val size: Long, val type: String, val modified: Long?)

    private fun describe(uri: Uri): Described {
        var name = uri.lastPathSegment ?: "file"
        var size = 0L
        var modified: Long? = null
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }?.let { name = it }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 && !c.isNull(it) }?.let { modified = c.getLong(it) }
            }
        }
        return Described(name, size, resolver.getType(uri) ?: "application/octet-stream", modified)
    }

    /** A small JPEG preview of an image, made here and sealed like the file (as the web does: 480 px, quality 72). */
    private fun thumbnailOf(uri: Uri): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 480) sample *= 2
        val raw = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val rotation = resolver.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
        val scale = minOf(1f, 480f / maxOf(raw.width, raw.height))
        var bmp = Bitmap.createScaledBitmap(raw, maxOf(1, (raw.width * scale).toInt()), maxOf(1, (raw.height * scale).toInt()), true)
        if (rotation != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }, true)
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 72, it) }.toByteArray()
    }.getOrNull()

    // ─── Downloads ───────────────────────────────────────────────────────────

    /** Where decrypted files are put while they're open; emptied on lock and at start. */
    fun openDir() = File(context.cacheDir, "open")

    /** Decrypts a file into the open cache (once per version) for a preview or another app. */
    suspend fun decrypted(e: Entry): File {
        val dir = File(openDir(), e.revisionId ?: e.id).apply { mkdirs() }
        val out = File(dir, e.name.replace('/', '_'))
        if (out.exists() && out.length() == e.size) return out
        val t = TransferState(nextTransfer++, e.name, upload = false, total = e.size)
        transfers.add(t)
        val r = runCatching { withContext(Dispatchers.IO) { client.download(e.id, out.path, progress(t)) } }
        finish(t, r.exceptionOrNull())
        r.getOrThrow()
        return out
    }

    /** Saves a decrypted copy where the person chose (Downloads, another app's folder). */
    fun saveTo(e: Entry, target: Uri) {
        scope.launch {
            val r = runCatching {
                val f = decrypted(e)
                withContext(Dispatchers.IO) { resolver.openOutputStream(target, "w")!!.use { out -> f.inputStream().use { it.copyTo(out) } } }
            }
            note = Note(r.exceptionOrNull()?.let(::say) ?: "Saved ${e.name}")
        }
    }

    private fun progress(t: TransferState) = object : Transfer {
        override fun progress(done: Long, total: Long): Boolean {
            t.done = done; t.total = total
            return !t.cancel.get()
        }
    }

    private fun finish(t: TransferState, error: Throwable?) {
        if (error == null || error is DriveException.Cancelled) transfers.remove(t) else t.failed = say(error)
    }

    fun dismiss(t: TransferState) { t.cancel.set(true); transfers.remove(t) }

    fun close() {
        openDir().deleteRecursively()
        thumbs.evictAll()
    }

    companion object {
        /** What to show for an error from the core or the network. */
        fun say(e: Throwable): String = when (e) {
            is DriveException.Offline -> "Can't reach VaultSpec. Check your connection."
            is DriveException.SignedOut -> "You were signed out. Sign in again."
            is DriveException.Server -> e.text
            is DriveException.Failed -> e.reason
            is DriveException.Cancelled -> "Cancelled"
            is SecurityException -> "Drive wasn't allowed to read this file. Share or pick it again."
            is java.io.FileNotFoundException -> "This file is no longer there."
            else -> e.message ?: "Something went wrong. Try again."
        }
    }
}
