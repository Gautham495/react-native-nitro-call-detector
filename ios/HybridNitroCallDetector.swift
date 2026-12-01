import CallKit
import Foundation
import NitroModules
import UIKit

/**
 * iOS implementation of `CallDetector`.
 *
 * Uses `CXCallObserver` to observe all CallKit calls: cellular (PSTN)
 * and any VoIP app that integrates with CallKit.
 *
 * `CXCallObserver` only delivers delegate callbacks while the process is
 * executing. Anything that happened before the observer existed (cold
 * launch during a call) or while the app was suspended is not reliably
 * replayed. The delegate stream alone is therefore NOT a source of truth.
 * State is reconciled against `observer.calls`:
 *
 *  - at init, plus a few delayed retries (a brand-new observer's `calls`
 *    list is filled asynchronously by the system and can be empty for a
 *    moment after creation),
 *  - on every `isInCall()` / `getActiveCalls()` read,
 *  - whenever the app becomes active.
 *
 * Every difference found by a reconcile is also emitted to listeners, so
 * the event stream and the snapshot can never disagree.
 *
 * Threading: Nitro calls the spec methods on the JS thread, CallKit calls
 * the delegate on the main queue. All mutable state is guarded by `lock`.
 * Listener callbacks are always invoked from the main queue.
 */
final class HybridNitroCallDetector: HybridNitroCallDetectorSpec {
  private let lock = NSLock()
  private var observer = CXCallObserver()
  private var activeCalls: [UUID: CallInfo] = [:]
  private var listeners: [Int: (CallInfo) -> Void] = [:]
  private var nextListenerId: Int = 0
  private var foregroundToken: NSObjectProtocol?
  private var lastObserverRefresh = Date.distantPast

  // Delegate object kept separate from `self` so the CallKit delegate
  // relationship doesn't force this class to be `NSObject`-derived.
  private lazy var delegate: CallObserverDelegate = CallObserverDelegate(owner: self)

  /// Delays (seconds) for the follow-up reconciles after a new observer is created.
  private static let settleDelays: [TimeInterval] = [0.25, 1.0, 3.0]
  /// Don't rebuild the observer more often than this on rapid active/inactive flips.
  private static let minObserverRefreshInterval: TimeInterval = 5.0

  override init() {
    super.init()
    observer.setDelegate(delegate, queue: .main)

    // Pick up calls that were already in progress before we existed.
    reconcile()
    scheduleSettleReconciles()

    foregroundToken = NotificationCenter.default.addObserver(
      forName: UIApplication.didBecomeActiveNotification,
      object: nil,
      queue: .main
    ) { [weak self] _ in
      self?.handleDidBecomeActive()
    }
  }

  deinit {
    if let foregroundToken {
      NotificationCenter.default.removeObserver(foregroundToken)
    }
  }

  // MARK: - Spec

  func isInCall() throws -> Bool {
    reconcile()
    lock.lock()
    defer { lock.unlock() }
    return !activeCalls.isEmpty
  }

  func getActiveCalls() throws -> [CallInfo] {
    reconcile()
    lock.lock()
    defer { lock.unlock() }
    // Oldest first, so `[0]` is stable across reads.
    return activeCalls.values.sorted { $0.startedAt < $1.startedAt }
  }

  func hasRequiredPermissions() throws -> Bool {
    // CallKit observation requires no permissions on iOS.
    return true
  }

  func refreshPermissions() throws -> Bool {
    // No-op on iOS — nothing to refresh.
    return true
  }

  func addCallListener(callback: @escaping (CallInfo) -> Void) throws -> () -> Void {
    lock.lock()
    let id = nextListenerId
    nextListenerId += 1
    listeners[id] = callback
    lock.unlock()

    return { [weak self] in
      guard let self else { return }
      self.lock.lock()
      self.listeners.removeValue(forKey: id)
      self.lock.unlock()
    }
  }

  // MARK: - Internal (called by CallObserverDelegate on main queue)

