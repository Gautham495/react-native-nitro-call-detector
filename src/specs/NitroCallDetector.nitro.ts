import type { HybridObject } from 'react-native-nitro-modules';

/**
 * The kind of call being observed.
 *
 * - `pstn`: A cellular / carrier voice call.
 * - `voip`: A VoIP call, typically hosted by a third-party app that
 *   integrates with CallKit (iOS) or ConnectionService (Android).
 * - `unknown`: Call detected, but the type could not be determined
 *   (common on iOS where CallKit does not expose this to observers).
 */
export type CallType = 'pstn' | 'voip' | 'unknown';

/**
 * The current lifecycle state of a call.
 *
 * - `incoming`: Ringing, not yet answered.
 * - `dialing`: Outgoing, not yet connected.
 * - `connected`: In progress — audio is (or should be) flowing.
 * - `disconnected`: The call has ended.
 */
export type CallState = 'incoming' | 'dialing' | 'connected' | 'disconnected';

/**
 * A snapshot of a single call at the moment it was observed.
 *
 * Field availability varies by platform — see the README's
 * "Field availability" table.
 */
export interface CallInfo {
  /** Stable identifier for this call. */
  id: string;
  /** Best-effort classification. */
  type: CallType;
  /** Current lifecycle state. */
  state: CallState;
  /**
   * Best-effort remote party identifier (phone number or SIP URI).
   * Never present on iOS. May be absent on Android without the right
   * permissions or when the hosting app does not expose it.
   */
  remoteHandle?: string;
  /**
   * Package name of the app hosting the call (Android VoIP mode only).
   * Undefined on iOS.
   */
  sourceApp?: string;
  /** Unix epoch milliseconds when the call was first observed. */
  startedAt: number;
  /** Unix epoch milliseconds when the call transitioned to `connected`. */
  connectedAt?: number;
}

/**
 * Observes phone calls on the device.
 *
 * ## Default behaviour: PSTN only
 *
 * Out of the box this library detects only cellular (PSTN) calls.
 * That's the safe default — it needs one non-restricted permission
 * (`READ_PHONE_STATE`) on Android, and no permissions on iOS. No
 * `InCallService`, no calling-app intent filter, nothing that would
 * mark your app as a "calling app" in Google Play's eyes.
 *
 * ## Enabling VoIP detection
 *
 * To also detect VoIP calls (WhatsApp, Zoom, Teams, Google Meet, etc)
 * on Android, the host app opts in by declaring an `InCallService` in
 * its own `AndroidManifest.xml`. See `docs/android-setup.md`.
 *
 * On iOS, VoIP detection is bundled with PSTN detection — CallKit
 * exposes both through the same observer and there is no way to
 * separate them. If you don't want VoIP events on iOS, filter them
 * out in your listener callback.
 *
 * ## Permissions
 *
 * This library does NOT request runtime permissions. Use your app's
 * existing permission flow (`PermissionsAndroid` from React Native,
 * `react-native-permissions`, or your own module) and call
 * `refreshPermissions()` after granting.
 */
export interface NitroCallDetector extends HybridObject<{
  ios: 'swift';
  android: 'kotlin';
}> {
  /**
   * Whether at least one call is currently active.
   */
  isInCall(): boolean;

  /**
   * Snapshot of all currently active calls.
   */
  getActiveCalls(): CallInfo[];

  /**
   * Whether the required runtime permissions are granted.
   */
  hasRequiredPermissions(): boolean;

  /**
   * Android only. Call this after the host app requests
   * `READ_PHONE_STATE` and the user grants it. Returns `true` if
   * the backend is now active. No-op on iOS — always returns `true`.
   */
  refreshPermissions(): boolean;

  /**
   * Subscribe to call state changes. Returns an unsubscribe function.
   */
  addCallListener(callback: (call: CallInfo) => void): () => void;
}
