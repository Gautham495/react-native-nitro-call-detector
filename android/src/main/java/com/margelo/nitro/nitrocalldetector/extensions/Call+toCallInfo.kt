package com.margelo.nitro.nitrocalldetector.extensions

import android.telecom.Call
import com.margelo.nitro.nitrocalldetector.CallInfo

/**
 * Converts a telecom `Call` into a `CallInfo` snapshot.
 *
 * @param overrideState If provided, uses this state value instead of
 *   `call.details.state`. Useful during transitions where the callback
 *   receives the new state as a parameter before `details.state` is
 *   updated, and during removal where we want to force `DISCONNECTED`.
 */
internal fun Call.toCallInfo(overrideState: Int? = null): CallInfo {
  val details = this.details
  val state = overrideState ?: details.state
  val accountHandle = details.accountHandle
  val sourceApp = accountHandle?.componentName?.packageName
  val remoteHandle = details.handle?.schemeSpecificPart
  // When the call object was created — stable across updates, unlike "now".
  val startedAt = if (details.creationTimeMillis > 0) {
    details.creationTimeMillis.toDouble()
  } else {
    System.currentTimeMillis().toDouble()
  }
  val connectedAt = if (details.connectTimeMillis > 0) {
    details.connectTimeMillis.toDouble()
  } else {
    null
  }
  return CallInfo(
    id = this.hashCode().toString(),
    type = callTypeFromSourceApp(sourceApp),
    state = callStateFromTelecomState(state),
    remoteHandle = remoteHandle,
    sourceApp = sourceApp,
    startedAt = startedAt,
    connectedAt = connectedAt,
  )
}