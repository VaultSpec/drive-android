package com.vaultspec.drive.data

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources

/**
 * What to call the device in the app's words ("encrypted on this phone"). A tablet when it has no phone radio and
 * its screen is tablet-sized; a computer on ChromeOS; otherwise a phone (foldables included, which are phones).
 * Read from the whole display, not the window, so split screen doesn't change it.
 */
object DeviceKind {
    @Volatile
    var noun: String = "phone"
        private set

    fun init(context: Context) {
        val pm = context.applicationContext.packageManager
        val smallest = Resources.getSystem().configuration.smallestScreenWidthDp
        noun = when {
            pm.hasSystemFeature(PackageManager.FEATURE_PC) -> "computer"
            !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) && smallest >= 600 -> "tablet"
            else -> "phone"
        }
    }
}
