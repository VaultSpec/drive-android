package com.vaultspec.drive.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Who is signed in, as Cloud described the account. Not secret: names and addresses. */
@Serializable
data class StoredAccount(val id: String, val username: String?, val addresses: List<StoredAddress>) {
    /** Active addresses, the main one first: the same order as the web. */
    val active get() = addresses.filter { it.active }.sortedByDescending { it.main }.map { it.address }
}

@Serializable
data class StoredAddress(val id: String, val address: String, val active: Boolean, val main: Boolean)

/**
 * What this phone keeps between launches, the way Pass and Mail do. Nothing here opens files on its own: the refresh
 * token is sealed with a Keystore key, and the drive and Mail keys only with a Keystore key that needs a fingerprint or
 * face. Without biometrics on, opening the app again asks for the password. Kept out of backups (noBackupFilesDir,
 * allowBackup off).
 */
class Device(private val context: Context) {
    private val dir get() = File(context.noBackupFilesDir, "vaultspec-drive").apply { mkdirs() }
    private val prefs get() = context.getSharedPreferences("vaultspec-drive", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    /** This account's own files on the phone: listings kept for offline, offline copies (erased by [eraseAll]). */
    fun accountDir(accountId: String) = File(dir, accountId).apply { mkdirs() }

    fun loadAccount(): StoredAccount? = File(dir, ACCOUNT).takeIf { it.exists() }
        ?.let { runCatching { json.decodeFromString(StoredAccount.serializer(), it.readText()) }.getOrNull() }

    fun saveAccount(account: StoredAccount) {
        val tmp = File(dir, "$ACCOUNT.tmp")
        tmp.writeText(json.encodeToString(StoredAccount.serializer(), account))
        tmp.renameTo(File(dir, ACCOUNT))
    }

    /** The last name signed in with, to fill in the sign-in form. */
    var lastName: String?
        get() = prefs.getString(LAST_NAME, null)
        set(value) { prefs.edit().apply { if (value == null) remove(LAST_NAME) else putString(LAST_NAME, value) }.apply() }

    // ─── Refresh token: sealed with a Keystore key that needs no authentication ──

    fun saveRefreshToken(token: String?) {
        if (token == null) { prefs.edit().remove(REFRESH).apply(); return }
        val cipher = Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, keystoreKey(TOKEN_KEY, requireAuth = false)) }
        prefs.edit().putString(REFRESH, b64(cipher.iv + cipher.doFinal(token.toByteArray()))).apply()
    }

    fun loadRefreshToken(): String? = runCatching {
        val sealed = unb64(prefs.getString(REFRESH, null) ?: return null)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(TOKEN_KEY, requireAuth = false), GCMParameterSpec(128, sealed, 0, 12))
        cipher.doFinal(sealed, 12, sealed.size - 12).decodeToString()
    }.getOrNull()

    // ─── Photo backup: its narrow keys sealed with a Keystore key that needs no authentication ──

    /**
     * The backup grant (the Camera uploads folder's key and the signing keys), so backup can run while Drive is locked.
     * Only kept while backup is on; turning it off or signing out deletes it and its Keystore key.
     */
    fun saveBackupGrant(grant: String?) {
        if (grant == null) { prefs.edit().remove(GRANT).apply(); deleteKey(BACKUP_KEY); return }
        val cipher = Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, keystoreKey(BACKUP_KEY, requireAuth = false)) }
        prefs.edit().putString(GRANT, b64(cipher.iv + cipher.doFinal(grant.toByteArray()))).commit()
    }

    fun loadBackupGrant(): String? = runCatching {
        val sealed = unb64(prefs.getString(GRANT, null) ?: return null)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(BACKUP_KEY, requireAuth = false), GCMParameterSpec(128, sealed, 0, 12))
        cipher.doFinal(sealed, 12, sealed.size - 12).decodeToString()
    }.getOrNull()

    var backupOn: Boolean
        get() = prefs.getBoolean(BACKUP_ON, false)
        set(value) { prefs.edit().putBoolean(BACKUP_ON, value).commit() }
    var backupMobileData: Boolean
        get() = prefs.getBoolean(BACKUP_MOBILE, false)
        set(value) { prefs.edit().putBoolean(BACKUP_MOBILE, value).apply() }
    var backupCharging: Boolean
        get() = prefs.getBoolean(BACKUP_CHARGING, false)
        set(value) { prefs.edit().putBoolean(BACKUP_CHARGING, value).apply() }
    /** Why backup stopped, for the settings sheet (cleared when it next works). */
    var backupProblem: String?
        get() = prefs.getString(BACKUP_PROBLEM, null)
        set(value) { prefs.edit().apply { if (value == null) remove(BACKUP_PROBLEM) else putString(BACKUP_PROBLEM, value) }.apply() }

    // ─── Biometric unlock: the drive and Mail keys sealed with a key that needs a fingerprint or face ──

    val biometricsEnabled: Boolean get() = prefs.contains(BIOMETRIC_BLOB)

    /** Set when the person said "Not now", so the offer isn't repeated on every sign-in. */
    var biometricsDeclined: Boolean
        get() = prefs.getBoolean(DECLINED, false)
        set(value) { prefs.edit().putBoolean(DECLINED, value).apply() }

    /** A cipher to authorise with BiometricPrompt before storing the keys. */
    fun biometricEncryptCipher(): Cipher {
        deleteKey(BIOMETRIC_KEY)
        return Cipher.getInstance(AES_GCM).apply { init(Cipher.ENCRYPT_MODE, keystoreKey(BIOMETRIC_KEY, requireAuth = true)) }
    }

    /** [keys] is the drive key then the Mail key, 32 bytes each. */
    fun storeBiometricKey(cipher: Cipher, keys: ByteArray) {
        prefs.edit().putString(BIOMETRIC_BLOB, b64(cipher.iv + cipher.doFinal(keys))).apply()
    }

    /** A cipher to authorise before reading the keys, or null if biometrics are off or the key no longer works. */
    fun biometricDecryptCipher(): Cipher? {
        val sealed = prefs.getString(BIOMETRIC_BLOB, null)?.let { unb64(it) } ?: return null
        return try {
            Cipher.getInstance(AES_GCM).apply {
                init(Cipher.DECRYPT_MODE, keystoreKey(BIOMETRIC_KEY, requireAuth = true), GCMParameterSpec(128, sealed, 0, 12))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            // Fingerprints or face changed: the key is gone; the password still works
            disableBiometrics()
            null
        }
    }

    fun readBiometricKey(cipher: Cipher): ByteArray {
        val sealed = unb64(prefs.getString(BIOMETRIC_BLOB, null)!!)
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    fun disableBiometrics() {
        prefs.edit().remove(BIOMETRIC_BLOB).apply()
        deleteKey(BIOMETRIC_KEY)
    }

    /**
     * Signing out removes everything this phone stored for the account. [keepName] keeps only the name for the sign-in
     * form, for when the session ended elsewhere rather than the person signing out here.
     */
    fun eraseAll(keepName: Boolean = false) {
        val name = lastName
        dir.deleteRecursively()
        prefs.edit().clear().apply()
        if (keepName) lastName = name
        deleteKey(TOKEN_KEY)
        deleteKey(BIOMETRIC_KEY)
        deleteKey(BACKUP_KEY)
        Backup.cancel(context)
    }

    private fun keystoreKey(alias: String, requireAuth: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply {
                if (requireAuth) {
                    setUserAuthenticationRequired(true)
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    setInvalidatedByBiometricEnrollment(true)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private fun deleteKey(alias: String) {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias) }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private companion object {
        const val AES_GCM = "AES/GCM/NoPadding"
        const val ACCOUNT = "account.json"
        const val TOKEN_KEY = "vsd.refresh-token"
        const val BIOMETRIC_KEY = "vsd.biometric"
        const val BACKUP_KEY = "vsd.backup"
        const val GRANT = "backup-grant"
        const val BACKUP_ON = "backup-on"
        const val BACKUP_MOBILE = "backup-mobile-data"
        const val BACKUP_CHARGING = "backup-charging"
        const val BACKUP_PROBLEM = "backup-problem"
        const val REFRESH = "refresh"
        const val BIOMETRIC_BLOB = "biometric-blob"
        const val DECLINED = "biometrics-declined"
        const val LAST_NAME = "last-name"
    }
}
