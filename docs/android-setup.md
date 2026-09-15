# Android setup

This library ships with an **empty Android manifest by default**. That is deliberate — declaring telephony permissions or an `InCallService` in a library manifest would leak into every host app that installs the package, marking them as "calling apps" on Google Play whether they wanted it or not.

You opt in by adding a few lines to **your app's** `AndroidManifest.xml`.

Two levels:

- **PSTN only** — cellular calls, one permission, zero Play Store risk.
- **PSTN + VoIP** — adds WhatsApp / Zoom / Teams / Meet detection, requires declaring an `InCallService`.

---

## Level 1 — PSTN only (recommended default)

Detects only cellular calls. Requires one non-restricted permission.

### `android/app/src/main/AndroidManifest.xml`

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.READ_PHONE_STATE" />

    <application>
        <!-- your existing activities and services -->
    </application>
</manifest>
```

### Request the runtime permission (Android 6+)

Use your app's existing permission flow. React Native has `PermissionsAndroid` built in:

```ts
import { PermissionsAndroid, Platform } from 'react-native';
import { CallDetector } from 'react-native-nitro-call-detector';

async function enableCallDetection() {
  if (Platform.OS !== 'android') return;

  const granted = await PermissionsAndroid.request(
    PermissionsAndroid.PERMISSIONS.READ_PHONE_STATE,
    {
      title: 'Call detection',
      message: 'This app detects incoming and outgoing calls to trigger note-taking.',
      buttonPositive: 'OK',
    }
  );

  if (granted === PermissionsAndroid.RESULTS.GRANTED) {
    // Kick the native backend so it starts observing right now,
    // without waiting for the next app launch.
    CallDetector.refreshPermissions();
  }
}
```

### Play Store readiness

- `READ_PHONE_STATE` is not a restricted permission. You will not need Google approval.
- The data safety form should list it under **Personal info → Phone number** (if you use `remoteHandle` — which requires `READ_CALL_LOG`, see below) or under **App activity → Other user-generated content** (if you only use call state).
- Do not declare `READ_CALL_LOG` unless you truly need the remote phone number for PSTN calls. It **is** restricted and needs a Play Console declaration explaining why.

**That's it for PSTN.** Nothing else needed.

---

## Level 2 — Adding VoIP detection

Detects WhatsApp, Zoom, Teams, Google Meet, Telegram, Signal — any app that registers with Android's telecom framework via `ConnectionService`.

Adds two things to your manifest: the `InCallService` component and its intent filter. Google will see your app declares `InCallService`. This does **not** automatically mean rejection — plenty of legitimate apps declare it — but it does mean:

1. Your app will show up in **Settings → Apps → Default apps → Calling accounts** on the user's phone.
2. Play Console reviewers may ask what the service is for.
3. On some Chinese OEM ROMs (MIUI, ColorOS, HyperOS), the service is off by default and the user has to toggle it on.

If any of those is a dealbreaker, stick with Level 1.

### `android/app/src/main/AndroidManifest.xml`

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.READ_PHONE_STATE" />

    <application>
        <!-- your existing activities and services -->

        <service
            android:name="com.margelo.nitro.calldetector.CallDetectorInCallService"
            android:permission="android.permission.BIND_INCALL_SERVICE"
            android:exported="true">
            <meta-data
                android:name="android.telecom.IN_CALL_SERVICE_UI"
                android:value="false" />
            <meta-data
                android:name="android.telecom.INCLUDE_EXTERNAL_CALLS"
                android:value="true" />
            <meta-data
                android:name="android.telecom.INCLUDE_SELF_MANAGED_CALLS"
                android:value="true" />
            <intent-filter>
                <action android:name="android.telecom.InCallService" />
            </intent-filter>
        </service>
    </application>
</manifest>
```

**What each meta-data does:**

| Key | Purpose |
|---|---|
| `IN_CALL_SERVICE_UI` = `false` | You are not replacing the phone dialer UI. Required. |
| `INCLUDE_EXTERNAL_CALLS` = `true` | Include calls originating from paired external devices (Wear OS watches, cars). Optional. |
| `INCLUDE_SELF_MANAGED_CALLS` = `true` | **Required for Zoom, WhatsApp, and most modern VoIP apps.** Without this, only the default phone account fires events. |

### Play Console notes

- In the data safety form, list this under **App activity → Other user-generated content**.
- Be ready to answer "why do you need `InCallService`" if a reviewer asks. Standard answer: "to detect incoming and outgoing calls for [note-taking / compliance / meeting join] functionality; no call content is recorded through this API." (True — `InCallService` doesn't give you audio.)
- Test on a Xiaomi / Vivo / Oppo device before shipping. See [OEM quirks](./oem-quirks.md).

---

## Removing the setup later

If you enabled Level 2 and want to go back to PSTN only, just delete the `<service>` block from your manifest. No code changes needed. The `CallDetectorInCallService` class stays in the AAR but is never instantiated by the OS if it's not declared.

---

## What's actually in the library manifest

Nothing:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android" />
```

That's the whole file. Everything else — permissions, services, activities — is on you. This is the trade-off for Play Store safety: the library can't accidentally leak declarations into an app that didn't ask for them.
