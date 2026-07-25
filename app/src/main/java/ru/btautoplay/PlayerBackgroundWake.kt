package ru.btautoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.service.media.MediaBrowserService
import android.view.KeyEvent

/**
 * Wake / start the target player without bringing its UI to the foreground.
 * Uses startService / media-button / MediaSession — Activity launch only if allowed.
 */
object PlayerBackgroundWake {

    fun wake(context: Context, targetPackage: String, reason: String): Boolean {
        val app = context.applicationContext
        EventLog.add("Wake ($reason) → $targetPackage [фон]")

        if (!isInstalled(app, targetPackage)) {
            EventLog.add("Wake: пакет не установлен")
            return false
        }

        var any = false
        any = startMediaServices(app, targetPackage) || any
        any = dispatchMediaPlay(app) || any

        val session = MediaNotificationListener.activeSessionsFor(app, targetPackage)
        if (session != null) {
            try {
                session.transportControls.prepare()
                EventLog.add("Wake: prepare() по существующей MediaSession")
                any = true
            } catch (t: Throwable) {
                EventLog.add("Wake: prepare() отказ: ${t.message}")
            }
        }

        if (Prefs.allowForegroundLaunch) {
            // User allowed UI recovery — use it when there is still no live session.
            if (session == null) {
                any = launchForeground(app, targetPackage) || any
            }
        } else if (!any) {
            EventLog.add(
                "Wake: фоновый старт без UI; " +
                    "если сессии нет — включите «Открывать плеер на весь экран» или откройте плеер вручную один раз"
            )
        }
        return any
    }

    fun launchForegroundIfAllowed(context: Context, targetPackage: String): Boolean {
        if (!Prefs.allowForegroundLaunch) {
            EventLog.add("Wake: foreground Activity запрещён настройкой")
            return false
        }
        return launchForeground(context.applicationContext, targetPackage)
    }

    private fun startMediaServices(context: Context, packageName: String): Boolean {
        val components = findWakeComponents(context, packageName)
        if (components.isEmpty()) {
            EventLog.add("Wake: media/service компоненты не найдены")
            return false
        }
        var started = false
        for (component in components) {
            try {
                context.startService(Intent().setComponent(component))
                EventLog.add("Wake: startService ${component.className.substringAfterLast('.')}")
                started = true
            } catch (t: Throwable) {
                EventLog.add(
                    "Wake: startService ${component.className.substringAfterLast('.')} " +
                        "отказ: ${t.message}"
                )
            }
        }
        return started
    }

    private fun dispatchMediaPlay(context: Context): Boolean {
        return try {
            val am = context.getSystemService(AudioManager::class.java) ?: return false
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0)
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
            EventLog.add("Wake: MEDIA_PLAY (фон)")
            true
        } catch (t: Throwable) {
            EventLog.add("Wake: MEDIA_PLAY ошибка: ${t.message}")
            false
        }
    }

    private fun launchForeground(context: Context, targetPackage: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(targetPackage) ?: run {
            EventLog.add("Wake: нет launch Intent")
            return false
        }
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        return try {
            context.startActivity(launch)
            EventLog.add("Wake: Activity на экране $targetPackage")
            true
        } catch (t: Throwable) {
            EventLog.add("Wake: Activity ошибка: ${t.message}")
            false
        }
    }

    private fun findWakeComponents(context: Context, packageName: String): List<ComponentName> {
        val fromIntent = queryBrowserServices(context, packageName)
        val fromScan = scanNamedServices(context, packageName)
        return (fromIntent + fromScan)
            .distinctBy { it.flattenToString() }
            // Prefer non-AA first, but still try AA startService as process wake.
            .sortedWith(
                compareBy<ComponentName> { rank(it.className) }
                    .thenBy { it.className }
            )
    }

    private fun queryBrowserServices(context: Context, packageName: String): List<ComponentName> {
        val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(packageName)
        return try {
            context.packageManager.queryIntentServices(intent, PackageManager.MATCH_ALL)
                .mapNotNull { it.serviceInfo }
                .map { ComponentName(it.packageName, it.name) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun scanNamedServices(context: Context, packageName: String): List<ComponentName> {
        return try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(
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
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun rank(className: String): Int {
        val n = className.lowercase()
        return when {
            n.contains("androidauto") || n.contains("automotive") -> 50
            n.contains("browser") || n.contains("music") || n.contains("media") -> 0
            else -> 10
        }
    }

    private fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
