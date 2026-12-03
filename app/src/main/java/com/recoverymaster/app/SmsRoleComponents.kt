package com.recoverymaster.app

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import com.recoverymaster.app.ui.AppTheme
import com.recoverymaster.app.work.Notifications

/*
 * Android only lets the default SMS app write messages, and only lets an app become the
 * default SMS app if it has the four components below. Recovery Master holds that role
 * only for the few minutes it takes to restore SMS; the user then switches back.
 */

fun openDefaultAppsSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Incoming SMS while this app is default: save it so nothing is lost, and remind the user to switch back. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return
        val address = parts[0].displayOriginatingAddress
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, parts.joinToString("") { it.displayMessageBody ?: "" })
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.DATE_SENT, parts[0].timestampMillis)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
        }
        context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)

        val n = NotificationCompat.Builder(context, Notifications.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle("New SMS from $address")
            .setContentText("Saved. Set your messaging app back as default to read and reply.")
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(address.hashCode(), n)
    }
}

/** MMS can't be received by this app; switching back to the normal messaging app re-downloads them. */
class MmsWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
    }
}

/** "Reply with a message" from the call screen; not supported, so it does nothing. */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf(startId)
        return START_NOT_STICKY
    }
}

/** Opened if someone tries to write a message while this app is the default. */
class SmsComposeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold { pad ->
                    Column(Modifier.fillMaxSize().padding(pad).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Recovery Master can't send messages", style = MaterialTheme.typography.headlineSmall)
                        Text("It was set as the default SMS app only to restore your messages. Set your normal messaging app back as the default to send messages.")
                        Button(onClick = { openDefaultAppsSettings(this@SmsComposeActivity); finish() }) {
                            Text("Open default apps")
                        }
                    }
                }
            }
        }
    }
}
