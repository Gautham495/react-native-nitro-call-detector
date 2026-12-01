package com.margelo.nitro.nitrocalldetector

import android.telecom.Call
import android.telecom.InCallService
import androidx.annotation.Keep
import com.facebook.proguard.annotations.DoNotStrip
import com.margelo.nitro.nitrocalldetector.extensions.toCallInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * `InCallService` implementation that publishes call state changes
 * to [CallRegistry].
 *
 * **OPT-IN.** This service is NOT declared in the library's manifest.
 * It only runs if the host app explicitly declares it in their own
 * `AndroidManifest.xml` — see `docs/android-setup.md`. Without that
 * declaration, this class exists in the AAR but is never instantiated.
 *
 * The telecom framework instantiates and manages this service when
 * declared — we never construct it ourselves. Do not add HybridObject
 * references here; use [CallRegistry] as the bridge.
 *
 * Callbacks are held per-call so we can unregister them on removal.
 */
@Keep
@DoNotStrip
class CallDetectorInCallService : InCallService() {

  private val callbacks = ConcurrentHashMap<Call, Call.Callback>()

  override fun onCallAdded(call: Call) {
    super.onCallAdded(call)
    val callback = object : Call.Callback() {
      override fun onStateChanged(call: Call, state: Int) {
        // The registry turns a DISCONNECTED state into a removal.
        CallRegistry.put(call.toCallInfo(overrideState = state))
      }

      override fun onDetailsChanged(call: Call, details: Call.Details) {
        CallRegistry.put(call.toCallInfo())
      }
    }
    call.registerCallback(callback)
    callbacks[call] = callback
    CallRegistry.put(call.toCallInfo())
  }

  override fun onCallRemoved(call: Call) {
    super.onCallRemoved(call)
    callbacks.remove(call)?.let { call.unregisterCallback(it) }
    CallRegistry.remove(call.toCallInfo(overrideState = Call.STATE_DISCONNECTED))
  }

  /**
   * If telecom tears the service down without sending `onCallRemoved`
   * for every call, don't leave those calls stuck as "active".
   */
  override fun onDestroy() {
    for ((call, callback) in callbacks) {
      call.unregisterCallback(callback)
      CallRegistry.remove(call.toCallInfo(overrideState = Call.STATE_DISCONNECTED))
    }
    callbacks.clear()
    super.onDestroy()
  }
}