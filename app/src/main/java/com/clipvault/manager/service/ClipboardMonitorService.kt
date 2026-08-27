package com.clipvault.manager.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.clipvault.manager.MainActivity
import com.clipvault.manager.R
import com.clipvault.manager.data.ClipDatabase
import com.clipvault.manager.data.ClipRepository
import kotlinx.coroutines.*

class ClipboardMonitorService : Service() {

    private var clipboardManager: ClipboardManager? = null
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: ClipRepository

    companion object {
        const val CHANNEL_ID = "clipvault_monitor"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "START"
        const val ACTION_STOP = "STOP"
        fun start(context: Context) {
            val intent = Intent(context, ClipboardMonitorService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }
        fun stop(context: Context) {
            val intent = Intent(context, ClipboardMonitorService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val db = ClipDatabase.getInstance(this)
        repository = ClipRepository(db.clipDao())
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        listener = ClipboardManager.OnPrimaryClipChangedListener {
            serviceScope.launch { handleClipboardChange() }
        }
        clipboardManager?.addPrimaryClipChangedListener(listener!!)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)
        serviceScope.launch { handleClipboardChange() }
        return START_STICKY
    }

    private suspend fun handleClipboardChange() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this).toString()
            if (text.isBlank()) return
            if (text.length > 20000) return
            repository.insert(text)
        } catch (_: Exception) {}
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Clipboard Monitor", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps clipboard monitoring active"
            setShowBadge(false)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ClipVault active")
            .setContentText("Auto-saving clipboard")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onDestroy() {
        listener?.let { clipboardManager?.removePrimaryClipChangedListener(it) }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
