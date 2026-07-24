package ru.zvuk.btautoplay

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

class BtConnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        if (!Prefs.enabled) {
            EventLog.add("BT connect ignored: автозапуск выключен")
            return
        }
        if (!hasConnectPermission(context)) {
            EventLog.add("BT connect ignored: нет BLUETOOTH_CONNECT")
            return
        }

        val device = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return

        val mac = try {
            device.address
        } catch (_: SecurityException) {
            EventLog.add("BT connect: нет доступа к MAC")
            return
        }

        val name = try {
            device.name ?: "без имени"
        } catch (_: SecurityException) {
            "без имени"
        }

        EventLog.add("BT connect: $name ($mac)")

        if (!Prefs.isMacSelected(mac)) {
            EventLog.add("Устройство не в списке триггеров")
            return
        }

        if (!TriggerDebounce.allow(mac)) {
            EventLog.add("Debounce: повторный connect пропущен")
            return
        }

        // Keep process / notification alive for OriginOS background kills.
        BtMonitorService.start(context)
        MediaKick.kick(context, "BT $name")
    }

    private fun hasConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }
}

object TriggerDebounce {
    private const val WINDOW_MS = 12_000L
    private val lastByMac = mutableMapOf<String, Long>()

    @Synchronized
    fun allow(mac: String): Boolean {
        val key = mac.uppercase()
        val now = System.currentTimeMillis()
        val last = lastByMac[key] ?: 0L
        if (now - last < WINDOW_MS) return false
        lastByMac[key] = now
        return true
    }
}
