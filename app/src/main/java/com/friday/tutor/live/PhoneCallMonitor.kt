package com.friday.tutor.live

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Watches normal (cellular) phone calls while talking with Friday. Uses only read-only phone state;
 * it never answers, rejects or interferes with calls (including emergency calls).
 * Caller number/name is available only when the user allowed call-log and contacts permissions.
 */
@Suppress("DEPRECATION")
class PhoneCallMonitor(
    private val ctx: Context,
    private val onRinging: (caller: String?) -> Unit,
    private val onInCall: () -> Unit,
    private val onIdle: () -> Unit,
) {
    private val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private var last = TelephonyManager.CALL_STATE_IDLE

    private val listener = object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            if (state == last) return
            val prev = last
            last = state
            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> onRinging(nameFor(phoneNumber))
                TelephonyManager.CALL_STATE_OFFHOOK -> onInCall()
                TelephonyManager.CALL_STATE_IDLE -> if (prev != TelephonyManager.CALL_STATE_IDLE) onIdle()
            }
        }
    }

    fun start(): Boolean {
        if (tm == null) return false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            true
        } catch (e: Exception) { false }
    }

    fun stop() {
        try { tm?.listen(listener, PhoneStateListener.LISTEN_NONE) } catch (_: Exception) {}
    }

    private fun nameFor(number: String?): String? {
        if (number.isNullOrBlank()) return null
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try {
                val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
                ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) return c.getString(0)
                }
            } catch (_: Exception) {}
        }
        return number
    }
}
