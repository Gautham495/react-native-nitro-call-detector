package com.margelo.nitro.nitrocalldetector.extensions

import com.margelo.nitro.nitrocalldetector.CallType

/**
 * Best-effort classification of a call as PSTN vs VoIP based on the
 * package name of the app hosting it.
 *
 * The telecom framework's default carrier phone account is bound to
 * `com.android.phone` (AOSP) or `com.android.server.telecom` (some
 * OEMs). Anything else registering with ConnectionService is a
 * third-party VoIP app — Zoom, WhatsApp, Teams, Meet, Telegram, etc.
 *
 * When we can't identify the source app at all, we return `UNKNOWN`
 * rather than guessing. This happens with some self-managed
 * ConnectionServices that don't expose a PhoneAccount.
 */
internal fun CallType.Companion.fromSourceApp(sourceApp: String?): CallType {
  if (sourceApp == null) {
    return CallType.UNKNOWN
  }
  val isPstn = sourceApp == "com.android.phone" ||
    sourceApp == "com.android.server.telecom" ||
    sourceApp.startsWith("com.google.android.dialer")
  return if (isPstn) CallType.PSTN else CallType.VOIP
}
