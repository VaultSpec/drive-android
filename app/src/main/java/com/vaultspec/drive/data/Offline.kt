package com.vaultspec.drive.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.vaultspec.drive.core.DriveClient
import me.vaultspec.drive.core.DriveException
import me.vaultspec.drive.core.Entry
import me.vaultspec.drive.core.Transfer
import java.io.File

/** Something marked "Available offline": a file, or a folder and everything in it. */
@Serializable
data class Pin(val id: String, val folder: Boolean, val name: String)

/** A file kept on the phone: the details to list it, and what opens the copy (the record is sealed by the core). */
@Serializable
data class Kept(
    val id: String, val pin: String, val name: String, val mediaType: String?, val size: Long, val modifiedMs: Long?,
    /** The folders between the pinned folder and the file, for "in trip / day 1". */
    val path: List<String>, val revisionId: String, val record: String,
)

@Serializable
private data class Index(val v: Int = 1, val pins: List<Pin> = emptyList(), val files: List<Kept> = emptyList())

/**
 * Offline copies. Each file is kept exactly as the server stores it (still encrypted with its own key, checked like a
 * download first); the list of names, and the records that open the copies, are sealed with the drive key. So the
 * copies on the phone open only with the account's keys, the same ones fingerprint or face unlock brings back.
 */
class Offline(private val dir: File, private val client: DriveClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val indexFile = File(dir, "index")
    private var index: Index = load()

    val pins: List<Pin> get() = index.pins
    val files: List<Kept> get() = index.files

    fun pinned(id: String) = index.pins.any { it.id == id }
    /** Kept on the phone, directly or inside a pinned folder. */
    fun kept(id: String) = index.files.any { it.id == id } || pinned(id)

    @Synchronized fun pin(e: Entry) {
        if (pinned(e.id)) return
        save(index.copy(pins = index.pins + Pin(e.id, e.folder, e.name)))
    }

    /** Stops keeping it: its copies go too (unless another pin still wants them). */
    @Synchronized fun unpin(id: String) {
        val pins = index.pins.filterNot { it.id == id }
        val (gone, stay) = index.files.partition { it.pin == id }
        gone.forEach { data(it).delete() }
        save(index.copy(pins = pins, files = stay))
    }

    /**
     * Brings every pin up to date: new and changed files are downloaded, ones no longer there are removed. Runs
     * while online; a pin that can't be reached (removed, or a share that ended) is dropped.
     */
    fun refresh(progress: (name: String) -> Transfer) {
        for (pin in index.pins.toList()) {
            val want = runCatching { wanted(pin) }.getOrElse { e ->
                if (e is DriveException.Server && (e.status == 404 || e.status == 403)) unpin(pin.id)
                if (e is DriveException.Offline || e is DriveException.SignedOut) throw e
                continue
            }
            for ((e, path) in want) {
                val have = index.files.find { it.id == e.id && it.pin == pin.id }
                if (have != null && have.revisionId == e.revisionId) continue
                val tmp = File(dir, "${e.id}.part")
                val copy = client.saveOffline(e.id, tmp.path, progress(e.name))
                val kept = Kept(e.id, pin.id, e.name, e.mediaType, e.size, e.modifiedMs, path, copy.revisionId, copy.record)
                tmp.renameTo(data(kept))
                synchronized(this) {
                    have?.let { data(it).delete() }
                    save(index.copy(files = index.files.filterNot { it.id == e.id && it.pin == pin.id } + kept))
                }
            }
            synchronized(this) {
                val ids = want.map { it.first.id }.toSet()
                val (gone, stay) = index.files.partition { it.pin == pin.id && it.id !in ids }
                gone.forEach { data(it).delete() }
                if (gone.isNotEmpty()) save(index.copy(files = stay))
            }
        }
    }

    /** The files a pin covers now, with the folders on the way. */
    private fun wanted(pin: Pin): List<Pair<Entry, List<String>>> {
        val top = client.entry(pin.id)
        if (top.inTrash) throw DriveException.Server(404, "in_trash", "In Trash")
        if (!top.folder) return listOf(top to emptyList())
        val out = mutableListOf<Pair<Entry, List<String>>>()
        fun walk(id: String, path: List<String>) {
            for (c in client.children(id)) {
                if (c.folder) walk(c.id, path + c.name) else if (c.revisionId != null) out.add(c to path)
            }
        }
        walk(top.id, emptyList())
        return out
    }

    /** Decrypts a kept file into [out] (the private open cache), with no connection needed. */
    fun open(k: Kept, out: File) = client.openOffline(k.id, k.revisionId, k.record, data(k).path, out.path)

    private fun data(k: Kept) = File(dir, "${k.id}.${k.revisionId}")

    private fun load(): Index = runCatching {
        json.decodeFromString<Index>(String(client.openRecord("offline-index", indexFile.readText())))
    }.getOrDefault(Index())

    private fun save(i: Index) {
        index = i
        val tmp = File(dir, "index.part")
        tmp.writeText(client.sealRecord("offline-index", json.encodeToString(i).toByteArray()))
        tmp.renameTo(indexFile)
    }

    companion object {
        fun dir(accountDir: File) = File(accountDir, "offline").apply { mkdirs() }
    }
}
