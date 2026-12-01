package com.margelo.nitro.nitrocalldetector

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Process-wide registry of active calls.
 *
 * The `InCallService` is instantiated by the OS, not by us, so it
 * cannot hold a direct reference to the `HybridNitroCallDetector`
 * instance. Both sides talk through this singleton instead:
 *
 * - [TelephonyBackend] and [CallDetectorInCallService] call [put] /
 *   [remove] as calls come and go.
 * - [HybridNitroCallDetector] subscribes via [subscribe] to receive the
 *   same updates, and reads [snapshot] for synchronous queries.
 *
 * Guarantees:
 * - The registry only ever holds calls that are NOT disconnected.
 * - Subscribers get one event per real change: identical repeats are
 *   dropped, and a call is announced as disconnected exactly once.
 * - `startedAt` / `connectedAt` are sticky once set for a call id.
 * - Subscribers are always invoked on a dedicated background thread,
 *   in order, never re-entrantly from the caller of [put] / [remove].
 */
internal object CallRegistry {
  private val calls = ConcurrentHashMap<String, CallInfo>()
  private val subscribers = CopyOnWriteArrayList<(CallInfo) -> Unit>()
  private val emitter = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "NitroCallDetector-events").apply { isDaemon = true }
  }

  fun subscribe(listener: (CallInfo) -> Unit) {
    subscribers.add(listener)
  }

  fun unsubscribe(listener: (CallInfo) -> Unit) {
    subscribers.remove(listener)
  }

  fun hasActiveCalls(): Boolean {
    return calls.isNotEmpty()
  }

  /** Active calls, oldest first, so index 0 is stable across reads. */
  fun snapshot(): List<CallInfo> {
    return calls.values.sortedBy { it.startedAt }
  }

  fun get(id: String): CallInfo? {
    return calls[id]
  }

  @Synchronized
  fun put(info: CallInfo) {
    if (info.state == CallState.DISCONNECTED) {
      remove(info)
      return
    }
    val previous = calls[info.id]
    val merged = info.copy(
      remoteHandle = info.remoteHandle ?: previous?.remoteHandle,
      startedAt = previous?.startedAt ?: info.startedAt,
      connectedAt = previous?.connectedAt ?: info.connectedAt,
    )
    if (previous == merged) return
    calls[info.id] = merged
    emit(merged)
  }

  @Synchronized
  fun remove(info: CallInfo) {
    val previous = calls.remove(info.id) ?: return
    emit(
      info.copy(
        state = CallState.DISCONNECTED,
        remoteHandle = info.remoteHandle ?: previous.remoteHandle,
        startedAt = previous.startedAt,
        connectedAt = previous.connectedAt ?: info.connectedAt,
      )
    )
  }

  private fun emit(info: CallInfo) {
    emitter.execute {
      for (subscriber in subscribers) {
        subscriber(info)
      }
    }
  }
}