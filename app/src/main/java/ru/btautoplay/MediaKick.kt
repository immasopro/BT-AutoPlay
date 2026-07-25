package ru.btautoplay

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

object MediaKick {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun kick(context: Context, reason: String) {
        val app = context.applicationContext
        val targetPackage = Prefs.targetPackage
        EventLog.add("Kick ($reason) → $targetPackage")

        if (!isPackageInstalled(app, targetPackage)) {
            EventLog.add("Пакет $targetPackage не установлен")
            return
        }

        launchTarget(app, targetPackage)
        val delay = Prefs.delayMs
        EventLog.add("Жду ${delay} мс перед Play")
        mainHandler.postDelayed({
            sendPlay(app, targetPackage)
        }, delay)
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun launchTarget(context: Context, targetPackage: String) {
        val launch = context.packageManager.getLaunchIntentForPackage(targetPackage)
        if (launch == null) {
            EventLog.add("Нет launch Intent для $targetPackage")
            return
        }
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        try {
            context.startActivity(launch)
            EventLog.add("Запустил приложение")
        } catch (t: Throwable) {
            EventLog.add("Не удалось открыть Activity: ${t.message}")
        }
    }

    private fun sendPlay(context: Context, targetPackage: String) {
        var playedViaSession = false
        try {
            val msm = context.getSystemService(MediaSessionManager::class.java)
            val controllers: List<MediaController> =
                msm?.getActiveSessions(null).orEmpty()
            val target = controllers.firstOrNull {
                it.packageName == targetPackage
            }
            if (target != null) {
                target.transportControls.play()
                playedViaSession = true
                EventLog.add("Play через MediaController (${target.packageName})")
            } else {
                EventLog.add("Активная MediaSession плеера пока не найдена")
            }
        } catch (t: Throwable) {
            EventLog.add("MediaController недоступен: ${t.message}")
        }

        // Always also dispatch media key as fallback / kick for apps without session yet.
        try {
            val am = context.getSystemService(AudioManager::class.java)
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0)
            am?.dispatchMediaKeyEvent(down)
            am?.dispatchMediaKeyEvent(up)
            EventLog.add(
                if (playedViaSession) "Дополнительно отправлен MEDIA_PLAY"
                else "Отправлен MEDIA_PLAY"
            )
        } catch (t: Throwable) {
            EventLog.add("MEDIA_PLAY ошибка: ${t.message}")
        }
    }
}
