# iOS quirks

Everything CallKit does that isn't obvious from the docs, and what this library does about it.

---

## `type` is almost always `unknown`

`CXCallObserver` is intentionally opaque. Apple exposes `hasConnected`, `isOutgoing`, `hasEnded`, `isOnHold` and `uuid` — nothing else. You do not get the remote number, the remote name, the caller ID, the SIP URI, the CallKit provider identifier, or the app that hosts the call. This is not a bug in this library, and it will not change in a future iOS version.

If you need to distinguish PSTN from VoIP on iOS, the workable signals are:

- **Calendar context** — if there's a Zoom / Teams / Meet event in progress, assume VoIP.
- **User selection** — ask once at the start of the call which app they're on.
- **`AVAudioSession.currentRoute`** — sometimes hints at cellular vs VoIP, but unreliable enough that this library does not use it.

---

## First-call miss after cold launch

`CXCallObserver` occasionally does not fire for a call that was **already active** at the moment the app cold-launches. The observer registration happens at HybridObject init; if a call is in progress before that, the delegate will not receive a synthetic "welcome to the current state" event.

Workaround: on cold launch, read `getActiveCalls()` explicitly and treat a non-empty result as an implicit `connected` event. The example app does this in its first `useEffect`.

---

## Simulator lies

`CXCallObserver` does not fire for simulated calls on the iOS Simulator. The simulator has no cellular radio and Apple has not wired the CallKit-integrated apps (FaceTime, WhatsApp, Zoom) to the simulator's audio subsystem. Test on a real device.

---

## Background behaviour

`CXCallObserver` keeps firing while the app is running, including when backgrounded (subject to normal iOS background suspension rules). If your app is fully suspended, events do not queue up — you see the current state via `getActiveCalls()` when the app resumes.

If you need call events to wake up a suspended app, that's outside the scope of this library. VoIP push (PushKit) is the Apple-blessed mechanism, and it requires your own CallKit provider — not compatible with just observing.

---

## Info.plist

None required. `CXCallObserver` is not gated by an `Info.plist` key. No microphone or telephony permission is requested.
