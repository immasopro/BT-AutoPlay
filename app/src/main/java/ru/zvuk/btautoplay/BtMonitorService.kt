package ru.zvuk.btautoplay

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BtMonitorService : Service() {
    private var btReceiver: BtConnectReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        EventLog.init(this)
        startAsForeground()
        registerBtReceiver()
        EventLog.add("Служба запущена (BT receiver active)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (btReceiver == null) {
            registerBtReceiver()
        }
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterBtReceiver()
        EventLog.add("Служба остановлена")
        super.onDestroy()
    }

    private fun registerBtReceiver() {
        if (btReceiver != null) return
        val receiver = BtConnectReceiver()
        try {
            BtConnectReceiver.register(this, receiver)
            btReceiver = receiver
            EventLog.add("Динамический BT receiver зарегистрирован")
        } catch (t: Throwable) {
            EventLog.add("Не удалось зарегистрировать BT receiver: ${t.message}")
        }
    }

    private fun unregisterBtReceiver() {
        val receiver = btReceiver ?: return
        try {
            unregisterReceiver(receiver)
        } catch (_: Throwable) {
            // already unregistered
        }
        btReceiver = null
    }

    private fun startAsForeground() {
        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.service_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val launch = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (Prefs.enabled) {
            getString(R.string.service_notification_text)
        } else {
            getString(R.string.service_notification_disabled)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bt_monitor"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, BtMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BtMonitorService::class.java))
        }
    }
}
