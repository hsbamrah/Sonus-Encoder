package com.sonususac.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.sonususac.app.MainActivity
import java.util.concurrent.atomic.AtomicReference

/**
 * Lightweight bridge allowing the ViewModel to receive Cancel clicks from the
 * Foreground Service notification shade without tight coupling.
 */
object EncodingServiceBridge {
    private val cancelCallback = AtomicReference<(() -> Unit)?>(null)

    fun setCancelHandler(handler: (() -> Unit)?) {
        cancelCallback.set(handler)
    }

    fun triggerCancel() {
        cancelCallback.get()?.invoke()
    }
}

/**
 * Android Foreground Service with Android 16/17 Live Updates support
 * (Notification.ProgressStyle + promoted ongoing status-bar chip) and full
 * backward-compatible NotificationCompat fallback for Android 8–15.
 */
class EncodingForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        when (intent?.action) {
            ACTION_CANCEL -> {
                EncodingServiceBridge.triggerCancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Sonus Encoder"
                val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Encoding audio..."
                val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
                val phase = intent?.getStringExtra(EXTRA_PHASE) ?: PHASE_ENCODE
                val notification = buildNotification(title, detail, progress, phase)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        EncodingServiceBridge.triggerCancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Sonus Encoding Progress",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Shows live progress and Android Live Updates for on-device audio encoding."
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(
        title: String,
        detail: String,
        progress: Int,
        phase: String
    ): Notification {
        val clamped = progress.coerceIn(0, 100)
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, EncodingForegroundService::class.java).apply {
                action = ACTION_CANCEL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Android 16 / Android 17 Live Updates (Promoted Ongoing + Segmented ProgressStyle)
        if (Build.VERSION.SDK_INT >= 36) {
            tryBuildLiveUpdateNotification(
                title = title,
                detail = detail,
                progress = clamped,
                phase = phase,
                openIntent = openIntent,
                cancelIntent = cancelIntent
            )?.let { return it }
        }

        val phaseTag = when (phase) {
            PHASE_DECODE -> "Decoding"
            PHASE_DSP -> "DSP"
            PHASE_EXTRACT -> "Extracting"
            else -> "Encoding"
        }

        val badgeIconCompat = IconCompat.createWithBitmap(createLivePercentageBadgeBitmap(clamped))

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(badgeIconCompat)
            .setContentTitle(title)
            .setContentText(detail)
            .setSubText("$phaseTag · $clamped%")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, clamped, clamped <= 0)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
    }

    /**
     * Renders crisp, plain monochrome percentage text (e.g. "64%") with no surrounding box
     * for the Android status bar small icon so live progress is clean and readable
     * when the app is minimized across all Android versions (API 26–36+).
     */
    private fun createLivePercentageBadgeBitmap(progress: Int): Bitmap {
        val clamped = progress.coerceIn(0, 100)
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val label = "$clamped%"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textSize = when {
                clamped >= 100 -> 44f
                clamped >= 10 -> 56f
                else -> 64f
            }
            letterSpacing = -0.05f
        }
        val fm = textPaint.fontMetrics
        val baseline = (size / 2f) - ((fm.ascent + fm.descent) / 2f)
        canvas.drawText(label, size / 2f, baseline, textPaint)

        return bmp
    }

    /**
     * Activates Android 16/17 Live Updates (Notification.ProgressStyle + promoted ongoing chip)
     * via reflective API invocation so the APK compiles cleanly on SDK 35 while lighting up
     * status-bar chips, Always-On Display, and lock-screen Live Updates on Android 16 & 17.
     */
    private fun tryBuildLiveUpdateNotification(
        title: String,
        detail: String,
        progress: Int,
        phase: String,
        openIntent: PendingIntent,
        cancelIntent: PendingIntent
    ): Notification? {
        if (Build.VERSION.SDK_INT < 36) return null
        return try {
            val badgeIcon = Icon.createWithBitmap(createLivePercentageBadgeBitmap(progress))
            val builder = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(badgeIcon)
                .setContentTitle(title)
                .setContentText(detail)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .addAction(
                    Notification.Action.Builder(
                        null as Icon?,
                        "Cancel",
                        cancelIntent
                    ).build()
                )

            // Request Live Update promotion & compact status-bar chip text ("64%")
            try {
                builder.javaClass
                    .getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                    .invoke(builder, true)
            } catch (_: Throwable) {
            }
            try {
                val chipText = "$progress%"
                builder.javaClass
                    .getMethod("setShortCriticalText", CharSequence::class.java)
                    .invoke(builder, chipText)
            } catch (_: Throwable) {
            }

            // Build Notification.ProgressStyle with distinct Decode (50) & Encode (50) segments
            val progressStyleCls = Class.forName("android.app.Notification\$ProgressStyle")
            val segmentCls = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
            val style = progressStyleCls.getDeclaredConstructor().newInstance()

            val segCtor = segmentCls.getDeclaredConstructor(Int::class.javaPrimitiveType)
            val setColorMethod = segmentCls.getMethod("setColor", Int::class.javaPrimitiveType)

            val segments: List<Any> = if (phase == PHASE_EXTRACT) {
                val extractSeg = segCtor.newInstance(100)
                setColorMethod.invoke(extractSeg, Color.parseColor("#006874"))
                listOf(extractSeg)
            } else {
                val decodeSeg = segCtor.newInstance(50)
                val encodeSeg = segCtor.newInstance(50)
                setColorMethod.invoke(decodeSeg, Color.parseColor("#5D5388"))
                setColorMethod.invoke(encodeSeg, Color.parseColor("#B83B0A"))
                listOf(decodeSeg, encodeSeg)
            }

            progressStyleCls.getMethod("setProgressSegments", List::class.java)
                .invoke(style, segments)
            progressStyleCls.getMethod("setProgress", Int::class.javaPrimitiveType)
                .invoke(style, progress)
            try {
                progressStyleCls.getMethod("setStyledByProgress", Boolean::class.javaPrimitiveType)
                    .invoke(style, true)
            } catch (_: Throwable) {
            }

            builder.setStyle(style as Notification.Style)
            builder.build()
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val PHASE_DECODE = "DECODE"
        const val PHASE_DSP = "DSP"
        const val PHASE_ENCODE = "ENCODE"
        const val PHASE_EXTRACT = "EXTRACT"

        private const val CHANNEL_ID = "sonus_encoding_live_updates"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_UPDATE = "com.sonususac.app.action.UPDATE_ENCODING"
        private const val ACTION_STOP = "com.sonususac.app.action.STOP_ENCODING"
        private const val ACTION_CANCEL = "com.sonususac.app.action.CANCEL_ENCODING"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DETAIL = "extra_detail"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_PHASE = "extra_phase"

        fun updateProgress(
            context: Context,
            title: String,
            detail: String,
            progress: Int,
            phase: String = PHASE_ENCODE
        ) {
            try {
                val intent = Intent(context, EncodingForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, detail)
                    putExtra(EXTRA_PROGRESS, progress)
                    putExtra(EXTRA_PHASE, phase)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                // Ignore if background service start is restricted by OEM battery manager
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, EncodingForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }
}