  func handleCallChanged(_ call: CXCall) {
    let now = Date().timeIntervalSince1970 * 1000
    var event: CallInfo?

    lock.lock()
    let previous = activeCalls[call.uuid]
    if call.hasEnded {
      // Only announce the end of a call we were tracking. This also
      // swallows CallKit's duplicate "ended" callbacks.
      if previous != nil {
        activeCalls.removeValue(forKey: call.uuid)
        event = Self.makeDisconnected(uuid: call.uuid, previous: previous, now: now)
      }
    } else {
      let state = CallStateResolver.from(call: call)
      // One event per transition: skip repeats of a state we already hold
      // (CallKit repeats callbacks, and a reconcile may have got here first).
      if previous == nil || previous?.state.rawValue != state.rawValue {
        let info = Self.makeInfo(call: call, previous: previous, now: now)
        activeCalls[call.uuid] = info
        event = info
      }
    }
    lock.unlock()

    if let event {
      emit(event)
    }
  }

  // MARK: - Reconciliation

  /**
   * The app may have been suspended, so callbacks may have been missed.
   *
   * 1. Reconcile right away against the observer we already have.
   * 2. Build a fresh observer (Apple DTS recommends recreating it on return
   *    to the foreground, since a long-lived one can hold stale calls), give
   *    it a moment to fill its `calls` list, then swap it in and reconcile
   *    again.
   */
  private func handleDidBecomeActive() {
    reconcile()

    let now = Date()
    lock.lock()
    let shouldRefresh = now.timeIntervalSince(lastObserverRefresh) >= Self.minObserverRefreshInterval
    if shouldRefresh {
      lastObserverRefresh = now
    }
    lock.unlock()
    guard shouldRefresh else { return }

    let fresh = CXCallObserver()
    fresh.setDelegate(delegate, queue: .main)

    DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
      guard let self else { return }
      self.lock.lock()
      let old = self.observer
      self.observer = fresh
      self.lock.unlock()
      old.setDelegate(nil, queue: nil)

      self.reconcile()
      self.scheduleSettleReconciles()
    }
  }

  private func scheduleSettleReconciles() {
    for delay in Self.settleDelays {
      DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
        self?.reconcile()
      }
    }
  }

  /**
   * Bring `activeCalls` in line with `observer.calls` and tell listeners
   * about every difference. Safe to call from any thread, and cheap when
   * nothing changed.
   */
  private func reconcile() {
    lock.lock()
    let current = observer
    lock.unlock()

    let live = current.calls.filter { !$0.hasEnded }
    let liveIds = Set(live.map { $0.uuid })
    let now = Date().timeIntervalSince1970 * 1000
    var events: [CallInfo] = []

    lock.lock()
    // Calls we think are active but the system no longer lists: they ended
    // while we weren't looking.
    for (uuid, previous) in activeCalls where !liveIds.contains(uuid) {
      activeCalls.removeValue(forKey: uuid)
      events.append(Self.makeDisconnected(uuid: uuid, previous: previous, now: now))
    }
    // Calls the system lists that we never saw, or last saw in an older state.
    for call in live {
      let previous = activeCalls[call.uuid]
      let state = CallStateResolver.from(call: call)
      if let previous, previous.state.rawValue == state.rawValue { continue }
      let info = Self.makeInfo(call: call, previous: previous, now: now)
      activeCalls[call.uuid] = info
      events.append(info)
    }
    lock.unlock()

    guard !events.isEmpty else { return }
    // Never call back into JS re-entrantly from a synchronous getter:
    // always deliver from the main queue.
    DispatchQueue.main.async { [weak self] in
      guard let self else { return }
      for event in events {
        self.emit(event)
      }
    }
  }

  // MARK: - Helpers

  private static func makeInfo(call: CXCall, previous: CallInfo?, now: Double) -> CallInfo {
    let connectedAt: Double? = call.hasConnected
      ? (previous?.connectedAt ?? now)
      : previous?.connectedAt
    return CallInfo(
      id: call.uuid.uuidString,
      type: .unknown,
      state: CallStateResolver.from(call: call),
      remoteHandle: nil,
      sourceApp: nil,
      startedAt: previous?.startedAt ?? now,
      connectedAt: connectedAt
    )
  }

  private static func makeDisconnected(uuid: UUID, previous: CallInfo?, now: Double) -> CallInfo {
    return CallInfo(
      id: uuid.uuidString,
      type: .unknown,
      state: .disconnected,
      remoteHandle: nil,
      sourceApp: nil,
      startedAt: previous?.startedAt ?? now,
      connectedAt: previous?.connectedAt
    )
  }

  private func emit(_ info: CallInfo) {
    // Snapshot listeners before invoking so removal during callback
    // doesn't mutate the collection we're iterating.
    lock.lock()
    let snapshot = Array(listeners.values)
    lock.unlock()
    for listener in snapshot {
      listener(info)
    }
  }
}