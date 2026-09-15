import CallKit
import Foundation

/**
 * NSObject-derived delegate for `CXCallObserver`.
 *
 * Kept in its own file so `HybridCallDetector` doesn't need to
 * subclass `NSObject` just to satisfy the CallKit delegate protocol.
 * Weakly references the owning HybridObject so a retained observer
 * doesn't extend the HybridObject's lifetime.
 */
final class CallObserverDelegate: NSObject, CXCallObserverDelegate {
  private weak var owner: HybridNitroCallDetector?

  init(owner: HybridNitroCallDetector) {
    self.owner = owner
    super.init()
  }

  func callObserver(_ observer: CXCallObserver, callChanged call: CXCall) {
    owner?.handleCallChanged(call)
  }
}
