package ru.btautoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Needed so [MediaSessionManager.getActiveSessions] works for a normal app.
 * Without this (or MEDIA_CONTENT_CONTROL), Android throws
 * "Missing permission to control media."
 */
class MediaNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) = Unit
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = Unit

    companion object {
        fun component(context: Context): ComponentName =
            ComponentName(context, MediaNotificationListener::class.java)

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val me = component(context).flattenToString()
            return flat.split(':').any { it.equals(me, ignoreCase = true) }
        }

        fun openSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        fun activeSessionsFor(context: Context, packageName: String): MediaController? {
            if (!isEnabled(context)) return null
            return try {
                val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
                msm.getActiveSessions(component(context))
                    .firstOrNull { it.packageName == packageName }
            } catch (_: SecurityException) {
                null
            } catch (_: Throwable) {
                null
            }
        }
    }
}
