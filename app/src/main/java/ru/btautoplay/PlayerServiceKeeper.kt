package ru.btautoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * Keeps the selected player's MediaBrowserService bound/alive so Origin Player
 * (and similar system media widgets) can discover a session and send Play.
 *
 * Important: many players expose an Android Auto MediaBrowserService that rejects
 * non-Auto clients in onGetRoot(). We must prefer a regular browser service and
 * never hammer retries against an AA-only endpoint.
 */
class PlayerServiceKeeper(private val appContext: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var browser: MediaBrowserCompat? = null
    private var connectedPackage: String? = null
    private var connecting = false
    private var stopped = true
    private var lastColdWakeAt = 0L
    private var failStreak = 0
    private var candidateIndex = 0
    private var candidates: List<ComponentName> = emptyList()

    private val reconnectRunnable = object : Runnable {
        override fun run() {
            if (stopped) return
            if (!Prefs.keepPlayerService) return
            ensureConnected(reason = "watchdog", allowColdWake = false)
            mainHandler.postDelayed(this, WATCHDOG_MS)
        }
    }

    private val retryRunnable = Runnable {
        if (stopped || !Prefs.keepPlayerService) return@Runnable
        ensureConnected(reason = "retry", allowColdWake = failStreak == 0)
    }

    fun start() {
        stopped = false
        failStreak = 0
        candidateIndex = 0
        mainHandler.removeCallbacks(reconnectRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        ensureConnected(reason = "start", allowColdWake = true)
        mainHandler.postDelayed(reconnectRunnable, WATCHDOG_MS)
    }

    fun stop() {
        stopped = true
        mainHandler.removeCallbacks(reconnectRunnable)
        mainHandler.removeCallbacks(retryRunnable)
        disconnect("stop", logIfNoBrowser = true)
    }

    fun refresh() {
        if (stopped) {
            start()
            return
        }
        if (!Prefs.keepPlayerService) {
            disconnect("pref off", logIfNoBrowser = true)
            return
        }
        val target = Prefs.targetPackage
        if (connectedPackage != null && connectedPackage != target) {
            disconnect("target changed", logIfNoBrowser = true)
            candidateIndex = 0
            failStreak = 0
        }
        ensureConnected(reason = "refresh", allowColdWake = true)
    }

    private fun ensureConnected(reason: String, allowColdWake: Boolean) {
        if (!Prefs.keepPlayerService) {
            disconnect("pref off ($reason)", logIfNoBrowser = false)
            return
        }
        val target = Prefs.targetPackage
        if (!isPackageInstalled(target)) {
            EventLog.add("Keeper: пакет $target не установлен")
            disconnect("missing package", logIfNoBrowser = false)
            return
        }
        val existing = browser
        if (existing != null && existing.isConnected && connectedPackage == target) {
            failStreak = 0
            return
        }
        if (connecting && connectedPackage == target) return

        disconnect("reconnect ($reason)", logIfNoBrowser = false)

        candidates = findMediaBrowserServices(target)
        if (candidates.isEmpty()) {
            EventLog.add("Keeper: у $target нет MediaBrowserService")
            if (allowColdWake) coldWakePlayer(target)
            scheduleRetry()
            return
        }

        if (candidateIndex >= candidates.size) {
            candidateIndex = 0
            EventLog.add(
                "Keeper: все ${candidates.size} MediaBrowserService отклонили connect — soft keep"
            )
            if (allowColdWake) coldWakePlayer(target)
            scheduleRetry()
            return
        }

        // Log ranking once per package scan.
        if (reason == "start" || reason == "refresh" || candidateIndex == 0) {
            EventLog.add(
                "Keeper: кандидаты: " +
                    candidates.joinToString { shortName(it) }
            )
        }

        val component = candidates[candidateIndex]
        connecting = true
        connectedPackage = target
        EventLog.add(
            "Keeper: пробую ${shortName(component)} " +
                "[${candidateIndex + 1}/${candidates.size}] ($reason)"
        )

        // Avoid startService on Android Auto endpoints — they often reject / crash for us.
        if (!isAndroidAutoLike(component.className)) {
            tryStartPlayerService(component)
        }

        val attemptedIndex = candidateIndex
        val callback = object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() {
                connecting = false
                failStreak = 0
                EventLog.add("Keeper: MediaBrowser connected → ${shortName(component)}")
                tryPrepareSession()
            }

            override fun onConnectionSuspended() {
                connecting = false
                EventLog.add("Keeper: соединение приостановлено (${shortName(component)})")
            }

            override fun onConnectionFailed() {
                connecting = false
                EventLog.add("Keeper: connect failed → ${shortName(component)}")
                // Try next candidate immediately (same failure batch), then back off.
                if (attemptedIndex == candidateIndex) {
                    candidateIndex++
                }
                if (candidateIndex < candidates.size) {
                    mainHandler.post {
                        if (!stopped && Prefs.keepPlayerService) {
                            ensureConnected(reason = "next candidate", allowColdWake = false)
                        }
                    }
                } else {
                    failStreak++
                    if (allowColdWake) coldWakePlayer(target)
                    scheduleRetry()
                }
            }
        }

        try {
            val mb = MediaBrowserCompat(appContext, component, callback, null)
            browser = mb
            mb.connect()
        } catch (t: Throwable) {
            connecting = false
            EventLog.add("Keeper: connect exception: ${t.message}")
            candidateIndex++
            if (candidateIndex < candidates.size) {
                mainHandler.post {
                    if (!stopped && Prefs.keepPlayerService) {
                        ensureConnected(reason = "next after exception", allowColdWake = false)
                    }
                }
            } else {
                failStreak++
                if (allowColdWake) coldWakePlayer(target)
                scheduleRetry()
            }
        }
    }

    private fun scheduleRetry() {
        mainHandler.removeCallbacks(retryRunnable)
        val delay = retryDelayMs(failStreak)
        EventLog.add("Keeper: следующий retry через ${delay / 1000} с (streak=$failStreak)")
        mainHandler.postDelayed(retryRunnable, delay)
    }

    private fun retryDelayMs(streak: Int): Long {
        // 15s, 30s, 60s, 120s, cap 180s — no battery-burning loops.
        val caps = longArrayOf(15_000L, 30_000L, 60_000L, 120_000L, 180_000L)
        val idx = streak.coerceIn(0, caps.lastIndex)
        return caps[idx]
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
            EventLog.add("Keeper: startService ${shortName(component)}")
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

    private fun disconnect(reason: String, logIfNoBrowser: Boolean) {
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
        } else if (logIfNoBrowser) {
            EventLog.add("Keeper: disconnect ($reason)")
        }
    }

    private fun findMediaBrowserServices(packageName: String): List<ComponentName> {
        val fromIntent = queryByMediaBrowserIntent(packageName)
        val fromPackage = scanPackageServices(packageName)
        return (fromIntent + fromPackage)
            .distinctBy { it.flattenToString() }
            .sortedWith(
                compareBy<ComponentName> { rankFor(it.className) }
                    .thenBy { it.className }
            )
    }

    private fun queryByMediaBrowserIntent(packageName: String): List<ComponentName> {
        val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(packageName)
        val resolved = try {
            appContext.packageManager.queryIntentServices(intent, PackageManager.MATCH_ALL)
        } catch (t: Throwable) {
            EventLog.add("Keeper: query MediaBrowserService: ${t.message}")
            emptyList()
        }
        return resolved.mapNotNull { it.serviceInfo }.map {
            ComponentName(it.packageName, it.name)
        }
    }

    /**
     * Some mods declare browser-like services without a clean intent-filter match
     * for third-party queries — scan exported services by name as fallback.
     */
    private fun scanPackageServices(packageName: String): List<ComponentName> {
        return try {
            @Suppress("DEPRECATION")
            val info = appContext.packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SERVICES
            )
            info.services
                ?.filter { svc ->
                    val n = svc.name.orEmpty()
                    n.contains("MediaBrowser", ignoreCase = true) ||
                        n.contains("MusicService", ignoreCase = true) ||
                        n.contains("MediaService", ignoreCase = true) ||
                        n.contains("PlaybackService", ignoreCase = true)
                }
                ?.map { ComponentName(it.packageName, it.name) }
                .orEmpty()
        } catch (t: Throwable) {
            EventLog.add("Keeper: scan services: ${t.message}")
            emptyList()
        }
    }

    /** Lower = better. Android Auto / Automotive endpoints usually reject us. */
    private fun rankFor(className: String): Int {
        val n = className.lowercase()
        return when {
            isAndroidAutoLike(n) -> 100
            n.contains("browser") -> 0
            n.contains("music") || n.contains("media") || n.contains("playback") -> 1
            else -> 10
        }
    }

    private fun isAndroidAutoLike(className: String): Boolean {
        val n = className.lowercase()
        return n.contains("androidauto") ||
            n.contains("android.auto") ||
            n.contains("automotive") ||
            n.contains(".car.") ||
            n.contains("carapp") ||
            n.endsWith("carservice")
    }

    private fun shortName(component: ComponentName): String {
        val simple = component.className.substringAfterLast('.')
        return simple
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
        private const val WATCHDOG_MS = 60_000L
        private const val COLD_WAKE_COOLDOWN_MS = 5 * 60_000L
    }
}
