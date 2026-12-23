package com.vaultspec.drive

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.vaultspec.drive.ui.AccountModel
import com.vaultspec.drive.ui.DriveRoot
import com.vaultspec.drive.ui.DriveTheme

/** A FragmentActivity so the biometric prompt can show. */
class MainActivity : FragmentActivity() {
    private val model: AccountModel by viewModels()
    private var leftAt = 0L

    /** Drive locks itself after this long out of sight; the keys leave memory until biometrics or the password. */
    private val lockAfterMs = 10 * 60_000L

    private val appVisibility = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) { leftAt = SystemClock.elapsedRealtime() }
        override fun onStart(owner: LifecycleOwner) {
            if (leftAt != 0L && SystemClock.elapsedRealtime() - leftAt >= lockAfterMs) model.lock()
            leftAt = 0L
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.vaultspec.drive.data.DeviceKind.init(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ProcessLifecycleOwner.get().lifecycle.addObserver(appVisibility)
        if (savedInstanceState == null) takeShared(intent)
        setContent { DriveTheme { DriveRoot(model) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    /** "Share to Drive" from another app: hold the files until the person chooses the folder. */
    private fun takeShared(intent: Intent?) {
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) model.incoming = uris
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(appVisibility)
        super.onDestroy()
    }
}
