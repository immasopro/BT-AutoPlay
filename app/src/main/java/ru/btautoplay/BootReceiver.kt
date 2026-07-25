package ru.btautoplay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        Prefs.init(context)
        EventLog.init(context)
        if (Prefs.shouldRunService()) {
            EventLog.add("Boot/update: стартую службу")
            BtMonitorService.start(context)
        } else {
            EventLog.add("Boot/update: оба режима выключены")
        }
    }
}
