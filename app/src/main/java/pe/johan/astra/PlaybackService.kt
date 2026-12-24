package pe.johan.astra

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.PowerManager
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class NowPlaying(
    val title: String,
    val artist: String,
    val artUrl: String,
    val playing: Boolean,
    val position: Long,
    val duration: Long,
)

/**
 * Publishes what a page is playing as an Android media session, which is what the lock screen,
 * the quick panel and One UI's Now Bar show. It also keeps the app alive in the background.
 */
class PlaybackService : Service() {
    private lateinit var session: MediaSession
    private var art: Bitmap? = null
    private var artUrl = ""
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Reproducción", NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "Astra")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = send("play")
            override fun onPause() = send("pause")
            override fun onSkipToNext() = send("nexttrack")
            override fun onSkipToPrevious() = send("previoustrack")
            override fun onSeekTo(pos: Long) = send("seekto", pos)
            override fun onStop() = quit()
        })
        session.isActive = true
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "astra:playback").apply { setReferenceCounted(false) }
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A started foreground service must show its notification, whatever the action.
        render()
        when (intent?.action) {
            "play", "pause", "nexttrack", "previoustrack" -> send(intent.action!!)
            STOP -> quit()
        }
        return START_NOT_STICKY
    }

    private fun send(command: String, position: Long = 0) {
        onCommand?.invoke(command, position)
    }

    private fun quit() {
        send("pause")
        stopSelf()
    }

    private fun render() {
        val now = current ?: NowPlaying("Astra", "", "", false, 0, 0)
        loadArt(now.artUrl)
        // Without this the phone can sleep between two songs with the screen off.
        if (now.playing) wakeLock.acquire(3 * 60 * 60 * 1000L) else if (wakeLock.isHeld) wakeLock.release()
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, now.artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, now.duration)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
            .build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP)
            .setState(if (now.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                now.position, if (now.playing) 1f else 0f)
            .build())

        fun action(name: String, command: String, icon: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), name,
            PendingIntent.getService(this, 0, Intent(this, PlaybackService::class.java).setAction(command),
                PendingIntent.FLAG_IMMUTABLE),
        ).build()
        val open = PendingIntent.getActivity(this, 0, openWindow ?: Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(now.title)
            .setContentText(now.artist)
            .setLargeIcon(art)
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(now.playing)
            .addAction(action("Anterior", "previoustrack", android.R.drawable.ic_media_previous))
            .addAction(if (now.playing) action("Pausar", "pause", android.R.drawable.ic_media_pause)
                else action("Reproducir", "play", android.R.drawable.ic_media_play))
            .addAction(action("Siguiente", "nexttrack", android.R.drawable.ic_media_next))
            .addAction(action("Cerrar", STOP, android.R.drawable.ic_menu_close_clear_cancel))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
        startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
    }

    private fun loadArt(url: String) {
        if (url == artUrl) return
        artUrl = url
        art = null
        if (!url.startsWith("https://")) return
        thread {
            val bitmap = runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 10000
                c.readTimeout = 10000
                c.inputStream.use { BitmapFactory.decodeStream(it) }
            }.getOrNull() ?: return@thread
            mainExecutor.execute {
                if (instance === this && artUrl == url) { art = bitmap; render() }
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        instance = null
        if (wakeLock.isHeld) wakeLock.release()
        session.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "play"
        private const val STOP = "stop"
        private var instance: PlaybackService? = null
        private var current: NowPlaying? = null
        var onCommand: ((String, Long) -> Unit)? = null
        var openWindow: Intent? = null

        fun publish(context: Context, now: NowPlaying) {
            val before = current
            current = now
            val service = instance
            if (service != null) {
                // Position moves on its own; redraw only for real changes or a seek.
                if (before == null || before.copy(position = 0) != now.copy(position = 0) ||
                    kotlin.math.abs(now.position - before.position) > 4000) service.render()
            } else if (now.playing) {
                try {
                    context.startForegroundService(Intent(context, PlaybackService::class.java))
                } catch (e: IllegalStateException) {
                    // Android refused a start from the background; the next check tries again.
                }
            }
        }

        fun stop(context: Context) {
            current = null
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }
}
