package com.example.service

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
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.overlay.OverlayBubbleController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ForegroundService (specialUse) hosting the interactive Aegis Core floating bubble.
 * Displays a persistent notification with an explicit "Cerrar burbuja" action.
 */
class FloatingBubbleService : Service() {

    private var bubbleController: OverlayBubbleController? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground() va primero SIEMPRE: si nos arrancaron con
        // startForegroundService() y paramos sin llamarlo (sin permiso de overlay
        // o acción STOP inmediata), Android mata la app con
        // ForegroundServiceDidNotStartInTimeException.
        ensureNotificationChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Tipo/permiso no válido o arranque en segundo plano no permitido.
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            _isRunning.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (bubbleController == null) {
            bubbleController = OverlayBubbleController(
                context = this,
                onCloseRequested = { stopSelf() }
            )
        }
        val shown = bubbleController?.show() == true
        _isRunning.value = shown
        if (!shown) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        bubbleController?.dismiss()
        bubbleController = null
        _isRunning.value = false
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene activa la burbuja flotante de Aegis Core."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPi = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val closeIntent = Intent(this, FloatingBubbleService::class.java).apply {
            action = ACTION_STOP
        }
        // getForegroundService (API 26+), no getService: este servicio es un
        // foreground service y, con las restricciones de arranque en segundo
        // plano de Android 12+, el PendingIntent de la acción «Cerrar» debe
        // despacharse como arranque en primer plano para que el sistema lo
        // entregue de forma fiable. onStartCommand ya llama a
        // startForeground() antes de atender ACTION_STOP, así que se cumple
        // el plazo que exige ese tipo de arranque. En API 24-25 (minSdk 24)
        // getForegroundService no existe y se usa getService.
        val closePi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                102,
                closeIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            PendingIntent.getService(
                this,
                102,
                closeIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.bubble_notif_title))
            .setContentText(getString(R.string.bubble_notif_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(
                0,
                getString(R.string.bubble_notif_close),
                closePi
            )
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.action.BUBBLE_START"
        const val ACTION_STOP = "com.example.action.BUBBLE_STOP"
        private const val CHANNEL_ID = "aegis_bubble_channel"
        private const val NOTIFICATION_ID = 4109

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_START
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            _isRunning.value = false
        }
    }
}
