package pe.johan.astra

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder

/** Keeps the app alive, with a notification, while a page plays in the background. */
class PlaybackService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TOGGLE -> onToggle?.invoke()
            STOP -> { onStop?.invoke(); stopSelf() }
            else -> show(intent?.getStringExtra("title") ?: "Reproduciendo")
        }
        return START_NOT_STICKY
    }

    private fun show(title: String) {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("play", "Reproducción", NotificationManager.IMPORTANCE_LOW))
        fun action(name: String, code: Int, icon: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), name,
            PendingIntent.getService(this, code, Intent(this, PlaybackService::class.java).setAction(name),
                PendingIntent.FLAG_IMMUTABLE),
        ).build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "play")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText("Astra en segundo plano")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(action(TOGGLE, 1, android.R.drawable.ic_media_pause))
            .addAction(action(STOP, 2, android.R.drawable.ic_menu_close_clear_cancel))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1))
            .build()
        startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    companion object {
        private const val TOGGLE = "Pausar / Reanudar"
        private const val STOP = "Detener"
        var onToggle: (() -> Unit)? = null
        var onStop: (() -> Unit)? = null

        fun start(context: Context, title: String) {
            try {
                context.startForegroundService(Intent(context, PlaybackService::class.java).putExtra("title", title))
            } catch (e: IllegalStateException) {
                // Android refused a start from the background: playback just has no notification.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }
}
