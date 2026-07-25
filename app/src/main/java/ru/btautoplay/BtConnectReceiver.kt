package ru.btautoplay

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Tracks BT connect/disconnect and triggers MediaKick only for BT-autoplay mode.
 *
 * Manifest receiver must be exported=true: ACL/A2DP/Headset broadcasts come from the
 * Bluetooth stack (not the system UID), so exported=false silently drops them.
 */
class BtConnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Prefs.init(context)
        EventLog.init(context)

        when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED ->
                handleConnected(context, intent, reasonPrefix = "ACL")

            BluetoothDevice.ACTION_ACL_DISCONNECTED ->
                handleDisconnected(context, intent, reasonPrefix = "ACL")

            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(
                    BluetoothProfile.EXTRA_STATE,
                    BluetoothProfile.STATE_DISCONNECTED
                )
                val profile =
                    if (action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) "A2DP" else "Headset"
                when (state) {
                    BluetoothProfile.STATE_CONNECTED ->
                        handleConnected(context, intent, reasonPrefix = profile)
                    BluetoothProfile.STATE_DISCONNECTED ->
                        handleDisconnected(context, intent, reasonPrefix = profile)
                }
            }
        }
    }

    private fun handleConnected(context: Context, intent: Intent, reasonPrefix: String) {
        if (!hasConnectPermission(context)) {
            EventLog.add("$reasonPrefix ignored: нет BLUETOOTH_CONNECT")
            return
        }

        val device = deviceFrom(intent) ?: run {
            EventLog.add("$reasonPrefix: нет EXTRA_DEVICE")
            return
        }

        val mac = try {
            device.address
        } catch (_: SecurityException) {
            EventLog.add("$reasonPrefix: нет доступа к MAC")
            return
        }

        val name = try {
            device.name ?: "без имени"
        } catch (_: SecurityException) {
            "без имени"
        }

        BtConnectionTracker.onConnected(mac)
        EventLog.add("$reasonPrefix connect: $name ($mac)")

        // BT-gated auto-restart may become eligible now.
        if (Prefs.keepPlayerService && Prefs.autoRestartPlayer) {
            BtMonitorService.notifyBtChanged(context)
        }

        if (!Prefs.enabled) {
            EventLog.add("$reasonPrefix: BT-автозапуск выключен (MEDIA_PLAY не шлём)")
            return
        }
        if (!Prefs.isMacSelected(mac)) {
            EventLog.add("Устройство не в списке триггеров")
            return
        }
        if (!TriggerDebounce.allow(mac)) {
            EventLog.add("Debounce: повторный connect пропущен")
            return
        }

        BtMonitorService.start(context)
        MediaKick.kick(context, "$reasonPrefix $name")
    }

    private fun handleDisconnected(context: Context, intent: Intent, reasonPrefix: String) {
        if (!hasConnectPermission(context)) return
        val device = deviceFrom(intent) ?: return
        val mac = try {
            device.address
        } catch (_: SecurityException) {
            return
        }
        val name = try {
            device.name ?: "без имени"
        } catch (_: SecurityException) {
            "без имени"
        }
        BtConnectionTracker.onDisconnected(mac)
        EventLog.add("$reasonPrefix disconnect: $name ($mac)")

        // Cancel BT-gated pending restarts when no selected device remains.
        if (Prefs.autoRestartOnlyWhenBtConnected) {
            BtMonitorService.notifyBtChanged(context)
        }
    }

    private fun deviceFrom(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun hasConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        fun intentFilter(): IntentFilter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }

        fun register(context: Context, receiver: BtConnectReceiver) {
            ContextCompat.registerReceiver(
                context,
                receiver,
                intentFilter(),
                ContextCompat.RECEIVER_EXPORTED
            )
        }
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
