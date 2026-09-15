package com.margelo.nitro.nitrocalldetector.extensions

import android.telecom.Call
import com.margelo.nitro.nitrocalldetector.CallState

/**
 * Maps `android.telecom.Call.STATE_*` to `CallState`.
 *
 * Telecom has more granular states than we expose (holding, ringing,
 * pulling, connecting, selecting phone account, audio processing…).
 * We collapse them to the four states the JS API cares about — the
 * subtleties like hold/ringing are not the point of this library.
 * Add a state to the JS API if a real use case appears.
 */
internal fun CallState.Companion.fromTelecomState(state: Int): CallState = when (state) {
  Call.STATE_NEW,
  Call.STATE_RINGING -> CallState.INCOMING
  Call.STATE_CONNECTING,
  Call.STATE_DIALING,
  Call.STATE_SELECT_PHONE_ACCOUNT -> CallState.DIALING
  Call.STATE_ACTIVE,
  Call.STATE_HOLDING,
  Call.STATE_AUDIO_PROCESSING -> CallState.CONNECTED
  Call.STATE_DISCONNECTED,
  Call.STATE_DISCONNECTING -> CallState.DISCONNECTED
  else -> CallState.CONNECTED
}
