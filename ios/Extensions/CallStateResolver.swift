import CallKit

/**
 * Maps a `CXCall`'s flags to a `CallState`.
 *
 * CallKit exposes state as boolean flags (`isOutgoing`, `hasConnected`,
 * `hasEnded`) rather than an enum. The precedence used here matches
 * the natural lifecycle: ended > connected > outgoing-not-connected
 * (dialing) > default (incoming).
 *
 * `hasEnded` is handled by the caller before this is invoked, since
 * an ended call is removed from the active set entirely.
 */
enum CallStateResolver {
  static func from(call: CXCall) -> CallState {
    if call.hasConnected {
      return .connected
    }
    if call.isOutgoing {
      return .dialing
    }
    return .incoming
  }
}
