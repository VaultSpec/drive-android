package com.vaultspec.drive.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vaultspec.drive.BuildConfig
import com.vaultspec.drive.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.vaultspec.account.AccountClient
import me.vaultspec.account.AccountServerException
import me.vaultspec.drive.core.BackupClient
import me.vaultspec.drive.core.DriveException
import me.vaultspec.drive.core.Tokens
import me.vaultspec.drive.core.Transfer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Photo backup: photos and videos from the camera (DCIM) go into "Camera uploads", encrypted on the phone first.
 * Off until turned on. It runs as WorkManager jobs (a new photo starts one, and an hourly one catches anything
 * missed), on Wi-Fi unless mobile data is allowed, and only while charging if asked. It keeps going after a restart.
 *
 * While Drive is locked the full keys aren't available, so backup runs with a narrow grant made while unlocked: the
 * Camera uploads folder's key and the signing keys (see BackupClient in drive-core). Each photo is backed up once,
 * kept by its MediaStore id and a hash of its bytes (so a copy of a photo already backed up isn't sent again).
 */
object Backup {
    const val FOLDER = "Camera uploads"
    const val RUN = "photo-backup"
    private const val PERIODIC = "photo-backup-hourly"
    private const val WATCH = "photo-backup-watch"
    private const val CHANNEL = "photo-backup"

    private fun constraints(device: Device) = Constraints.Builder()
        .setRequiredNetworkType(if (device.backupMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
        .setRequiresCharging(device.backupCharging)
        .build()

    /** Turned on, or its settings changed: the hourly job, the watch for new photos, and a run now. */
    fun schedule(context: Context, settingsChanged: Boolean = false) {
        val device = Device(context)
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.HOURS).setConstraints(constraints(device)).build())
        runNow(context, if (settingsChanged) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
        watch(context, ExistingWorkPolicy.REPLACE)
    }

    internal fun runNow(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        WorkManager.getInstance(context).enqueueUniqueWork(RUN, policy,
            OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(constraints(Device(context)))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build())
    }

    /** Wakes when the photo or video library changes (a content trigger fires once, so each run sets the next). */
    internal fun watch(context: Context, policy: ExistingWorkPolicy) {
        val trigger = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(5, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WATCH, policy,
            OneTimeWorkRequestBuilder<BackupWatchWorker>().setConstraints(trigger).build())
    }

    /** Turned off or signed out: no more jobs. (The grant is deleted by the caller.) */
    fun cancel(context: Context) {
        val wm = WorkManager.getInstance(context)
        listOf(RUN, PERIODIC, WATCH).forEach { wm.cancelUniqueWork(it) }
    }

    /** Turns backup off on this phone: the jobs stop and the narrow keys are deleted. What was backed up stays. */
    fun turnOff(context: Context) {
        val device = Device(context)
        device.backupOn = false
        device.backupProblem = null
        cancel(context)
        device.saveBackupGrant(null)
    }

    /**
     * Made while unlocked: finds or makes Camera uploads in My files and stores the narrow keys for it. Run when backup is
     * turned on, and each time the app opens with backup on (the folder may have been trashed or its keys changed).
     */
    suspend fun setUp(live: DriveSession) = withContext(Dispatchers.IO) {
        val root = live.root ?: throw DriveException.Offline("offline")
        val client = live.client
        val folder = client.children(root.id).firstOrNull { it.folder && it.name == FOLDER } ?: client.createFolder(root.id, FOLDER)
        val grant = client.backupGrant(folder.id)
        if (grant != live.device.loadBackupGrant()) live.device.saveBackupGrant(grant)
        live.device.backupProblem = null
    }

    /** How many photos and videos are backed up (for the settings sheet). */
    fun count(context: Context): Int = Device(context).loadAccount()?.let { State.load(stateFile(context, it.id)).ids.size } ?: 0

    internal fun stateFile(context: Context, accountId: String) = File(Device(context).accountDir(accountId), "backup.json")

    /** The camera's photos and videos, oldest first. */
    internal fun camera(resolver: ContentResolver): List<Media> {
        val found = ArrayList<Media>()
        for ((collection, video) in listOf(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to false,
                                           MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to true)) {
            val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
                                  MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED,
                                  MediaStore.MediaColumns.DATE_ADDED)
            resolver.query(collection, columns, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                           arrayOf("DCIM/%"), null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val taken = c.getLong(4).takeIf { it > 0 } ?: (c.getLong(5) * 1000).takeIf { it > 0 }
                    found += Media(id, ContentUris.withAppendedId(collection, id), c.getString(1) ?: "$id",
                                   c.getString(2) ?: if (video) "video/mp4" else "image/jpeg", c.getLong(3), taken, c.getLong(6), video)
                }
            }
        }
        return found.sortedWith(compareBy({ it.added }, { it.id }))
    }

    internal class Media(val id: Long, val uri: Uri, val name: String, val mediaType: String, val size: Long,
                         val takenMs: Long?, val added: Long, val video: Boolean)

    /** What's backed up: MediaStore id → hash of the bytes. Not secret (ids and hashes, no names), kept per account. */
    @Serializable
    internal class State(val v: Int = 1, val ids: MutableMap<String, String> = HashMap()) {
        fun save(file: File) {
            val tmp = File(file.path + ".part")
            tmp.writeText(json.encodeToString(serializer(), this))
            tmp.renameTo(file)
        }
        companion object {
            private val json = Json { ignoreUnknownKeys = true }
            fun load(file: File): State = runCatching { json.decodeFromString(serializer(), file.readText()) }.getOrElse { State() }
        }
    }

    internal fun notification(context: Context, done: Int, total: Int): ForegroundInfo {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Photo backup", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_backup)
            .setContentTitle("Backing up photos")
            .setContentText("${done + 1} of $total")
            .setProgress(total, done, false)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return ForegroundInfo(7301, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    /** A small JPEG preview for the photo or video (sealed like the file, as uploads from the app do). */
    internal fun thumbnail(resolver: ContentResolver, m: Media): ByteArray? =
        if (!m.video) imageThumbnail(resolver, m.uri)
        else runCatching {
            val bmp = resolver.loadThumbnail(m.uri, Size(480, 480), null)
            ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 72, it) }.toByteArray()
        }.getOrNull()
}

