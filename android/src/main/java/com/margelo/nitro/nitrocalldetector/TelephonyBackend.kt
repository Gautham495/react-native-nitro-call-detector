package com.margelo.nitro.nitrocalldetector

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.util.UUID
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
 * deprecated but still works. Both deliver the current state once on
 * registration, so a call that is already in progress when the app
 * cold-launches is picked up.
 *
 * Process-wide singleton: registering twice (a second HybridObject after
 * a JS reload, or `refreshPermissions()` called more than once) would
 * otherwise produce duplicate callbacks and orphaned calls.
 *
 * Only reports PSTN calls. VoIP calls go through [CallDetectorInCallService]
 * which is off by default; see docs/android-setup.md for how to opt in.
 */
internal object TelephonyBackend {
  private const val TAG = "NitroCallDetector"
  private const val RECONCILE_MIN_INTERVAL_MS = 250L

  private val lock = Any()
  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "NitroCallDetector-telephony").apply { isDaemon = true }
  }

  private var appContext: Context? = null
  private var telephony: TelephonyManager? = null
  private var started = false
  private var currentCallId: String? = null
  private var lastReconcileAt = 0L

  private var callback: Any? = null
  @Suppress("DEPRECATION")
  private var legacyListener: PhoneStateListener? = null

  fun hasReadPhoneState(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED
  }

  /**
   * Start observing. Idempotent. Returns `true` if the backend is
   * running after this call.
   */
  fun start(context: Context): Boolean {
    synchronized(lock) {
      if (started) return true

      val app = context.applicationContext ?: context
      if (!hasReadPhoneState(app)) return false
      val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        ?: return false

      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val cb = ModernCallback()
          tm.registerTelephonyCallback(executor, cb)
          callback = cb
        } else {
          registerLegacyListener(tm)
        }
      } catch (e: Exception) {
        // SecurityException (permission revoked mid-flight) or devices
        // without telephony support.
        Log.w(TAG, "Could not register for call state changes", e)
        return false
      }

      appContext = app
      telephony = tm
      started = true
      return true
    }
  }

  fun stop() {
    synchronized(lock) {
      val tm = telephony
      if (started && tm != null) {
        try {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (callback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
          } else {
            @Suppress("DEPRECATION")
            legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
          }
        } catch (e: Exception) {
          Log.w(TAG, "Could not unregister call state listener", e)
        }
      }
      callback = null
      legacyListener = null
      started = false
    }
  }

  /**
   * Belt-and-braces: ask the system for the current call state and feed
   * it through the same state machine as the callbacks. Covers any
   * transition the callback missed (process frozen, callback dropped).
   * No-op when nothing changed. Throttled, so it is cheap to call from
   * every synchronous read.
   */
  fun reconcile() {
    val (tm, context) = synchronized(lock) {
      if (!started) return
      val now = SystemClock.elapsedRealtime()
      if (now - lastReconcileAt < RECONCILE_MIN_INTERVAL_MS) return
      lastReconcileAt = now
      Pair(telephony ?: return, appContext ?: return)
    }
    if (!hasReadPhoneState(context)) return

    val state = try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        tm.callStateForSubscription
      } else {
        @Suppress("DEPRECATION")
        tm.callState
      }
    } catch (e: Exception) {
      return
    }
    handleStateChange(state, null)
  }

  @RequiresApi(Build.VERSION_CODES.S)
  private class ModernCallback :
    TelephonyCallback(),
    TelephonyCallback.CallStateListener {
    override fun onCallStateChanged(state: Int) {
      handleStateChange(state, null)
    }
  }

  /**
   * `PhoneStateListener()` binds to the Looper of the thread that creates
   * it, so create and register it on the main thread.
   */
  @Suppress("DEPRECATION")
  private fun registerLegacyListener(tm: TelephonyManager) {
    Handler(Looper.getMainLooper()).post {
      synchronized(lock) {
        if (legacyListener != null) return@post
        try {
          val listener = object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
              executor.execute { handleStateChange(state, phoneNumber) }
            }
          }
          tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
          legacyListener = listener
        } catch (e: Exception) {
          Log.w(TAG, "Could not register legacy call state listener", e)
          started = false
        }
      }
    }
  }

  /**
   * Telephony only exposes one aggregate state for the whole device, so
   * this tracks a single PSTN "session". Idempotent: feeding the same
   * state twice changes nothing.
   */
  private fun handleStateChange(state: Int, phoneNumber: String?) {
    synchronized(lock) {
      val now = System.currentTimeMillis().toDouble()
      when (state) {
        TelephonyManager.CALL_STATE_RINGING -> {
          // Already tracking a call: either a repeat of RINGING, or call
          // waiting on top of an active call. Keep the existing session —
          // replacing it would orphan the call we already reported.
          if (currentCallId != null) return
          val id = generateId()
          currentCallId = id
          CallRegistry.put(
            CallInfo(
              id = id,
              type = CallType.PSTN,
              state = CallState.INCOMING,
              remoteHandle = phoneNumber?.takeIf { it.isNotEmpty() },
              sourceApp = null,
              startedAt = now,
              connectedAt = null,
            )
          )
        }
        TelephonyManager.CALL_STATE_OFFHOOK -> {
          val id = currentCallId ?: generateId().also { currentCallId = it }
          val existing = CallRegistry.get(id)
          if (existing?.state == CallState.CONNECTED) return
          CallRegistry.put(
            CallInfo(
              id = id,
              type = CallType.PSTN,
              state = CallState.CONNECTED,
              remoteHandle = existing?.remoteHandle ?: phoneNumber?.takeIf { it.isNotEmpty() },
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
  }

  private fun generateId(): String {
    return "pstn-" + UUID.randomUUID().toString()
  }
}