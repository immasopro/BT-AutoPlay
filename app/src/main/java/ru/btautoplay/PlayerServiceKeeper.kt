package ru.btautoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.media.MediaBrowserService
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * Keeps the selected player warm for Origin Player / AVRCP.
 *
 * Strategy:
 * 1) Prefer a real MediaBrowserService (non-Android-Auto).
 * 2) If the only browser is Android Auto (Zvuk case) — MediaBrowser will reject us.
 *    Fall back to a long-lived [bindService] keep-alive + one cold wake so the
 *    player process stays up and can accept Origin Player commands.
 */
class PlayerServiceKeeper(private val appContext: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var browser: MediaBrowserCompat? = null
    private var processBind: ServiceConnection? = null
    private var processBindComponent: ComponentName? = null
    private var processBound = false

    private var connectedPackage: String? = null
    private var mode: Mode = Mode.Idle
    private var connecting = false
    private var stopped = true
    private var lastColdWakeAt = 0L
    private var candidateIndex = 0
    private var candidates: List<ComponentName> = emptyList()
    private var lastBrowserProbeAt = 0L

    private enum class Mode {
        Idle,
        MediaBrowser,
        ProcessBind
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (stopped || !Prefs.keepPlayerService) return
            when (mode) {
                Mode.MediaBrowser -> {
                    val mb = browser
                    if (mb == null || !mb.isConnected) {
                        ensureConnected(reason = "watchdog", allowColdWake = false)
                    }
                }
                Mode.ProcessBind -> {
                    if (!processBound) {
                        EventLog.add("Keeper: process bind потерян — восстанавливаю")
                        enterProcessBind(Prefs.targetPackage, allowColdWake = false)
                    } else {
                        // Rare re-probe in case a real MediaBrowser appears later.
                        val now = System.currentTimeMillis()
                        if (now - lastBrowserProbeAt >= BROWSER_REPROBE_MS) {
                            lastBrowserProbeAt = now
                            tryMediaBrowserAgain(Prefs.targetPackage)
                        } else {
                            tryPrepareViaSessionManager(Prefs.targetPackage)
                        }
                    }
                }
                Mode.Idle -> ensureConnected(reason = "watchdog", allowColdWake = false)
            }
            mainHandler.postDelayed(this, WATCHDOG_MS)
        }
    }

    fun start() {
        stopped = false
        candidateIndex = 0
        mode = Mode.Idle
        mainHandler.removeCallbacks(watchdogRunnable)
        ensureConnected(reason = "start", allowColdWake = true)
        mainHandler.postDelayed(watchdogRunnable, WATCHDOG_MS)
    }

    fun stop() {
        stopped = true
        mainHandler.removeCallbacks(watchdogRunnable)
        tearDown("stop")
    }

    fun refresh() {
        if (stopped) {
            start()
            return
        }
        if (!Prefs.keepPlayerService) {
            tearDown("pref off")
            return
        }
        val target = Prefs.targetPackage
        if (connectedPackage != null && connectedPackage != target) {
            tearDown("target changed")
            candidateIndex = 0
        }
        ensureConnected(reason = "refresh", allowColdWake = true)
    }

    private fun ensureConnected(reason: String, allowColdWake: Boolean) {
        if (!Prefs.keepPlayerService) {
            tearDown("pref off ($reason)")
            return
        }
        val target = Prefs.targetPackage
        if (!isPackageInstalled(target)) {
            EventLog.add("Keeper: пакет $target не установлен")
            tearDown("missing package")
            return
        }

        // Already healthy.
        if (mode == Mode.MediaBrowser && browser?.isConnected == true && connectedPackage == target) {
            return
        }
        if (mode == Mode.ProcessBind && processBound && connectedPackage == target) {
            return
        }
        if (connecting && connectedPackage == target) return

        connectedPackage = target
        candidates = findMediaBrowserServices(target)
        EventLog.add(
            "Keeper: кандидаты ($reason): " +
                (candidates.joinToString { shortName(it) }.ifBlank { "нет" })
        )

        val preferred = candidates.filterNot { isAndroidAutoLike(it.className) }
        val aaOnly = candidates.isNotEmpty() && preferred.isEmpty()

        if (aaOnly) {
            EventLog.add(
                "Keeper: только Android Auto MediaBrowser — bind/протокол нам закрыт, " +
                    "перехожу на process keep-alive"
            )
            enterProcessBind(target, allowColdWake)
            return
        }

        if (preferred.isEmpty() && candidates.isEmpty()) {
            EventLog.add("Keeper: MediaBrowserService не найден — process keep-alive")
            enterProcessBind(target, allowColdWake)
            return
        }

        // Try non-AA MediaBrowser candidates first.
        candidateIndex = 0
        candidates = preferred.ifEmpty { candidates }
        tryConnectCandidate(target, allowColdWake)
    }

    private fun tryMediaBrowserAgain(target: String) {
        val preferred = findMediaBrowserServices(target)
            .filterNot { isAndroidAutoLike(it.className) }
        if (preferred.isEmpty()) return
        EventLog.add("Keeper: re-probe обычного MediaBrowser (${preferred.size})")
        // Don't drop process bind until browser succeeds.
        candidates = preferred
        candidateIndex = 0
        connecting = true
        val component = preferred[0]
        val callback = object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() {
                connecting = false
                releaseProcessBind("browser ok")
                mode = Mode.MediaBrowser
                EventLog.add("Keeper: MediaBrowser connected → ${shortName(component)}")
                tryPrepareSessionFromBrowser()
            }

            override fun onConnectionFailed() {
                connecting = false
                EventLog.add("Keeper: re-probe failed, остаюсь на process bind")
            }

            override fun onConnectionSuspended() {
                connecting = false
            }
        }
        try {
            browser?.disconnect()
        } catch (_: Throwable) {
        }
        try {
            val mb = MediaBrowserCompat(appContext, component, callback, null)
            browser = mb
            mb.connect()
        } catch (t: Throwable) {
            connecting = false
            EventLog.add("Keeper: re-probe exception: ${t.message}")
        }
    }

    private fun tryConnectCandidate(target: String, allowColdWake: Boolean) {
        if (candidateIndex >= candidates.size) {
            EventLog.add("Keeper: обычный MediaBrowser не принял — process keep-alive")
            enterProcessBind(target, allowColdWake)
            return
        }

        val component = candidates[candidateIndex]
        connecting = true
        mode = Mode.Idle
        EventLog.add(
            "Keeper: MediaBrowser ${shortName(component)} " +
                "[${candidateIndex + 1}/${candidates.size}]"
        )
        tryStartPlayerService(component)

        val attempted = candidateIndex
        val callback = object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() {
                connecting = false
                mode = Mode.MediaBrowser
                releaseProcessBind("browser connected")
                EventLog.add("Keeper: MediaBrowser connected → ${shortName(component)}")
                tryPrepareSessionFromBrowser()
            }

            override fun onConnectionSuspended() {
                connecting = false
                EventLog.add("Keeper: MediaBrowser suspended")
            }

            override fun onConnectionFailed() {
                connecting = false
                EventLog.add("Keeper: MediaBrowser failed → ${shortName(component)}")
                if (attempted == candidateIndex) candidateIndex++
                mainHandler.post {
                    if (!stopped && Prefs.keepPlayerService) {
                        tryConnectCandidate(target, allowColdWake)
                    }
                }
            }
        }

        try {
            browser?.disconnect()
        } catch (_: Throwable) {
        }
        try {
            val mb = MediaBrowserCompat(appContext, component, callback, null)
            browser = mb
            mb.connect()
        } catch (t: Throwable) {
            connecting = false
            EventLog.add("Keeper: connect exception: ${t.message}")
            candidateIndex++
            mainHandler.post {
                if (!stopped && Prefs.keepPlayerService) {
                    tryConnectCandidate(target, allowColdWake)
                }
            }
        }
    }

    private fun enterProcessBind(target: String, allowColdWake: Boolean) {
        connecting = false
        mode = Mode.ProcessBind
        connectedPackage = target

        // Drop failed MediaBrowser client; keep process via raw bind.
        try {
            browser?.disconnect()
        } catch (_: Throwable) {
        }
        browser = null

        if (allowColdWake) coldWakePlayer(target)

        val bindTarget = pickBindComponent(target)
        if (bindTarget == null) {
            EventLog.add("Keeper: нечего биндить — только cold wake / session probe")
            mainHandler.postDelayed({ tryPrepareViaSessionManager(target) }, 2500L)
            return
        }

        if (processBound && processBindComponent == bindTarget) {
            EventLog.add("Keeper: process bind уже активен → ${shortName(bindTarget)}")
            tryPrepareViaSessionManager(target)
            return
        }

        releaseProcessBind("rebind")
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                processBound = true
                EventLog.add("Keeper: process bind OK → ${shortName(name ?: bindTarget)}")
                mainHandler.postDelayed({ tryPrepareViaSessionManager(target) }, 1500L)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                processBound = false
                EventLog.add("Keeper: process bind disconnected")
            }

            override fun onBindingDied(name: ComponentName?) {
                processBound = false
                EventLog.add("Keeper: process bind died")
            }

            override fun onNullBinding(name: ComponentName?) {
                // Service doesn't support bind — still may have been started briefly.
                processBound = true
                EventLog.add(
                    "Keeper: null binding (${shortName(name ?: bindTarget)}) — процесс всё же подняли"
                )
                mainHandler.postDelayed({ tryPrepareViaSessionManager(target) }, 1500L)
            }
        }

        processBind = conn
        processBindComponent = bindTarget
        val intent = Intent().setComponent(bindTarget)
        val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
        val ok = try {
            appContext.bindService(intent, conn, flags)
        } catch (t: Throwable) {
            EventLog.add("Keeper: bindService exception: ${t.message}")
            false
        }
        if (!ok) {
            processBind = null
            processBindComponent = null
            processBound = false
            EventLog.add("Keeper: bindService вернул false → ${shortName(bindTarget)}")
        } else {
            EventLog.add("Keeper: bindService… → ${shortName(bindTarget)}")
        }
    }

    private fun pickBindComponent(packageName: String): ComponentName? {
        val browsers = findMediaBrowserServices(packageName)
        // Prefer non-AA, else AA (still useful as process keep-alive target).
        return browsers.firstOrNull { !isAndroidAutoLike(it.className) }
            ?: browsers.firstOrNull()
            ?: scanPackageServices(packageName).firstOrNull()
    }

    private fun tryPrepareSessionFromBrowser() {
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

    private fun tryPrepareViaSessionManager(targetPackage: String) {
        try {
            val msm = appContext.getSystemService(MediaSessionManager::class.java) ?: return
            val controllers: List<MediaController> = msm.getActiveSessions(null).orEmpty()
            val target = controllers.firstOrNull { it.packageName == targetPackage }
            if (target == null) {
                EventLog.add("Keeper: активной MediaSession $targetPackage пока нет")
                return
            }
            EventLog.add("Keeper: нашёл MediaSession, шлю prepare/play-ready")
            try {
                target.transportControls.prepare()
            } catch (_: Throwable) {
                // prepare may be unsupported; session presence alone helps Origin Player.
            }
        } catch (t: Throwable) {
            EventLog.add("Keeper: MediaSessionManager: ${t.message}")
        }
    }

    private fun tryStartPlayerService(component: ComponentName) {
        try {
            appContext.startService(Intent().setComponent(component))
            EventLog.add("Keeper: startService ${shortName(component)}")
        } catch (t: Throwable) {
            EventLog.add("Keeper: startService отказ: ${t.message}")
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

    private fun releaseProcessBind(reason: String) {
        val conn = processBind
        processBind = null
        processBindComponent = null
        val wasBound = processBound
        processBound = false
        if (conn != null) {
            try {
                appContext.unbindService(conn)
            } catch (_: Throwable) {
            }
            if (wasBound) EventLog.add("Keeper: unbind ($reason)")
        }
    }

    private fun tearDown(reason: String) {
        connecting = false
        mode = Mode.Idle
        connectedPackage = null
        try {
            browser?.disconnect()
        } catch (_: Throwable) {
        }
        browser = null
        releaseProcessBind(reason)
        EventLog.add("Keeper: stop ($reason)")
    }

    private fun findMediaBrowserServices(packageName: String): List<ComponentName> {
        return (queryByMediaBrowserIntent(packageName) + scanPackageServices(packageName))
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

    private fun shortName(component: ComponentName): String =
        component.className.substringAfterLast('.')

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
        private const val BROWSER_REPROBE_MS = 10 * 60_000L
        private const val COLD_WAKE_COOLDOWN_MS = 5 * 60_000L
    }
}
