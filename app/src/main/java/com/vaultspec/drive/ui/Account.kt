package com.vaultspec.drive.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.vaultspec.drive.BuildConfig
import com.vaultspec.drive.data.Device
import com.vaultspec.drive.data.DriveSession
import com.vaultspec.drive.data.Servers
import com.vaultspec.drive.data.SignedOutException
import me.vaultspec.drive.core.DriveException
import me.vaultspec.account.AccountClient
import me.vaultspec.account.AccountOfflineException
import me.vaultspec.account.PhoneApproval
import me.vaultspec.account.AccountServerException
import me.vaultspec.account.NameStatus
import me.vaultspec.account.NewAccountResult
import me.vaultspec.account.SignInResult
import me.vaultspec.account.SignedIn
import javax.crypto.Cipher

/** Which screen the app is on, from first launch to an open drive. */
sealed interface Screen {
    data object Welcome : Screen
    data object SignIn : Screen
    class TwoFactor(val pending: SignInResult.TwoFactorRequired) : Screen
    /** Waiting for VaultSpec Authenticator on the person's phone to approve. */
    class Approve(val pending: SignInResult.TwoFactorRequired, val approval: PhoneApproval) : Screen
    data object SignUp : Screen
    class RecoveryKey(val made: NewAccountResult) : Screen
    class OfferBiometrics(val live: DriveSession) : Screen
    /** Opened before on this phone: biometrics or the password open the keys again. */
    class Locked(val name: String, val biometrics: Boolean, val note: String? = null) : Screen
    class Open(val live: DriveSession) : Screen
}

/** What the person sees when something fails. */
class UserException(message: String) : Exception(message)

/**
 * The account side of the app: sign-in and sign-up through the shared VaultSpec account library (the same Rust core
 * and client as Pass), then [DriveSession] for the drive. Survives rotation; the keys are dropped on lock.
 */
class AccountModel(app: Application) : AndroidViewModel(app) {
    /** Files another app shared with Drive, waiting for the person to pick where they go (kept across unlock). */
    var incoming by mutableStateOf<List<android.net.Uri>>(emptyList())

    val device = Device(app)
    // So the phone's approval screen and the sign-in alerts say VaultSpec Drive
    val accounts = AccountClient(BuildConfig.CLOUD_BASE_URL, app = "drive")
    private val servers = Servers(BuildConfig.CLOUD_BASE_URL, BuildConfig.DRIVE_BASE_URL, BuildConfig.MAIL_BASE_URL, BuildConfig.WEB_URL)

    var screen by mutableStateOf(firstScreen())
        private set

    /** The name the last sign-in used, for the forms and the Locked screen. */
    val lastName: String get() = device.lastName.orEmpty()

    private fun firstScreen(): Screen {
        val stored = device.loadAccount() ?: return Screen.Welcome
        return Screen.Locked(stored.username ?: stored.active.firstOrNull() ?: lastName, device.biometricsEnabled)
    }

    fun go(to: Screen) { screen = to }

    // ─── Sign in ───

    /** A username or address and the password. The password never leaves the phone (OPAQUE). */
    suspend fun signIn(name: String, password: String) {
        val r = friendly { accounts.signIn(name.trim(), password) }
        when (r) {
            is SignInResult.Success -> open(r.signedIn, name.trim())
            is SignInResult.TwoFactorRequired -> {
                device.lastName = name.trim()
                // The phone first when one is set up for it; a problem asking it leaves the code
                val phone = runCatching { accounts.askPhone(r) }.getOrNull()
                screen = if (phone != null) Screen.Approve(r, phone) else Screen.TwoFactor(r)
            }
            is SignInResult.Failed -> throw UserException(
                if (r.legacy) "Drive needs a VaultSpec address. Sign in with your username, or move your account over in Pass first."
                else "That name or password isn't right.")
        }
    }

    suspend fun completeTwoFactor(pending: SignInResult.TwoFactorRequired, code: String) {
        val signedIn = friendly(twoFactor = true) { accounts.completeTwoFactor(pending, code) }
        open(signedIn, lastName)
    }

    /**
     * Whether the phone approved yet: once it has, signs in and opens the drive. False while waiting, or when VaultSpec
     * can't be reached for a moment; a denial or expiry ends the wait with a message.
     */
    suspend fun checkPhone(pending: SignInResult.TwoFactorRequired, approval: PhoneApproval): Boolean {
        val approved = try {
            accounts.phoneApproved(pending, approval)
        } catch (e: AccountOfflineException) {
            return false
        } catch (e: AccountServerException) {
            throw UserException(when (e.code) {
                "approval_denied" -> "The sign-in was denied on your phone."
                "approval_expired", "login_expired" -> "The request expired before it was approved."
                else -> e.message ?: "Something went wrong. Try again."
            })
        }
        if (approved) completeTwoFactor(pending, approval.pollToken)
        return approved
    }

    /** A new request to the phone, after a denial or timeout; the code screen if there's no phone to ask. */
    suspend fun askPhoneAgain(pending: SignInResult.TwoFactorRequired) {
        val phone = friendly { accounts.askPhone(pending) }
        screen = if (phone != null) Screen.Approve(pending, phone) else Screen.TwoFactor(pending)
    }

