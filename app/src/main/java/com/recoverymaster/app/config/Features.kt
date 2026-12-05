package com.recoverymaster.app.config

/**
 * One place to turn whole features on/off at compile time.
 *
 * SMS_BACKUP is off because Google Play Protect blocks installing a sideloaded app that
 * requests READ_SMS/RECEIVE_SMS (and the default-SMS-app role) unless the person turns off
 * its scanning first — not something this app should ask its own user to do. The SMS code
 * (collect/SmsCollector.kt, restore/SmsRestorer.kt, SmsRoleComponents.kt) is kept in the
 * project, just not wired up or declared in the manifest, so it isn't part of the compiled
 * app at all right now.
 *
 * To bring SMS backup/restore back (e.g. once the app is signed and distributed in a way
 * Play Protect doesn't flag): set this to true, and uncomment the matching
 * "SMS (currently disabled, see Features.SMS_BACKUP)" block in AndroidManifest.xml.
 */
object Features {
    const val SMS_BACKUP = false
}
