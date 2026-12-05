package com.hlx.atygo.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.hlx.atygo.MainActivity
import com.hlx.atygo.net.AtyWebSocketClient
import com.hlx.atygo.state.AtyAppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AtyForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "aty_go_connection_channel"
        const val NOTIF_ID = 18790
        const val ACTION_START = "com.hlx.atygo.START"
        const val ACTION_RECONNECT = "com.hlx.atygo.RECONNECT"
        const val ACTION_TOGGLE_STOP = "com.hlx.atygo.TOGGLE_STOP"
        const val ACTION_REFRESH_OVERLAY = "com.hlx.atygo.REFRESH_OVERLAY"

        @Volatile
        var wsClient: AtyWebSocketClient? = null
            private set

        @Volatile
        var islandOverlay: FloatingStopOverlay? = null
            private set

        fun startService(context: Context, action: String = ACTION_START) {
            val intent = Intent(context, AtyForegroundService::class.java).setAction(action)
            context.startForegroundService(intent)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var overlay: FloatingStopOverlay? = null
    private var edgeGlow: ScreenEdgeGlowOverlay? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())

        val client = AtyWebSocketClient(applicationContext)
        wsClient = client
        client.start()

        val island = FloatingStopOverlay(applicationContext) {
            AtyAppState.toggleEmergencyStop()
            wsClient?.pushStateUpdate()
        }
        overlay = island
        islandOverlay = island
        edgeGlow = ScreenEdgeGlowOverlay(applicationContext)
        syncOverlayVisibility()

        scope.launch {
            combine(
                AtyAppState.connection,
                AtyAppState.emergencyStopped,
                AtyAppState.currentActionLabel,
                AtyAppState.floatingOverlayEnabled,
                AtyAppState.remoteControlEnabled,
                AtyAppState.appInForeground,
                AtyAppState.aiOperatingForeground,
            ) { values ->
                val conn = values[0] as com.hlx.atygo.model.ConnectionStatus
                val stopped = values[1] as Boolean
                val label = values[2] as String
                val showOverlay = values[3] as Boolean
                val remoteEnabled = values[4] as Boolean
                val inSelfApp = values[5] as Boolean
                val aiOperating = values[6] as Boolean
                // Hide floating overlay while the user is inside ATY-Go itself so it never blocks right-edge buttons.
                // Show outside ATY-Go (or whenever AI is actively controlling the screen).
                val shouldShow = showOverlay && remoteEnabled && (!inSelfApp || aiOperating)
                Tuple5(conn.connected, stopped, label, shouldShow, conn.activeEndpoint)
            }.collect { (connected, stopped, label, shouldShow, endpoint) ->
                if (shouldShow) {
                    overlay?.show()
                    overlay?.refreshState(stopped, label, AtyAppState.auditLogs.value)
                } else {
                    overlay?.hide()
                }
                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildNotification(connected, stopped, endpoint))
            }
        }

        // Screen edge breathing glow when AI actively operates the foreground screen
        scope.launch {
            combine(
                AtyAppState.aiOperatingForeground,
                AtyAppState.screenGlowEnabled,
                AtyAppState.emergencyStopped,
            ) { operating, glowEnabled, stopped ->
                operating && glowEnabled && !stopped
            }.collect { showGlow ->
                if (showGlow) edgeGlow?.show() else edgeGlow?.hide()
            }
        }
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RECONNECT -> wsClient?.reconnectNow()
            ACTION_TOGGLE_STOP -> {
                AtyAppState.toggleEmergencyStop()
                wsClient?.pushStateUpdate()
            }
            ACTION_REFRESH_OVERLAY -> syncOverlayVisibility()
            else -> wsClient?.start()
        }
        return START_STICKY
    }

    private fun syncOverlayVisibility() {
        val shouldShow = AtyAppState.floatingOverlayEnabled.value &&
            AtyAppState.remoteControlEnabled.value &&
            (!AtyAppState.appInForeground.value || AtyAppState.aiOperatingForeground.value)
        if (shouldShow) overlay?.show() else overlay?.hide()
    }

    override fun onDestroy() {
        super.onDestroy()
        edgeGlow?.hide()
        overlay?.hide()
        islandOverlay = null
        wsClient?.stop()
        wsClient = null
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ATY-Go 桌面互联保活",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "维持与本机 Antigravity 桌面端的双向加密通道"
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(
        connected: Boolean = AtyAppState.connection.value.connected,
        stopped: Boolean = AtyAppState.emergencyStopped.value,
        endpoint: String = AtyAppState.connection.value.activeEndpoint,
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggleStopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AtyForegroundService::class.java).setAction(ACTION_TOGGLE_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val statusTitle = when {
            stopped -> "ATY-Go · 已触发急停"
            connected -> "ATY-Go · 已连接桌面端"
            else -> "ATY-Go · 等待连接桌面端"
        }
        val contentText = if (connected && endpoint.isNotBlank()) {
            "当前通道：$endpoint"
        } else {
            "打开 ATY-Go 扫码配对或检查网络"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(statusTitle)
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                if (stopped) "恢复操控" else "一键急停",
                toggleStopIntent,
            )
            .build()
    }
}
