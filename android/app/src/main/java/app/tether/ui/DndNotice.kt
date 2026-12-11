package app.tether.ui

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.tether.R
import app.tether.TetherApp

/**
 * The Android phone's own notification when a client asked for Silent or Vibrate (`ringer.set`) and Android refused
 * it for lack of Do Not Disturb access. Android has no prompt for that access, only a Settings switch, and a client
 * cannot turn it on from afar: the notification opens that Settings page here, on this phone.
 */
object DndNotice {
    const val NOTIF_ID = 33

    fun show(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.isNotificationPolicyAccessGranted) { nm.cancel(NOTIF_ID); return }
        val text = ctx.getString(R.string.notif_dnd_text)
        val open = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, NOTIF_ID, open, PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, TetherApp.CH_SETUP)
            .setSmallIcon(R.drawable.ic_tether)
            .setColor(ctx.getColor(R.color.warn))
            .setContentTitle(ctx.getString(R.string.notif_dnd_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}
