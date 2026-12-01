package com.margelo.nitro.nitrocalldetector

import android.util.Log
import androidx.annotation.Keep
import com.facebook.proguard.annotations.DoNotStrip
import com.margelo.nitro.NitroModules
import java.lang.ref.WeakReference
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

  init {
    val context = NitroModules.applicationContext
    if (context == null || !TelephonyBackend.start(context)) {
      Log.w(
        TAG,
        "READ_PHONE_STATE not granted. PSTN detection is off until " +
          "the host app declares the permission in AndroidManifest.xml " +
          "and grants it at runtime. See docs/android-setup.md."
      )
    }

    // The registry is process-wide and outlives this object (e.g. across
    // a JS reload), so subscribe weakly and self-remove once collected.
    CallRegistry.subscribe(WeakSubscriber(this))
  }

  override fun isInCall(): Boolean {
    TelephonyBackend.reconcile()
    return CallRegistry.hasActiveCalls()
  }

  override fun getActiveCalls(): Array<CallInfo> {
    TelephonyBackend.reconcile()
    return CallRegistry.snapshot().toTypedArray()
  }

  override fun hasRequiredPermissions(): Boolean {
    val context = NitroModules.applicationContext ?: return false
    return TelephonyBackend.hasReadPhoneState(context)
  }

  override fun addCallListener(callback: (CallInfo) -> Unit): () -> Unit {
    val id = nextListenerId.getAndIncrement()
    listeners[id] = callback
    return { listeners.remove(id) }
  }

  /**
   * Start the Telephony backend if it isn't running yet. Call this from
   * JS after the host app requests `READ_PHONE_STATE` and the user grants
   * it — otherwise PSTN events will not start flowing until the next app
   * launch. Safe to call any number of times.
   */
  override fun refreshPermissions(): Boolean {
    val context = NitroModules.applicationContext ?: return false
    return TelephonyBackend.start(context)
  }

  private fun onCallChanged(info: CallInfo) {
    val snapshot = listeners.values.toList()
    for (listener in snapshot) {
      listener(info)
    }
  }

  private class WeakSubscriber(owner: HybridNitroCallDetector) : (CallInfo) -> Unit {
    private val ownerRef = WeakReference(owner)

    override fun invoke(info: CallInfo) {
      val owner = ownerRef.get()
      if (owner == null) {
        CallRegistry.unsubscribe(this)
      } else {
        owner.onCallChanged(info)
      }
    }
  }

  private companion object {
    private const val TAG = "NitroCallDetector"
  }
}