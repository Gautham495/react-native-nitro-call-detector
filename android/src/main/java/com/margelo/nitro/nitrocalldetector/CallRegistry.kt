package com.margelo.nitro.nitrocalldetector

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Process-wide registry of active calls.
 *
 * The `InCallService` is instantiated by the OS, not by us, so it
 * cannot hold a direct reference to the `HybridCallDetector` instance.
 * Both sides talk through this singleton instead:
 *
 * - [CallDetectorInCallService] calls [put] / [remove] as the telecom
 *   framework adds and removes calls.
 * - [HybridCallDetector] subscribes via [subscribe] to receive the
 *   same updates, and reads [snapshot] for synchronous queries.
 *
 * Subscribers are called on whichever thread the telecom framework
 * used — Nitro's Promise/callback layer handles the JS-thread hop.
 */
internal object CallRegistry {
  private val calls = ConcurrentHashMap<String, CallInfo>()
  private val subscribers = CopyOnWriteArrayList<(CallInfo) -> Unit>()

  fun subscribe(listener: (CallInfo) -> Unit) {
    subscribers.add(listener)
  }

  fun unsubscribe(listener: (CallInfo) -> Unit) {
    subscribers.remove(listener)
  }

  fun hasActiveCalls(): Boolean {
    return calls.isNotEmpty()
  }

  fun snapshot(): List<CallInfo> {
    return calls.values.toList()
  }

  fun get(id: String): CallInfo? {
    return calls[id]
  }

  fun put(info: CallInfo) {
    calls[info.id] = info
    emit(info)
  }

  fun remove(info: CallInfo) {
    calls.remove(info.id)
    emit(info)
  }

  private fun emit(info: CallInfo) {
    for (subscriber in subscribers) {
      subscriber(info)
    }
  }
}
