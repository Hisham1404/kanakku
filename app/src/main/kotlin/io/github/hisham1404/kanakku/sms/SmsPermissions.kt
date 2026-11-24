package io.github.hisham1404.kanakku.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Tells whether Kanakku may read and receive SMS.
 *
 * Both are runtime permissions: the manifest declares them, and the app must ask you for them on
 * screen before Android grants them. The screens ask, with ActivityResultContracts.RequestMultiplePermissions
 * and [missing]; the background work checks [canRead] before it touches the inbox.
 *
 * A build installed from a file, rather than over USB, may find the SMS permissions greyed out
 * until "Allow restricted settings" is turned on in the app's info page (PRD, "Privacy, security
 * and the rules to respect").
 */
object SmsPermissions {
    /** READ_SMS reads the inbox for your history; RECEIVE_SMS catches new messages as they arrive. */
    val ALL: List<String> = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    /** True when Kanakku may read the SMS inbox. */
    fun canRead(context: Context): Boolean = isGranted(context, Manifest.permission.READ_SMS)

    /** True when Kanakku receives new SMS as they arrive. */
    fun canReceive(context: Context): Boolean = isGranted(context, Manifest.permission.RECEIVE_SMS)

    /** True when both permissions are granted. */
    fun allGranted(context: Context): Boolean = ALL.all { isGranted(context, it) }

    /** The permissions still to ask for; empty when both are granted. */
    fun missing(context: Context): List<String> = ALL.filterNot { isGranted(context, it) }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
