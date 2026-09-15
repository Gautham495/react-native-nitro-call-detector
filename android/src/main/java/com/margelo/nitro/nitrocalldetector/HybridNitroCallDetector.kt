package com.margelo.nitro.nitrocalldetector

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.Keep
import androidx.core.content.ContextCompat
import com.facebook.proguard.annotations.DoNotStrip
import com.margelo.nitro.NitroModules
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android implementation of `CallDetector`.
 *
 * PSTN detection is the default and requires only `READ_PHONE_STATE`
 * in the host app's manifest. VoIP detection additionally requires the
 * host app to declare an `InCallService` — see docs/android-setup.md.
 *
 * Both backends publish through [CallRegistry]. If the host app never
 * declared `READ_PHONE_STATE`, this class stays inert and logs one
 * warning on init so misconfigured hosts have a paper trail.
 */
@Keep
@DoNotStrip
class HybridNitroCallDetector : HybridNitroCallDetectorSpec() {

  private val listeners = ConcurrentHashMap<Int, (CallInfo) -> Unit>()
  private val nextListenerId = AtomicInteger(0)
  private val telephony: TelephonyBackend?

  init {
    val context = NitroModules.applicationContext
    telephony = if (context != null) TelephonyBackend(context) else null

    if (telephony != null) {
      if (telephony.hasReadPhoneState()) {
        telephony.start()
      } else {
        Log.w(
          TAG,
          "READ_PHONE_STATE not granted. PSTN detection is off until " +
            "the host app declares the permission in AndroidManifest.xml " +
            "and grants it at runtime. See docs/android-setup.md."
        )
      }
    }

    CallRegistry.subscribe(::onCallChanged)
  }

  override fun isInCall(): Boolean {
    return CallRegistry.hasActiveCalls()
  }

  override fun getActiveCalls(): Array<CallInfo> {
    return CallRegistry.snapshot().toTypedArray()
  }

  override fun hasRequiredPermissions(): Boolean {
    val context = NitroModules.applicationContext ?: return false
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED
  }

  override fun addCallListener(callback: (CallInfo) -> Unit): () -> Unit {
    val id = nextListenerId.getAndIncrement()
    listeners[id] = callback
    return { listeners.remove(id) }
  }

  /**
   * Retry starting the Telephony backend. Call this from JS after
   * the host app requests `READ_PHONE_STATE` and the user grants it —
   * otherwise PSTN events will not start flowing until the next app
   * launch. No-op if already started or if the permission is still
   * missing.
   */
  override fun refreshPermissions(): Boolean {
    val backend = telephony ?: return false
    if (!backend.hasReadPhoneState()) return false
    backend.start()
    return true
  }

  private fun onCallChanged(info: CallInfo) {
    val snapshot = listeners.values.toList()
    for (listener in snapshot) {
      listener(info)
    }
  }

  private companion object {
    private const val TAG = "NitroCallDetector"
  }
}
