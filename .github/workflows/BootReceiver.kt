package app.safety

import android.app.*
import android.content.*

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!c.getSharedPreferences("s", Context.MODE_PRIVATE).contains("pin")) return
        val notes = c.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel("alert", "Alert", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java).putExtra("arm", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notes.notify(3, Notification.Builder(c, "alert").setContentTitle("Protection is off. Tap to turn it on.")
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setContentIntent(open).setAutoCancel(true).build())
    }
}
