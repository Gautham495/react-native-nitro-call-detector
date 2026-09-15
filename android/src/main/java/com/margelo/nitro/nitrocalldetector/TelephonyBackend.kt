package com.margelo.nitro.nitrocalldetector

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

/**
 * PSTN-only backend using the standard Telephony APIs.
 *
 * This backend needs only the `READ_PHONE_STATE` permission and NO
 * service declaration in the host app manifest. It is the default
 * detection surface — a call detector that doesn't touch the telecom
 * framework at all.
 *
 * On API 31+ this uses [TelephonyCallback], the modern replacement.
 * On older devices it falls back to [PhoneStateListener], which is
 * deprecated but still works.
 *
 * Only reports PSTN calls. VoIP calls go through [CallDetectorInCallService]
 * which is off by default; see docs/android-setup.md for how to opt in.
 */
internal class TelephonyBackend(private val context: Context) {

  private val telephony: TelephonyManager? =
    context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
  private val executor = Executors.newSingleThreadExecutor()

  private var currentCallId: String? = null
  private var callback: Any? = null
  @Suppress("DEPRECATION")
  private var legacyListener: PhoneStateListener? = null

  fun start() {
    val tm = telephony ?: return
    if (!hasReadPhoneState()) return

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val cb = ModernCallback()
      callback = cb
      tm.registerTelephonyCallback(executor, cb)
    } else {
      @Suppress("DEPRECATION")
      val listener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
          handleStateChange(state, phoneNumber)
        }
      }
      legacyListener = listener
      @Suppress("DEPRECATION")
      tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
    }
  }

  fun stop() {
    val tm = telephony ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      (callback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
      callback = null
    } else {
      @Suppress("DEPRECATION")
      legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
      legacyListener = null
    }
  }

  fun hasReadPhoneState(): Boolean {
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED
  }

  @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
  private inner class ModernCallback :
    TelephonyCallback(),
    TelephonyCallback.CallStateListener {
    override fun onCallStateChanged(state: Int) {
      handleStateChange(state, null)
    }
  }

  private fun handleStateChange(state: Int, phoneNumber: String?) {
    val now = System.currentTimeMillis().toDouble()
    when (state) {
      TelephonyManager.CALL_STATE_RINGING -> {
        val id = generateId()
        currentCallId = id
        CallRegistry.put(
          CallInfo(
            id = id,
            type = CallType.PSTN,
            state = CallState.INCOMING,
            remoteHandle = phoneNumber,
            sourceApp = null,
            startedAt = now,
            connectedAt = null,
          )
        )
      }
      TelephonyManager.CALL_STATE_OFFHOOK -> {
        val id = currentCallId ?: generateId().also { currentCallId = it }
        val existing = CallRegistry.get(id)
        CallRegistry.put(
          CallInfo(
            id = id,
            type = CallType.PSTN,
            state = CallState.CONNECTED,
            remoteHandle = existing?.remoteHandle ?: phoneNumber,
            sourceApp = null,
            startedAt = existing?.startedAt ?: now,
            connectedAt = now,
          )
        )
      }
      TelephonyManager.CALL_STATE_IDLE -> {
        val id = currentCallId ?: return
        val existing = CallRegistry.get(id)
        currentCallId = null
        CallRegistry.remove(
          CallInfo(
            id = id,
            type = CallType.PSTN,
            state = CallState.DISCONNECTED,
            remoteHandle = existing?.remoteHandle,
            sourceApp = null,
            startedAt = existing?.startedAt ?: now,
            connectedAt = existing?.connectedAt,
          )
        )
      }
    }
  }

  private fun generateId(): String {
    return "pstn-" + System.currentTimeMillis().toString(36)
  }
}
