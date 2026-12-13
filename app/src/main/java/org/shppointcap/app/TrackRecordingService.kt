package org.shppointcap.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps the app alive while a track is recorded with the screen off or the app in the background.
 * It records nothing itself: the map screen's GPS listener and timer do, and every kept point is
 * already in the track journal, so if Android kills the app anyway the track is offered back at the
 * next Start_MAP. Without this, a locked phone in a pocket is a background app Android may kill.
 */
class TrackRecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val layer = intent?.getStringExtra(EXTRA_LAYER) ?: "track"
        val n = notification(this, "Recording track → $layer", "Open the app and press Stop track recording to save it.")
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIFICATION_ID, n)
            }
        } catch (e: Exception) {
            // Refused (e.g. Android would not let it start here): the recording still runs while the
            // screen is on, and the journal still keeps every point.
            android.util.Log.w("Track", "keep-alive service refused: ${e.message}")
            stopSelf()
        }
        // Not restarted after a kill: the recording lives in the map screen; the journal brings it back.
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "track_recording"
        private const val NOTIFICATION_ID = 41
        private const val EXTRA_LAYER = "layer"

        fun start(context: Context, layer: String) {
            val i = Intent(context, TrackRecordingService::class.java).putExtra(EXTRA_LAYER, layer)
            try {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            } catch (e: Exception) {
                android.util.Log.w("Track", "keep-alive service not started: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try { context.stopService(Intent(context, TrackRecordingService::class.java)) } catch (e: Exception) { }
        }

        private fun notification(context: Context, title: String, text: String): Notification {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Track recording", NotificationManager.IMPORTANCE_LOW),
                )
            }
            val open = PendingIntent.getActivity(
                context, 0,
                // the same intent as the launcher icon: brings the running app to the front, never a second map
                Intent(context, MapActivity::class.java)
                    .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else Notification.Builder(context)
            return b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .setContentIntent(open)
                .build()
        }
    }
}
