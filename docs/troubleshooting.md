# Troubleshooting

Symptom-first. Find your symptom, follow the hypothesis, apply the fix.

---

## Symptom: `addCallListener` never fires on iOS

**Hypothesis**: `NitroModules.createHybridObject('CallDetector')` is being called before the JS runtime is fully wired, and the observer registration is silently failing.

**Fix**: Make sure you import `CallDetector` from `react-native-nitro-call-detector` at module scope in a file that's imported from your app's root, and that you're actually calling `addCallListener` at some point. The observer is created lazily at first `createHybridObject` — if nothing ever touches it, no observer, no events.

---

## Symptom: `addCallListener` never fires on Android

**Hypothesis 1**: `READ_PHONE_STATE` was not granted, or was granted but the backend hasn't picked it up yet.
**Fix**: Request via `PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE)`, then call `CallDetector.refreshPermissions()`. Verify with `hasRequiredPermissions()`. On cold launch after the grant, the backend picks it up automatically — `refreshPermissions()` is only needed during the same session.

**Hypothesis 2**: You want VoIP calls and did not add the `InCallService` declaration to your app manifest.
**Fix**: See [Android setup](./android-setup.md) — the library ships zero manifest declarations by default. VoIP requires you to declare the `CallDetectorInCallService` component in your app manifest.

**Hypothesis 3**: You did declare the `InCallService` but the OEM disabled it.
**Fix**: See [OEM quirks](./oem-quirks.md). This is device-side, not code-side.

**Hypothesis 4**: The library manifest is empty (as designed) but you thought it wasn't.
**Fix**: Run `./gradlew :app:processDebugManifest` and inspect `app/build/intermediates/merged_manifests/debug/AndroidManifest.xml`. If `READ_PHONE_STATE` isn't there, add it to your app manifest — the library will not add it for you.

---

## Symptom: Zoom / WhatsApp calls detected on iOS but not Android

**Hypothesis**: The library manifest is missing `INCLUDE_SELF_MANAGED_CALLS=true`.

**Fix**: This library ships that meta-data by default. If you're overriding the `InCallService` entry in your host app's manifest, make sure to keep:

```xml
<meta-data
    android:name="android.telecom.INCLUDE_SELF_MANAGED_CALLS"
    android:value="true" />
```

Zoom and WhatsApp both use self-managed ConnectionServices, which are hidden from `InCallService` implementations that don't opt in.

---

## Symptom: `type` is always `unknown` on iOS

**Not a bug.** CallKit hides call type from observers. See [iOS quirks](./ios-quirks.md).

---

## Symptom: `remoteHandle` is undefined for PSTN on Android

**Hypothesis**: `READ_CALL_LOG` is not granted.

**Fix**: `READ_CALL_LOG` is a Play Store restricted permission — you need Google approval to ship an app that declares it. Most apps don't need the remote number for PSTN calls; consider whether you actually do. VoIP call handles come through without it.

If you need it: add `<uses-permission android:name="android.permission.READ_CALL_LOG" />` to your **host app's** manifest (not this library — the library intentionally strips it via `tools:node="remove"`), and request it at runtime yourself.

---

## Symptom: Events arrive out of order

**This should not happen.** The library dispatches events in the order they arrive from `CXCallObserver` (iOS main queue) and `InCallService` (telecom binder thread), serialized through Nitro's callback layer.

If you see out-of-order events (e.g. `disconnected` before `connected`), file an issue with:

- The device and OS version
- The `sourceApp` (Android) or best guess of the calling app (iOS)
- The exact sequence of events observed

---

## Symptom: App crashes at startup with `HybridCallDetectorSpec not found`

**Hypothesis**: `nitrogen` was not run, or `nitrogen/generated/` is not on disk.

**Fix**: `yarn nitrogen` at the library root. Verify `nitrogen/generated/ios/swift/HybridCallDetectorSpec.swift` and `nitrogen/generated/android/kotlin/com/margelo/nitro/calldetector/HybridCallDetectorSpec.kt` exist.

If you're consuming this from npm and the files aren't in `node_modules/react-native-nitro-call-detector/nitrogen/generated/`, that's a packaging bug — file an issue.

---
