# OEM quirks

The `InCallService` mechanism is standard Android — it's how Google's own Phone app works. But most Chinese OEMs ship a custom launcher / system UI that treats third-party `InCallService` implementations as spam by default. The user has to explicitly allow your app.

This is not something the library can fix from code. It is a device-level setting.

---

## The universal path

**Settings → Apps → Default apps → Calling accounts** (or "Assisted calling" / "Phone accounts" / "Companion InCallService").

On stock Android, this is on by default for every installed `InCallService`. On MIUI / HyperOS / ColorOS / FuntouchOS / OriginOS, it's off by default and the setting is buried.

Direct users to [dontkillmyapp.com](https://dontkillmyapp.com/) which stays up to date with each OEM's UI changes.

---

## Per-brand

### Xiaomi (MIUI / HyperOS)

Settings → Apps → Manage apps → *your app* → Other permissions → **Assisted calling** → On.
Also: Settings → Battery → App battery saver → *your app* → **No restrictions**.

HyperOS 1.0 and later silently disables the `InCallService` when the app is force-stopped. If `hasRequiredPermissions()` returns `true` but no call events ever arrive, ask the user to open the app once and confirm the toggle.

### Huawei (EMUI / HarmonyOS)

Settings → Apps → *your app* → Permissions → **Call logs** and **Phone** → Allow.
Also: Settings → Battery → App launch → *your app* → **Manage manually** → all switches on.

### Oppo / Realme (ColorOS / RealmeUI)

Settings → Apps → App management → *your app* → Permissions → **Phone** → Allow.
Also: Settings → Battery → *your app* → **Allow background activity**.

### Vivo (FuntouchOS / OriginOS)

Settings → More settings → Applications → Autostart → *your app* → On.
Settings → Battery → High background power consumption → *your app* → Allow.

### OnePlus (OxygenOS)

OnePlus 9 and later follow stock Android — no extra step needed.
Earlier OxygenOS: Settings → Battery → Battery optimization → *your app* → **Don't optimize**.

### Samsung (One UI)

Settings → Apps → *your app* → Battery → **Unrestricted**.
`InCallService` binding itself works out of the box on One UI.

### Stock Android (Pixel, Motorola, Nokia)

No action needed. `InCallService` binds automatically.

---

## Detection

Unfortunately Android does not expose "is my `InCallService` currently bound" to app code. What you can do:

1. Check `hasRequiredPermissions()` — if `false`, request them.
2. Warm-up test: ask the user to place a test call after granting. If `addCallListener` fires within a few seconds, everything is wired. If not, the OEM toggle is off.
3. Prompt the user with a screen linking to [dontkillmyapp.com/](https://dontkillmyapp.com/) with instructions for their specific brand.
