package com.vaultspec.drive.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.vaultspec.account.AccountClient
import me.vaultspec.account.AccountServerException
import me.vaultspec.account.AccountSession
import me.vaultspec.account.SignedIn
import me.vaultspec.account.VaultSpecAccount
import me.vaultspec.drive.core.DriveClient
import me.vaultspec.drive.core.DriveException
import me.vaultspec.drive.core.Entry
import me.vaultspec.drive.core.Tokens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.security.SecureRandom

/** Where the app's servers are (BuildConfig, so debug builds can point at a local stack). */
data class Servers(val cloud: String, val drive: String, val mail: String, val web: String)

/**
 * A signed-in drive on this phone. The account library signs in and opens the account's "drive" and "mail" product
 * keys; everything after that (keys down the folder tree, names, uploads, downloads, links) happens in the Drive core,
 * the same Rust code the desktop app uses, checked against the web's format. The server only sees ciphertext.
 */
class DriveSession private constructor(
    session: AccountSession,
    account: StoredAccount,
    /** The drive key then the Mail key. In memory while unlocked; on disk only behind biometrics. */
    internal val keys: ByteArray,
    private val accounts: AccountClient,
    internal val device: Device,
    servers: Servers,
) {
    @Volatile var session = session
        private set
    var account = account
        private set


    val client: DriveClient = DriveClient(
        servers.drive, servers.mail, servers.web, account.id, account.active,
        keys.copyOfRange(0, 32), keys.copyOfRange(32, 64), Bridge(),
    )

    /** My files, once the drive has been reached; null while the phone is offline (only offline copies open). */
    var root by androidx.compose.runtime.mutableStateOf<Entry?>(null)
        private set

    /** Files kept on this phone for offline use. */
    val offline = Offline(Offline.dir(device.accountDir(account.id)), client)

    /** The core asks for the token on its own threads; renewing goes through the account library once. */
    private inner class Bridge : Tokens {
        override fun accessToken(): String = session.accessToken
        override fun renew(): String = runBlocking {
            try {
                renewShared(accounts, device).also { session = it }.accessToken
            } catch (e: AccountServerException) {
                throw DriveException.SignedOut()
            } catch (e: java.io.IOException) {
                throw DriveException.Offline(e.message ?: "offline")
            }
        }
    }

    private suspend fun open() = withContext(Dispatchers.IO) {
        root = client.start()
        device.saveAccount(account)
        device.saveRefreshToken(session.refreshToken)
        // New keys left unfinished after someone was removed (here or on another device). It reads the whole tree, so
        // it runs apart from opening
        Thread({ runCatching { client.finishRemovals() } }, "finish-removals").start()
    }

    /** Opened offline: tries the drive again (a fresh session first if there wasn't one). True once it's reachable. */
    suspend fun reconnect(): Boolean {
        if (root != null) return true
        return runCatching {
            if (session.accessToken.isEmpty()) {
                session = withContext(Dispatchers.IO) { renewShared(accounts, device) }
                account = stored(accounts.account(session))
            }
            open()
        }.onFailure { if (it is AccountServerException && it.status == 401) throw SignedOutException() }.isSuccess
    }

    /** Signs this phone out: the session ends at Cloud, and the keys and everything stored here are erased. */
    suspend fun signOut() {
        // The stored refresh token is the newest (photo backup may have renewed it since this session started)
        runCatching { accounts.signOut(AccountSession(session.accessToken, device.loadRefreshToken() ?: session.refreshToken)) }
        forget()
        device.eraseAll()
    }

    /** Locks: the keys leave memory; the session and the biometric copy stay. */
    fun forget() {
        keys.fill(0)
        runCatching { client.destroy() }
    }

    companion object {
        private val renewing = Any()

        /**
         * A fresh session from the stored refresh token. Cloud rotates refresh tokens and each works once, and the open
         * app and photo backup both renew, so they take turns and always start from the newest one stored.
         */
        fun renewShared(accounts: AccountClient, device: Device): AccountSession = synchronized(renewing) {
            val refresh = device.loadRefreshToken() ?: throw AccountServerException(401, "unauthorized", "Sign in again.")
            runBlocking { accounts.refresh(AccountSession("", refresh)) }.also { device.saveRefreshToken(it.refreshToken) }
        }

        private fun stored(a: VaultSpecAccount) = StoredAccount(a.id, a.username,
            a.addresses.map { StoredAddress(it.id, it.address.lowercase(), it.active, it.main) })

        private fun random32() = ByteArray(32).also { SecureRandom().nextBytes(it) }

        /** After sign-in or sign-up: open the drive and Mail keys (made here the first time), then the drive. */
        suspend fun start(signedIn: SignedIn, accounts: AccountClient, device: Device, servers: Servers): DriveSession {
            val drive = accounts.productKey(signedIn, "drive") ?: random32().also { accounts.setProductKey(signedIn, "drive", it) }
            val mail = accounts.productKey(signedIn, "mail") ?: random32().also { accounts.setProductKey(signedIn, "mail", it) }
            return DriveSession(signedIn.session, stored(signedIn.account), drive + mail, accounts, device, servers).apply { open() }
        }

        /**
         * Opening the app again with the keys from biometrics: a fresh session from the stored refresh token. With no
         * connection it still opens, offline, so the copies kept on the phone can be read; [reconnect] picks up later.
         */
        suspend fun resume(keys: ByteArray, accounts: AccountClient, device: Device, servers: Servers): DriveSession {
            val refresh = device.loadRefreshToken() ?: throw SignedOutException()
            val session = try {
                withContext(Dispatchers.IO) { renewShared(accounts, device) }
            } catch (e: AccountServerException) {
                if (e.status == 401) throw SignedOutException() else throw e
            } catch (e: java.io.IOException) {
                val known = device.loadAccount() ?: throw e
                return DriveSession(AccountSession("", refresh), known, keys, accounts, device, servers)
            }
            val live = DriveSession(session, stored(accounts.account(session)), keys, accounts, device, servers)
            try { live.open() } catch (e: DriveException.Offline) { /* opens offline; reconnect() tries again */ }
            return live
        }
    }
}

/** The stored session no longer works (signed out elsewhere, or the password changed): sign in again. */
class SignedOutException : Exception("You were signed out. Sign in again to open your files.")
