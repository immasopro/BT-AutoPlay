package ru.btautoplay

import java.util.concurrent.CopyOnWriteArraySet

/** Tracks currently ACL/profile-connected Bluetooth device MACs. */
object BtConnectionTracker {
    private val connectedMacs = CopyOnWriteArraySet<String>()

    fun onConnected(mac: String) {
        connectedMacs.add(mac.uppercase())
    }

    fun onDisconnected(mac: String) {
        connectedMacs.remove(mac.uppercase())
    }

    fun connectedMacs(): Set<String> = connectedMacs.toSet()

    fun isConnected(mac: String): Boolean = connectedMacs.contains(mac.uppercase())

    /** True if at least one user-selected trigger device is currently connected. */
    fun hasSelectedConnected(): Boolean {
        val selected = Prefs.selectedMacs()
        if (selected.isEmpty()) return false
        return connectedMacs.any { it in selected }
    }
}