/** One backup pass: everything in the camera not backed up yet. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private companion object { val running = java.util.concurrent.atomic.AtomicBoolean(false) }

    override suspend fun doWork(): Result {
        DeviceKind.init(applicationContext)
        // The hourly job and the one a new photo starts can overlap; one pass at a time
        if (!running.compareAndSet(false, true)) return Result.success()
        try { return withContext(Dispatchers.IO) { pass() } } finally { running.set(false) }
    }

    private suspend fun pass(): Result {
        val context = applicationContext
        val device = Device(context)
        if (!device.backupOn) return Result.success()
        val account = device.loadAccount() ?: return Result.success()
        val grant = device.loadBackupGrant() ?: run {
            device.backupProblem = "Open Drive to finish setting up photo backup."
            return Result.success()
        }
        val resolver = context.contentResolver
        val stateFile = Backup.stateFile(context, account.id)
        val state = Backup.State.load(stateFile)
        val waiting = runCatching { Backup.camera(resolver) }.getOrElse {
            device.backupProblem = "Drive can't see your photos. Allow access to photos and videos in the ${DeviceKind.noun}'s settings."
            return Result.success()
        }.filter { it.id.toString() !in state.ids }
        if (waiting.isEmpty()) { device.backupProblem = null; return Result.success() }

        runCatching { setForeground(Backup.notification(context, 0, waiting.size)) }
        val accounts = AccountClient(BuildConfig.CLOUD_BASE_URL, app = "web")
        var token = ""
        val tokens = object : Tokens {
            override fun accessToken() = token
            override fun renew(): String = try {
                DriveSession.renewShared(accounts, device).accessToken.also { token = it }
            } catch (e: AccountServerException) {
                if (e.status == 401) throw DriveException.SignedOut() else throw DriveException.Failed(e.message ?: "")
            } catch (e: IOException) {
                throw DriveException.Offline(e.message ?: "offline")
            }
        }
        val client = try {
            BackupClient(BuildConfig.DRIVE_BASE_URL, BuildConfig.MAIL_BASE_URL, account.id, grant, tokens)
        } catch (e: DriveException) {
            Backup.turnOff(context)
            device.backupProblem = "Photo backup stopped. Turn it on again to set it up."
            return Result.failure()
        }
        val known = state.ids.values.toHashSet()
        try {
            tokens.renew()
            for ((i, m) in waiting.withIndex()) {
                if (isStopped) return Result.retry()
                setProgress(workDataOf("done" to i, "total" to waiting.size))
                runCatching { setForeground(Backup.notification(context, i, waiting.size)) }
                val hash = runCatching { hashOf(resolver, m.uri) }.getOrNull() ?: continue // deleted since, or unreadable
                if (hash !in known) {
                    val pfd = runCatching { resolver.openFileDescriptor(m.uri, "r") }.getOrNull() ?: continue
                    pfd.use {
                        client.uploadFd(it.fd, m.name, m.mediaType, m.takenMs, Backup.thumbnail(resolver, m), object : Transfer {
                            override fun progress(done: Long, total: Long) = !isStopped
                        })
                    }
                    known += hash
                }
                state.ids[m.id.toString()] = hash
                state.save(stateFile)
            }
            setProgress(workDataOf("done" to waiting.size, "total" to waiting.size))
            device.backupProblem = null
            return Result.success()
        } catch (e: DriveException.Offline) {
            return Result.retry()
        } catch (e: DriveException.Cancelled) {
            return Result.retry()
        } catch (e: DriveException.SignedOut) {
            Backup.turnOff(context)
            device.backupProblem = "Photo backup stopped because this ${DeviceKind.noun} was signed out."
            return Result.failure()
        } catch (e: DriveException) {
            // The folder was trashed or its keys changed: the next unlock makes a new grant (Backup.setUp)
            device.backupProblem = when {
                e is DriveException.Server && e.code == "storage_full" -> "Your storage is full, so new photos aren't backed up."
                e is DriveException.Server && e.status in listOf(403, 404, 409) -> "Camera uploads was moved or removed. Open Drive to carry on."
                e.message?.contains("keys were changed") == true -> "Open Drive to carry on backing up."
                else -> "Backup will try again later."
            }
            return Result.failure()
        } finally {
            client.destroy()
        }
    }

    private fun hashOf(resolver: ContentResolver, uri: Uri): String {
        val md = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)!!.use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Fires when the photo library changes: starts a pass and watches again. */
class BackupWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        DeviceKind.init(applicationContext)
        if (!Device(applicationContext).backupOn) return Result.success()
        Backup.runNow(applicationContext)
        Backup.watch(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
