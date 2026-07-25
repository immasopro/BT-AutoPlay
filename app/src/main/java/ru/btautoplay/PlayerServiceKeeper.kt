package ru.btautoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.media.MediaBrowserService
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * Keeps the selected player's MediaBrowserService bound/alive so Origin Player
 * (and similar system media widgets) can discover a session and send Play.
 */
class PlayerServiceKeeper(private val appContext: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var browser: MediaBrowserCompat? = null
    private var connectedPackage: String? = null
    private var connecting = false
    private var stopped = true
    private var lastColdWakeAt = 0L

    private val reconnectRunnable = object : Runnable {
        override fun run() {
            if (stopped) return
            if (!Prefs.keepPlayerService) return
            ensureConnected(reason = "watchdog", allowColdWake = false)
            mainHandler.postDelayed(this, WATCHDOG_MS)
        }
    }

    fun start() {
        stopped = false
        mainHandler.removeCallbacks(reconnectRunnable)
        ensureConnected(reason = "start", allowColdWake = true)
        mainHandler.postDelayed(reconnectRunnable, WATCHDOG_MS)
    }

    fun stop() {
        stopped = true
        mainHandler.removeCallbacks(reconnectRunnable)
        disconnect("stop")
    }

    fun refresh() {
        if (stopped) {
            start()
            return
        }
        if (!Prefs.keepPlayerService) {
            disconnect("pref off")
            return
        }
        val target = Prefs.targetPackage
        if (connectedPackage != null && connectedPackage != target) {
            disconnect("target changed")
        }
        ensureConnected(reason = "refresh", allowColdWake = true)
    }

    private fun ensureConnected(reason: String, allowColdWake: Boolean) {
        if (!Prefs.keepPlayerService) {
            disconnect("pref off ($reason)")
            return
        }
        val target = Prefs.targetPackage
        if (!isPackageInstalled(target)) {
            EventLog.add("Keeper: пакет $target не установлен")
            disconnect("missing package")
            return
        }
        val existing = browser
        if (existing != null && existing.isConnected && connectedPackage == target) {
            return
        }
        if (connecting && connectedPackage == target) return

        disconnect("reconnect ($reason)")
        val component = findMediaBrowserService(target)
        if (component == null) {
            EventLog.add("Keeper: у $target нет MediaBrowserService")
            if (allowColdWake) coldWakePlayer(target)
            return
        }

        connecting = true
        connectedPackage = target
        EventLog.add("Keeper: подключаюсь к ${component.flattenToShortString()} ($reason)")

        // Best-effort explicit start; many players reject cross-app startService.
        tryStartPlayerService(component)

        val callback = object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() {
                connecting = false
                EventLog.add("Keeper: MediaBrowser connected ($target)")
                tryPrepareSession()
            }

            override fun onConnectionSuspended() {
                connecting = false
                EventLog.add("Keeper: соединение приостановлено")
            }

            override fun onConnectionFailed() {
                connecting = false
                EventLog.add("Keeper: MediaBrowser connect failed")
                if (allowColdWake) coldWakePlayer(target)
                mainHandler.postDelayed({
                    if (!stopped && Prefs.keepPlayerService) {
                        ensureConnected(reason = "retry after fail", allowColdWake = false)
                    }
                }, RETRY_MS)
            }
        }

        try {
            val mb = MediaBrowserCompat(appContext, component, callback, null)
            browser = mb
            mb.connect()
        } catch (t: Throwable) {
            connecting = false
            EventLog.add("Keeper: connect exception: ${t.message}")
            if (allowColdWake) coldWakePlayer(target)
        }
    }

    private fun tryPrepareSession() {
        val mb = browser ?: return
        if (!mb.isConnected) return
        try {
            val token = mb.sessionToken ?: return
            val controller = MediaControllerCompat(appContext, token)
            val state = controller.playbackState?.state
            EventLog.add(
                "Keeper: session ok, state=${state ?: PlaybackStateCompat.STATE_NONE}"
            )
            // prepare() wakes many players into a controllable session without full Play UI.
            try {
                controller.transportControls.prepare()
                EventLog.add("Keeper: отправлен prepare()")
            } catch (t: Throwable) {
                EventLog.add("Keeper: prepare() недоступен: ${t.message}")
            }
        } catch (t: Throwable) {
            EventLog.add("Keeper: MediaController ошибка: ${t.message}")
        }
    }

    private fun tryStartPlayerService(component: ComponentName) {
        try {
            val intent = Intent().setComponent(component)
            appContext.startService(intent)
            EventLog.add("Keeper: startService ${component.className}")
        } catch (t: Throwable) {
            EventLog.add("Keeper: startService отказ (ожидаемо): ${t.message}")
        }
    }

    private fun coldWakePlayer(targetPackage: String) {
        val now = System.currentTimeMillis()
        if (now - lastColdWakeAt < COLD_WAKE_COOLDOWN_MS) {
            EventLog.add("Keeper: cold wake пропущен (cooldown)")
            return
        }
        lastColdWakeAt = now
        val launch = appContext.packageManager.getLaunchIntentForPackage(targetPackage) ?: run {
            EventLog.add("Keeper: нет launch Intent для $targetPackage")
            return
        }
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        try {
            appContext.startActivity(launch)
            EventLog.add("Keeper: cold wake Activity $targetPackage")
        } catch (t: Throwable) {
            EventLog.add("Keeper: cold wake ошибка: ${t.message}")
        }
    }

    private fun disconnect(reason: String) {
        connecting = false
        val mb = browser
        browser = null
        connectedPackage = null
        if (mb != null) {
            try {
                mb.disconnect()
            } catch (_: Throwable) {
            }
            EventLog.add("Keeper: disconnect ($reason)")
        }
    }

    private fun findMediaBrowserService(packageName: String): ComponentName? {
        val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(packageName)
        val resolved = try {
            appContext.packageManager.queryIntentServices(intent, PackageManager.MATCH_ALL)
        } catch (t: Throwable) {
            EventLog.add("Keeper: query MediaBrowserService: ${t.message}")
            emptyList()
        }
        val info = resolved.firstOrNull()?.serviceInfo ?: return null
        return ComponentName(info.packageName, info.name)
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        private const val WATCHDOG_MS = 45_000L
        private const val RETRY_MS = 8_000L
        private const val COLD_WAKE_COOLDOWN_MS = 5 * 60_000L
    }
}
