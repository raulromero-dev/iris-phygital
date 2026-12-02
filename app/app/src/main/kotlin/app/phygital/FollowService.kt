package app.phygital

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

// Keeps the follow record building with the screen off (2026-12-01; FUSION.md §5b "foreground
// service"). It holds no logic of its own: while it runs, Android keeps the app's process at
// foreground priority, so the Bluetooth link to the board (MainActivity), location updates
// (FollowCheck) and the cellular listener (CellListener) carry on in the background.
// It runs while a Normal check is recording or the cellular listener is on, and shows the
// ongoing notification Android requires (a weather line in discreet mode).
// Swiping the app away from recents still ends the link: that closes the activity that holds it.
class FollowService : Service() {
    companion object {
        private const val CHANNEL = "follow-run"
        private const val ID = 4107

        /** Starts or stops the service to match what is running. Call after any change. */
        fun update(ctx: Context) {
            val want = (FollowCheck.running.value && FollowCheck.preset.value == FollowPreset.NORMAL) || CellListener.wanted.value
            val i = Intent(ctx, FollowService::class.java)
            // Android crashes an app whose service was started this way but can't go foreground, so check first
            if (!want || (Build.VERSION.SDK_INT >= 34 && types(ctx) == 0)) { ctx.stopService(i); return }
            runCatching { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        }

        /** The foreground types allowed now: Android 14+ needs one, and each needs its permission granted. */
        fun types(c: Context): Int {
            if (Build.VERSION.SDK_INT < 29) return 0
            var t = 0
            if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
                t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED)
                t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            return t
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Follow record running", NotificationManager.IMPORTANCE_LOW))
        val discreet = Discreet.enabled.value
        val text = when {
            discreet -> "Updating forecast"
            CellListener.wanted.value && FollowCheck.running.value -> "Building your follow record, listening for cellular uploads"
            CellListener.wanted.value -> "Listening for cellular uploads"
            else -> "Building your follow record"
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(if (discreet) android.R.drawable.ic_menu_day else android.R.drawable.ic_menu_mylocation)
            .setContentTitle(if (discreet) "Weather" else "Iris")
            .setContentText(text).setContentIntent(open).setOngoing(true).build()
        val types = types(this)
        try {
            if (Build.VERSION.SDK_INT >= 29 && types != 0) startForeground(ID, n, types) else startForeground(ID, n)
        } catch (e: Exception) {
            stopSelf()          // no permission for any type: the record still builds while the screen is on
        }
        return START_NOT_STICKY
    }
}
