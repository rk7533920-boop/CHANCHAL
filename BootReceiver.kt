package app.safety

import android.Manifest.permission.*
import android.app.*
import android.content.*

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val p = c.getSharedPreferences("s", Context.MODE_PRIVATE)
        if (!p.getBoolean("on", false) && p.getLong("until", 0) <= System.currentTimeMillis()) return
        if (listOf(ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION).all { c.checkSelfPermission(it) == 0 }) {
            c.startForegroundService(Intent(c, GuardService::class.java).setAction("RESTORE"))
            return
        }
        val notes = c.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel("alert", "Alert", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        notes.notify(3, Notification.Builder(c, "alert").setContentTitle("Protection is off. Tap to turn it on.")
            .setSmallIcon(R.drawable.logo_fg).setContentIntent(open).setAutoCancel(true).build())
    }
}
