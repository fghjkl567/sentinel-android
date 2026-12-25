package dev.sentinel.android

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
 * Explicit Foreground Service notification shown while local acoustic masking plays,
 * so background playback is always transparent to the user with a 1-tap Stop action.
 */
class AudioMaskingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopHandler?.invoke()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        val label = intent?.getStringExtra(EXTRA_LABEL)
            ?: UiText.get(this, "Локальное акустическое маскирование активно", "Local acoustic masking active")
        val notification = buildNotification(label)
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            }.onFailure {
                runCatching { startForeground(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { stopForeground(true) }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            UiText.get(this, "Акустическое маскирование", "Acoustic masking"),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(detail: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AudioMaskingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val isRu = UiText.isRussian(this)
        val discreet = DiscreetModeStore(this).load()
        val title = discreet.resolveOngoingTitle(
            UiText.get(this, "Sentinel · Маскирование звука", "Sentinel · Sound masking"),
            isRu
        )
        val text = discreet.resolveOngoingText(detail, isRu)
        return builder
            .setSmallIcon(R.drawable.ic_sentinel)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(DiscreetModeStore.androidNotificationVisibility(discreet.lockscreenVisibility))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(
                Notification.Action.Builder(
                    null as android.graphics.drawable.Icon?,
                    UiText.get(this, "Стоп", "Stop"),
                    stopIntent
                ).build()
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "sentinel_masking_playback"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "dev.sentinel.android.action.START_MASKING"
        const val ACTION_STOP = "dev.sentinel.android.action.STOP_MASKING"
        private const val EXTRA_LABEL = "label"

        @Volatile
        private var stopHandler: (() -> Unit)? = null

        fun start(context: Context, label: String, onStopRequested: () -> Unit) {
            stopHandler = onStopRequested
            val app = context.applicationContext
            val intent = Intent(app, AudioMaskingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LABEL, label)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(intent)
                } else {
                    app.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            stopHandler = null
            val app = context.applicationContext
            runCatching {
                app.stopService(Intent(app, AudioMaskingService::class.java))
            }
        }
    }
}
