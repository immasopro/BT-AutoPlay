package ru.btautoplay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BtMonitorService : Service() {
    private var btReceiver: BtConnectReceiver? = null
    private var playerKeeper: PlayerServiceKeeper? = null

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                Prefs.KEY_KEEP_PLAYER_SERVICE,
                Prefs.KEY_AUTO_RESTART_PLAYER,
                Prefs.KEY_AUTO_RESTART_ONLY_WHEN_BT,
                Prefs.KEY_TARGET_PACKAGE,
                Prefs.KEY_ENABLED -> {
                    syncPlayerKeeper(force = key == Prefs.KEY_TARGET_PACKAGE)
                    if (key == Prefs.KEY_AUTO_RESTART_PLAYER ||
                        key == Prefs.KEY_AUTO_RESTART_ONLY_WHEN_BT
                    ) {
                        playerKeeper?.onBtConnectionChanged()
                    }
                    updateNotification()
                    if (!Prefs.shouldRunService()) {
                        stopSelf()
                    }
                }
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        EventLog.init(this)
        startAsForeground()
        Prefs.registerListener(prefsListener)
        registerBtReceiver()
        syncPlayerKeeper(force = false)
        EventLog.add("Служба запущена (BT + keeper)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (btReceiver == null) {
            registerBtReceiver()
        }
        when (intent?.action) {
            ACTION_REFRESH_KEEPER -> syncPlayerKeeper(force = true)
            ACTION_BT_CHANGED -> {
                if (Prefs.keepPlayerService && playerKeeper == null) {
                    syncPlayerKeeper(force = false)
                }
                playerKeeper?.onBtConnectionChanged()
            }
            else -> {
                if (Prefs.keepPlayerService && playerKeeper == null) {
                    syncPlayerKeeper(force = false)
                }
            }
        }
        updateNotification()
        if (!Prefs.shouldRunService()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        Prefs.unregisterListener(prefsListener)
        unregisterBtReceiver()
        playerKeeper?.stop()
        playerKeeper = null
        EventLog.add("Служба остановлена")
        super.onDestroy()
    }

    private fun syncPlayerKeeper(force: Boolean) {
        if (Prefs.keepPlayerService) {
            if (playerKeeper == null) {
                playerKeeper = PlayerServiceKeeper(applicationContext).also { it.start() }
            } else if (force) {
                playerKeeper?.refresh()
            }
        } else {
            playerKeeper?.stop()
            playerKeeper = null
        }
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
        val text = notificationText()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun notificationText(): String {
        val bt = Prefs.enabled
        val keeper = Prefs.keepPlayerService
        val restart = Prefs.autoRestartPlayer
        return when {
            bt && keeper && restart ->
                getString(R.string.service_notification_bt_keeper_restart)
            bt && keeper -> getString(R.string.service_notification_bt_and_keeper)
            keeper && restart -> getString(R.string.service_notification_keeper_restart)
            bt -> getString(R.string.service_notification_text)
            keeper -> getString(R.string.service_notification_keeper)
            else -> getString(R.string.service_notification_disabled)
        }
    }

    companion object {
        private const val CHANNEL_ID = "bt_monitor"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_REFRESH_KEEPER = "ru.btautoplay.action.REFRESH_KEEPER"
        const val ACTION_BT_CHANGED = "ru.btautoplay.action.BT_CHANGED"

        fun start(context: Context) {
            val intent = Intent(context, BtMonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun refreshKeeper(context: Context) {
            val intent = Intent(context, BtMonitorService::class.java).apply {
                action = ACTION_REFRESH_KEEPER
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun notifyBtChanged(context: Context) {
            if (!Prefs.keepPlayerService) return
            val intent = Intent(context, BtMonitorService::class.java).apply {
                action = ACTION_BT_CHANGED
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BtMonitorService::class.java))
        }
    }
}