    // ─── Sign up ───

    suspend fun checkName(name: String): NameStatus = accounts.checkName(name)

    suspend fun signUp(name: String, domain: String, password: String, confirmation: String) {
        if (password.length < MIN_PASSWORD) throw UserException("Use at least $MIN_PASSWORD characters.")
        if (password != confirmation) throw UserException("The passwords don't match.")
        val made = friendly(signUp = true) { accounts.signUp(name.trim(), domain, password) }
        device.lastName = made.signedIn.account.mainAddress ?: name.trim()
        screen = Screen.RecoveryKey(made)
    }

    /** After the recovery key was saved. */
    suspend fun finishSignUp(made: NewAccountResult) = open(made.signedIn, device.lastName ?: "")

    // ─── Open, lock, unlock ───

    private suspend fun open(signedIn: SignedIn, name: String) {
        val live = friendly { DriveSession.start(signedIn, accounts, device, servers) }
        if (name.isNotBlank()) device.lastName = name
        screen = if (biometricsAvailable && !device.biometricsEnabled && !device.biometricsDeclined) Screen.OfferBiometrics(live) else Screen.Open(live)
    }

    /** Set by the activity: whether this phone has a fingerprint or face enrolled (strong biometrics). */
    var biometricsAvailable = false

    fun enableBiometrics(live: DriveSession, cipher: Cipher) {
        device.storeBiometricKey(cipher, live.keys)
        device.biometricsDeclined = false
        screen = Screen.Open(live)
    }

    fun declineBiometrics(live: DriveSession) {
        device.biometricsDeclined = true
        screen = Screen.Open(live)
    }

    fun biometricEnrolCipher(): Cipher = device.biometricEncryptCipher()

    fun biometricUnlockCipher(): Cipher? = device.biometricDecryptCipher()

    suspend fun unlockWithBiometrics(cipher: Cipher) {
        val key = device.readBiometricKey(cipher)
        val live = try {
            friendly { DriveSession.resume(key, accounts, device, servers) }
        } catch (e: SignedOutException) {
            device.eraseAll(keepName = true)
            screen = Screen.SignIn
            throw UserException(e.message!!)
        }
        screen = Screen.Open(live)
    }

    /** The password opens the account again (a fresh sign-in, so two-step asks for its code too). */
    suspend fun unlockWithPassword(password: String) {
        val old = device.loadRefreshToken()
        signIn(lastName, password)
        if (old != null) runCatching { accounts.signOut(me.vaultspec.account.AccountSession("", old)) }
    }

    /** Keys out of memory; biometrics or the password bring them back. */
    fun lock() {
        val open = screen as? Screen.Open ?: return
        val name = open.live.account.username ?: open.live.account.active.firstOrNull() ?: lastName
        open.live.forget()
        screen = Screen.Locked(name, device.biometricsEnabled)
    }

    suspend fun signOut() {
        (screen as? Screen.Open)?.live?.signOut() ?: device.eraseAll()
        screen = Screen.SignIn
    }

    /** "Use another account" from the Locked screen: forget this phone's sign-in without unlocking. */
    suspend fun forgetAccount() {
        device.loadRefreshToken()?.let { runCatching { accounts.signOut(me.vaultspec.account.AccountSession("", it)) } }
        device.eraseAll()
        screen = Screen.SignIn
    }

    override fun onCleared() { (screen as? Screen.Open)?.live?.forget() }

    /** Turns the account library's and the Drive core's errors into what the web app says for the same cases. */
    private suspend fun <T> friendly(twoFactor: Boolean = false, signUp: Boolean = false, block: suspend () -> T): T = try {
        block()
    } catch (e: AccountServerException) {
        throw UserException(when {
            e.status == 429 -> "Too many tries. Wait a minute and try again."
            twoFactor && (e.status == 401 || e.code == "invalid_code") -> "That code didn't work. Try the newest one."
            signUp && e.status == 409 -> "That name was just taken. Try another."
            else -> e.message ?: "Something went wrong. Try again."
        })
    } catch (e: DriveException) {
        throw UserException(when (e) {
            is DriveException.Offline -> "Can't reach VaultSpec. Check your connection."
            is DriveException.Server -> if (e.status == 429) "Too many tries. Wait a minute and try again." else e.text
            is DriveException.SignedOut -> "You were signed out. Sign in again."
            else -> e.message ?: "Something went wrong. Try again."
        })
    } catch (e: java.io.IOException) {
        throw UserException(e.message ?: "Can't reach VaultSpec. Check your connection.")
    }

    companion object {
        const val MIN_PASSWORD = 10
        val DOMAINS = listOf("vaultspecmail.com", "vaultspec.me")
        val NAME_PROBLEM = mapOf(
            "too_short" to "Use at least 3 letters or digits.",
            "too_long" to "Use 32 characters or fewer.",
            "bad_character" to "Use only letters a–z, digits, and . - _",
            "bad_start" to "Start with a letter.",
            "bad_end" to "End with a letter or digit.",
            "double_separator" to "Don't put . - _ next to each other.",
            "reserved" to "That name is reserved.",
        )
    }
}
