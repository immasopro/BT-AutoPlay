package ru.zvuk.btautoplay

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val TARGET_PACKAGE = "com.spotify.music"
    private const val PREFS = "zvuk_bt_autoplay"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DELAY_MS = "delay_ms"
    private const val KEY_MACS = "selected_macs"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var delayMs: Long
        get() = prefs.getLong(KEY_DELAY_MS, 2500L).coerceIn(500L, 15000L)
        set(value) = prefs.edit().putLong(KEY_DELAY_MS, value.coerceIn(500L, 15000L)).apply()

    fun selectedMacs(): Set<String> =
        prefs.getStringSet(KEY_MACS, emptySet())?.map { it.uppercase() }?.toSet().orEmpty()

    fun setSelectedMacs(macs: Set<String>) {
        prefs.edit().putStringSet(KEY_MACS, macs.map { it.uppercase() }.toSet()).apply()
    }

    fun isMacSelected(mac: String): Boolean =
        selectedMacs().contains(mac.uppercase())
}
