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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.vaultspec.drive.core.DriveException
import me.vaultspec.drive.core.Share
import kotlinx.coroutines.CancellationException
import me.vaultspec.drive.core.Entry
import me.vaultspec.drive.core.FileVersion
import me.vaultspec.drive.core.Link
import me.vaultspec.drive.core.Storage
import me.vaultspec.drive.core.Transfer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Which list is showing. */
enum class Place { Files, Shared, Offline, Trash }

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

    var place by mutableStateOf(if (live.root == null) Place.Offline else Place.Files)
        private set
    /** The folders opened below the place's top (My files, Shared with me, Offline), down to the one showing. */
    val path = mutableStateListOf<Entry>()
    /** The folder showing, or null at the top of Shared with me and Offline. */
    val folder: Entry? get() = path.lastOrNull() ?: if (place == Place.Files) live.root else null
    /** Where uploads and new folders go now, if anywhere. */
    val target: Entry? get() = when (place) {
        Place.Files -> folder
        Place.Shared -> folder?.takeIf { role == "edit" }
        else -> null
    }
    /** Shared with me: each share by its top item's id. */
    var shared by mutableStateOf<Map<String, me.vaultspec.drive.core.SharedEntry>>(emptyMap())
        private set
    /** In Shared with me, what the share being looked at allows. */
    val role: String? get() = path.firstOrNull()?.let { shared[it.id]?.role }
    /** Offline copies' ids, to mark rows "Available offline". */
    var offlineIds by mutableStateOf<Set<String>>(emptySet())
        private set
    val online: Boolean get() = live.root != null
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
        offlineIds = live.offline.files.map { it.id }.toSet() + live.offline.pins.map { it.id }
        refresh()
        if (online) refreshOffline()
        // Backup on: make sure Camera uploads still exists and its keys are current, then make sure the jobs are there
        if (online && live.device.backupOn) scope.launch {
            runCatching { Backup.setUp(live); Backup.schedule(context) }
        }
    }

    // ─── Photo backup ────────────────────────────────────────────────────────

    var backupOn by mutableStateOf(live.device.backupOn)
        private set

    /** Turns backup on (the photo permission is asked for first, by the screen). Null when it worked, else why not. */
    suspend fun turnOnBackup(): String? = try {
        Backup.setUp(live)
        live.device.backupOn = true
        backupOn = true
        Backup.schedule(context)
        if (place == Place.Files && path.isEmpty()) refresh() // Camera uploads may be new
        null
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        if (e is DriveException.Offline) "Connect to the internet to turn on photo backup." else say(e)
    }

    fun turnOffBackup() {
        Backup.turnOff(context)
        backupOn = false
    }

    fun backupSettings(mobileData: Boolean = live.device.backupMobileData, charging: Boolean = live.device.backupCharging) {
        live.device.backupMobileData = mobileData
        live.device.backupCharging = charging
        if (backupOn) Backup.schedule(context, settingsChanged = true)
    }

    // ─── Moving around ───────────────────────────────────────────────────────

    fun show(p: Place) {
        place = p
        path.clear()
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
        if (path.isEmpty()) return false
        path.removeAt(path.lastIndex)
        refresh()
        return true
    }

    /** Breadcrumbs: -1 is the place's top. */
    fun jump(index: Int) {
        if (index < path.lastIndex) { path.removeRange(index + 1, path.size); refresh() }
    }

    fun refresh() {
        loadJob?.cancel()
        loading = true
        val showing = place to folder?.id
        loadJob = scope.launch {
            if (!online && place != Place.Offline) {
                if (withContext(Dispatchers.IO) { runCatching { live.reconnect() }.getOrDefault(false) }) {
                    // Reached: My files is known now, so load again from the top, and catch the offline copies up
                    loadJob = null; refresh(); refreshOffline()
                } else {
                    items = emptyList(); problem = "You're offline. Files kept on this ${DeviceKind.noun} are in Offline."; loading = false
                }
                return@launch
            }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    when {
                        place == Place.Trash -> client.trashList()
                        place == Place.Offline -> offlineList()
                        place == Place.Shared && folder == null -> client.sharedWithMe().also { l -> shared = l.associateBy { it.entry.id } }.map { it.entry }
                        else -> client.children(folder!!.id)
                    }
                }
            }
            if (showing != (place to folder?.id)) return@launch
            result.onSuccess {
                items = if (place == Place.Shared && folder == null) it else sorted(it); problem = null
                if (place == Place.Files || (place == Place.Shared && folder != null)) folder?.let { f -> remember(f, it) }
            }.onFailure { problem = say(it) }
            loading = false
            if (!online) return@launch
            withContext(Dispatchers.IO) {
                runCatching { client.storage() }.getOrNull()?.let { storage = it }
                runCatching { client.links() }.getOrNull()?.let { l -> links = l.associateBy { it.nodeId } }
            }
        }
    }

    // ─── Offline ─────────────────────────────────────────────────────────────

    /** At the top: what's pinned. Inside a pinned folder: every file kept under it. */
    private fun offlineList(): List<Entry> {
        val o = live.offline
        val inside = folder
        if (inside == null) return o.pins.map { p ->
            o.files.find { it.pin == p.id && it.id == p.id }?.let(::keptEntry) ?: Entry(p.id, null, p.folder, p.name, null,
                o.files.filter { it.pin == p.id }.sumOf { it.size }, null, null, null, false, false, "")
        }
        return o.files.filter { it.pin == inside.id }.map(::keptEntry)
    }

    private fun keptEntry(k: Kept) = Entry(k.id, null, false, k.name, k.mediaType, k.size, k.modifiedMs, null, k.revisionId, false, false, "")

    /** Where a kept file sits inside its pinned folder ("day 1 / photos"), for the row. */
    fun keptPath(e: Entry): String? = live.offline.files.find { it.id == e.id && it.pin == folder?.id }?.path?.takeIf { it.isNotEmpty() }?.joinToString(" / ")

    fun isOffline(e: Entry) = e.id in offlineIds
    fun isPinned(e: Entry) = live.offline.pinned(e.id)

    /** Keeps it on the phone (a folder with everything in it), downloading now. */
    fun makeOffline(e: Entry) {
        live.offline.pin(e)
        offlineIds = offlineIds + e.id
        refreshOffline(announce = "${e.name} is available offline")
    }

    fun removeOffline(e: Entry) {
        live.offline.unpin(e.id)
        offlineIds = live.offline.files.map { it.id }.toSet() + live.offline.pins.map { it.id }
        note = Note("${e.name} removed from this ${DeviceKind.noun}")
        if (place == Place.Offline) refresh()
    }

    private var offlineJob: Job? = null

    /** Brings the offline copies up to date (new versions, files added to pinned folders). */
    fun refreshOffline(announce: String? = null) {
        if (offlineJob?.isActive == true && announce == null) return
        offlineJob = scope.launch {
            val made = mutableListOf<TransferState>()
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    live.offline.refresh { name ->
                        val t = TransferState(nextTransfer++, name, upload = false, total = 0)
                        synchronized(made) { made.add(t) }
                        scope.launch { transfers.add(t) }
                        progress(t)
                    }
                }
            }
            // The adds above were queued before this point, so they've run: take the finished rows away again
            transfers.removeAll(synchronized(made) { made.toList() })
            offlineIds = live.offline.files.map { it.id }.toSet() + live.offline.pins.map { it.id }
            if (announce != null) note = Note(r.exceptionOrNull()?.let(::say) ?: announce)
            if (place == Place.Offline) refresh()
        }
    }

    // ─── Shared with me ──────────────────────────────────────────────────────

    fun sharedBy(e: Entry): String? = shared[e.id]?.from

    fun leave(e: Entry) {
        val s = shared[e.id] ?: return
        act("Left ${e.name}") { client.leaveShare(s.shareId); live.offline.unpin(e.id) }
    }

    /** The offline banner's "Try again": reach the drive, then catch everything up. */
    fun reconnect() {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { live.reconnect() }.getOrDefault(false) }
            note = Note(if (ok) "Back online" else "Still offline")
            if (ok) { refresh(); refreshOffline() }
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

    fun newFolder(name: String) {
        val into = target ?: return
        act("Folder made") { client.createFolder(into.id, name.trim()) }
    }

    fun rename(e: Entry, name: String) = act("Renamed") { client.rename(e.id, name.trim()) }

    fun move(e: Entry, to: Entry) = act("Moved to ${to.name}") { client.moveTo(e.id, to.id) }

    fun trash(e: Entry) {
        act("${e.name} moved to Trash", undo = { act("Restored") { client.restore(e.id) } }) { client.trash(e.id) }
    }

    fun restore(e: Entry) = act("Restored") { client.restore(e.id) }

    /** Deletes something in Trash for good, with everything inside it. */
    fun erase(e: Entry) = act("${e.name} deleted forever") { storage = client.erase(e.id) }

    /** Deletes everything in Trash for good. */
    fun emptyTrash() = act("Trash emptied") { storage = client.emptyTrash() }

    /** The folders inside one, for the "Move to" picker. */
    suspend fun foldersIn(id: String): List<Entry> = withContext(Dispatchers.IO) {
        sorted(client.children(id).filter { it.folder })
    }

    /** Runs a change, then reloads the list; failures become the note. */
    private fun act(done: String, undo: (() -> Unit)? = null, block: () -> Unit) {
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { block() } }
            note = Note(r.exceptionOrNull()?.let(::say) ?: done, if (r.isSuccess) undo else null)
            forgetListings()
            refresh()
            if (search != null) runSearch()
        }
    }

    // ─── Versions ────────────────────────────────────────────────────────────

    /** Can this account change which version is current, or add one? (Owner, or a share that allows editing.) */
    fun canEdit(e: Entry) = !e.folder && (place == Place.Files || (place == Place.Shared && role == "edit"))
    /** Deleting a version frees the owner's storage, so only the owner can. */
    fun canDeleteVersions(e: Entry) = !e.folder && place == Place.Files

    suspend fun versions(e: Entry): List<FileVersion> = withContext(Dispatchers.IO) { client.versions(e.id) }

    fun restoreVersion(e: Entry, v: FileVersion, onDone: () -> Unit = {}) =
        act("Restored the version from ${shortWhen(v.committedAt)}") { client.restoreVersion(e.id, v.id); scope.launch { onDone() } }

    fun deleteVersion(e: Entry, v: FileVersion, onDone: () -> Unit = {}) =
        act("Version deleted") { client.deleteVersion(v.id); scope.launch { onDone() } }

    /** Decrypts one version into the open cache (once), checked like any download. */
    suspend fun decryptedVersion(e: Entry, v: FileVersion): File {
        if (v.current) return decrypted(e)
        val dir = File(openDir(), v.id).apply { mkdirs() }
        val out = File(dir, e.name.replace('/', '_'))
        if (out.exists()) return out
        val t = TransferState(nextTransfer++, "${e.name} (${shortWhen(v.committedAt)})", upload = false, total = 0)
        transfers.add(t)
        val part = File(dir, ".part")
        val r = runCatching {
            withContext(Dispatchers.IO) {
                client.downloadVersion(e.id, v.id, part.path, object : Transfer {
                    override fun progress(done: Long, total: Long): Boolean { t.done = done; return !t.cancel.get() }
                })
                part.renameTo(out)
            }
        }
        finish(t, r.exceptionOrNull())
        r.getOrThrow()
        return out
    }

    /** Uploads a picked file as the file's newest version (the name stays). */
    fun uploadVersion(e: Entry, uri: Uri, onDone: () -> Unit = {}) {
        val info = describe(uri)
        val t = TransferState(nextTransfer++, e.name, upload = true, total = info.size)
        transfers.add(t)
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    val thumb = if (info.type.startsWith("image/")) thumbnailOf(uri) else null
                    val tmp = File.createTempFile("version", null, context.cacheDir)
                    try {
                        resolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                        client.upload(tmp.path, e.name, e.mediaType ?: info.type, info.modified, null, e.id, thumb, progress(t))
                    } finally { tmp.delete() }
                }
            }
            finish(t, r.exceptionOrNull())
            note = Note(r.exceptionOrNull()?.let(::say) ?: "New version of ${e.name} saved")
            if (r.isSuccess) { forgetListings(); refresh(); onDone() }
        }
    }

    // ─── Search ──────────────────────────────────────────────────────────────

    /** One match: the item, and the folders above it (from the place's top) to show where it is and to go there. */
    class Hit(val entry: Entry, val trail: List<Entry>) {
        val where: String get() = trail.joinToString(" / ") { it.name }
    }

    /** What's being searched for, or null when search is closed. */
    var search by mutableStateOf<String?>(null)
        private set
    var hits by mutableStateOf<List<Hit>>(emptyList())
        private set
    /** Still looking through folders, and how many have been read so far. */
    var searching by mutableStateOf(false)
        private set
    var foldersRead by mutableStateOf(0)
        private set
    /** True when the walk stopped at the limit before reading every folder. */
    var searchCapped by mutableStateOf(false)
        private set

    /** Folder listings read this session (by folder id), and each folder's entry and where it sits. */
    private val listings = HashMap<String, List<Entry>>()
    private val trails = HashMap<String, List<Entry>>()
    private var searchJob: Job? = null

    private fun remember(f: Entry, children: List<Entry>) = synchronized(listings) {
        listings[f.id] = children
        trails.getOrPut(f.id) { if (f.id == live.root?.id) emptyList() else path.toList().dropLast(1) }
    }

    private fun forgetListings() = synchronized(listings) { listings.clear(); trails.clear() }

    fun openSearch() { search = ""; hits = emptyList() }

    /** What a search covers, for its label: the folder open now, else the place. */
    val searchScope: String? get() = if (place == Place.Offline) null else path.lastOrNull()?.name

    fun closeSearch() { searchJob?.cancel(); search = null; hits = emptyList(); searching = false }

    fun searchFor(q: String) { search = q; runSearch() }

    /**
     * Names are only readable here, so the phone walks the place being looked at (or, inside a folder, that folder),
     * folder by folder, and matches the decrypted names itself; folders already read this session aren't fetched
     * again. Offline matches what's kept.
     */
    private fun runSearch() {
        searchJob?.cancel()
        val q = search?.trim().orEmpty()
        if (q.isEmpty()) { hits = emptyList(); searching = false; return }
        val needle = fold(q)
        val within = place
        searchJob = scope.launch {
            delay(200) // typing settles
            hits = emptyList(); foldersRead = 0; searchCapped = false; searching = true
            if (within == Place.Offline) {
                val o = live.offline
                hits = o.files.filter { fold(it.name).contains(needle) }.map { k -> Hit(keptEntry(k), emptyList()) }
                searching = false
                return@launch
            }
            if (!online) { searching = false; return@launch }
            val found = mutableListOf<Hit>()
            val queue = ArrayDeque<Pair<Entry, List<Entry>>>()
            val from = path.toList()
            withContext(Dispatchers.IO) {
                if (from.isNotEmpty()) queue.add(from.last() to from) // inside a folder: it and everything under it
                else if (within == Place.Shared) {
                    val tops = runCatching { client.sharedWithMe() }.getOrDefault(emptyList())
                    shared = tops.associateBy { it.entry.id }
                    for (s in tops) {
                        if (fold(s.entry.name).contains(needle)) found.add(Hit(s.entry, emptyList()))
                        if (s.entry.folder) queue.add(s.entry to listOf(s.entry))
                    }
                } else live.root?.let { queue.add(it to emptyList()) }
            }
            if (found.isNotEmpty()) hits = found.toList()
            var read = 0
            while (queue.isNotEmpty() && isActive) {
                if (read >= SEARCH_FOLDER_LIMIT) { searchCapped = true; break }
                val (f, trail) = queue.removeFirst()
                val kids = synchronized(listings) { listings[f.id] } ?: withContext(Dispatchers.IO) {
                    runCatching { client.children(f.id) }.getOrNull()
                }?.also { synchronized(listings) { listings[f.id] = it; trails[f.id] = trail } } ?: continue
                read++
                var added = false
                for (k in sorted(kids)) {
                    if (fold(k.name).contains(needle)) { found.add(Hit(k, trail)); added = true }
                    if (k.folder) queue.add(k to trail + k)
                }
                foldersRead = read
                if (added) hits = found.toList()
            }
            if (isActive) searching = false
        }
    }

    /** Goes to a folder found by search: its trail becomes the path. */
    fun openHit(h: Hit) {
        if (!h.entry.folder) return
        path.clear(); path.addAll(h.trail); path.add(h.entry)
        closeSearch()
        refresh()
    }

    /** Goes to the folder a file found by search is in. */
    fun showInFolder(h: Hit) {
        path.clear(); path.addAll(h.trail)
        closeSearch()
        refresh()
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

    /** Who the item is shared with now. */
    suspend fun people(e: Entry): List<Share> = withContext(Dispatchers.IO) { client.shares().filter { it.nodeId == e.id } }

    suspend fun setRole(s: Share, edit: Boolean) = withContext(Dispatchers.IO) { client.setRole(s.id, if (edit) "edit" else "view") }

    /** Stops sharing with them, then gives the item and everything inside new keys (can take a moment for a big folder). */
    suspend fun unshare(s: Share) = withContext(Dispatchers.IO) { client.unshare(s.id) }

    // ─── Uploads ─────────────────────────────────────────────────────────────

    /** Files picked or shared from another app go into the folder showing now. */
    fun upload(uris: List<Uri>, into: Entry? = target) {
        if (into == null) { note = Note("Open a folder you can add to first."); return }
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
                if (r.isSuccess && into.id == folder?.id) refresh()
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

    private fun thumbnailOf(uri: Uri): ByteArray? = imageThumbnail(resolver, uri)

    // ─── Downloads ───────────────────────────────────────────────────────────

    /** Where decrypted files are put while they're open; emptied on lock and at start. */
    fun openDir() = File(context.cacheDir, "open")

    /** Decrypts a file into the open cache (once per version) for a preview or another app. */
    suspend fun decrypted(e: Entry): File {
        val dir = File(openDir(), e.revisionId ?: e.id).apply { mkdirs() }
        val out = File(dir, e.name.replace('/', '_'))
        if (out.exists() && out.length() == e.size) return out
        // A copy on the phone of this very version opens without the network
        live.offline.files.find { it.id == e.id && it.revisionId == e.revisionId }?.let { k ->
            withContext(Dispatchers.IO) { live.offline.open(k, out) }
            return out
        }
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
        /** Folders read in one search, at most; enough for big drives without walking forever on a slow connection. */
        const val SEARCH_FOLDER_LIMIT = 2000

        /** Case and accents don't matter when matching names. */
        fun fold(s: String): String = java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")

        /** "23 Dec, 10:05 PM" for a version's time, in the phone's own clock format. */
        fun shortWhen(iso: String?): String = runCatching {
            val i = java.time.Instant.parse(iso)
            val day = i.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
            "$day, " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date.from(i))
        }.getOrDefault("earlier")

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
