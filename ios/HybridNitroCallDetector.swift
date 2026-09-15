import CallKit
import Foundation
import NitroModules

/**
 * iOS implementation of `CallDetector`.
 *
 * Uses `CXCallObserver` to observe all CallKit calls: cellular (PSTN)
 * and any VoIP app that integrates with CallKit. The observer runs on
 * the main queue; all snapshot state is mutated only from there.
 */
final class HybridNitroCallDetector: HybridNitroCallDetectorSpec {
  private let observer = CXCallObserver()
  private var activeCalls: [UUID: CallInfo] = [:]
  private var listeners: [Int: (CallInfo) -> Void] = [:]
  private var nextListenerId: Int = 0

  // Delegate object kept separate from `self` so the CallKit delegate
  // relationship doesn't force this class to be `NSObject`-derived.
  private lazy var delegate: CallObserverDelegate = CallObserverDelegate(owner: self)

  override init() {
    super.init()
    observer.setDelegate(delegate, queue: .main)
  }

  // MARK: - Spec

  func isInCall() throws -> Bool {
    return !activeCalls.isEmpty
  }

  func getActiveCalls() throws -> [CallInfo] {
    return Array(activeCalls.values)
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
    let id = nextListenerId
    nextListenerId += 1
    listeners[id] = callback
    return { [weak self] in
      self?.listeners.removeValue(forKey: id)
    }
  }

  // MARK: - Internal (called by CallObserverDelegate on main queue)

  func handleCallChanged(_ call: CXCall) {
    let now = Date().timeIntervalSince1970 * 1000

    if call.hasEnded {
      let previous = activeCalls[call.uuid]
      let info = CallInfo(
        id: call.uuid.uuidString,
        type: .unknown,
        state: .disconnected,
        remoteHandle: nil,
        sourceApp: nil,
        startedAt: previous?.startedAt ?? now,
        connectedAt: previous?.connectedAt
      )
      activeCalls.removeValue(forKey: call.uuid)
      emit(info)
      return
    }

    let state = CallStateResolver.from(call: call)
    let previous = activeCalls[call.uuid]
    let connectedAt: Double? = {
      if call.hasConnected {
        return previous?.connectedAt ?? now
      }
      return previous?.connectedAt
    }()
    let info = CallInfo(
      id: call.uuid.uuidString,
      type: .unknown,
      state: state,
      remoteHandle: nil,
      sourceApp: nil,
      startedAt: previous?.startedAt ?? now,
      connectedAt: connectedAt
    )
    activeCalls[call.uuid] = info
    emit(info)
  }

  private func emit(_ info: CallInfo) {
    // Snapshot listeners before invoking so removal during callback
    // doesn't mutate the collection we're iterating.
    let snapshot = Array(listeners.values)
    for listener in snapshot {
      listener(info)
    }
  }
}
