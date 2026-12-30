package gr.erevos.calendar.sync

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import gr.erevos.calendar.Graph
import gr.erevos.calendar.R
import gr.erevos.calendar.reminders.Notifs

/** Keeps local sync running while the app is closed (optional, user switch). */
class SyncService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = NotificationCompat.Builder(this, Notifs.CH_SYNC)
            .setSmallIcon(R.drawable.ic_stat_erevos)
            .setContentTitle("Erevos Ultra Calendar")
            .setContentText("Τοπικός συγχρονισμός οικογένειας ενεργός")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(Notifs.openApp(this))
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            stopSelf()
            return
        }
        Graph.sync.acquire("service")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        Graph.sync.release("service")
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 7

        fun setEnabled(ctx: Context, on: Boolean) {
            val i = Intent(ctx, SyncService::class.java)
            try {
                if (on) ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
            } catch (e: Exception) {
                // background start not allowed right now; it will start next time the app opens
            }
        }
    }
}
