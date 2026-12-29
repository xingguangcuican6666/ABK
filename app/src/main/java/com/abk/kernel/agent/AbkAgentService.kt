package com.abk.kernel.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.abk.kernel.MainActivity
import java.io.IOException

class AbkAgentService : Service() {
    private var server: AbkAgentServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (server == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_STOP -> {
                closeServer()
                stopSelf(startId)
            }
            ACTION_START -> {
                val port = intent.getIntExtra(EXTRA_PORT, DEFAULT_PORT)
                val token = intent.getStringExtra(EXTRA_SESSION_TOKEN)
                if (port !in 1..65535 || token == null || !AbkAgentServer.isValidToken(token)) {
                    if (server == null) stopSelf(startId)
                    return START_NOT_STICKY
                }
                closeServer()
                startForegroundInternal(port)
                val listener = AbkAgentServer(applicationContext, port, token)
                try {
                    listener.start(SOCKET_READ_TIMEOUT, false)
                    server = listener
                } catch (error: IOException) {
                    listener.stop()
                    Log.w(TAG, "Could not start the local Agent listener", error)
                    stopSelf(startId)
                }
            }
            else -> if (server == null) stopSelf(startId)
        }
        // Session credentials are ephemeral: never recreate the listener from a null intent.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        closeServer()
        super.onDestroy()
    }

    private fun closeServer() {
        server?.stop()
        server = null
    }

    private fun startForegroundInternal(port: Int) {
        ensureNotificationChannel()
        val notification = buildNotification(port)
        val foregroundType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
    }

    private fun buildNotification(port: Int): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("ABK Agent running")
            .setContentText("Listening on $DEFAULT_HOST:$port")
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "ABK Agent",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Desktop bridge for ABK runtime control"
            },
        )
    }

    companion object {
        const val ACTION_START = "com.abk.kernel.agent.START"
        const val ACTION_STOP = "com.abk.kernel.agent.STOP"
        const val EXTRA_SESSION_TOKEN = "session_token"
        const val EXTRA_PORT = "port"
        const val DEFAULT_HOST = "127.0.0.1"
        const val DEFAULT_PORT = 48765

        private const val TAG = "AbkAgentService"
        private const val CHANNEL_ID = "abk_agent"
        private const val NOTIFICATION_ID = 1203
        private const val SOCKET_READ_TIMEOUT = 5_000
    }
}
