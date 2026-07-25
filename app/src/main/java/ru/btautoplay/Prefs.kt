package ru.btautoplay

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val DEFAULT_TARGET_PACKAGE = "com.spotify.music"

    const val KEY_ENABLED = "enabled"
    const val KEY_KEEP_PLAYER_SERVICE = "keep_player_service"
    const val KEY_AUTO_RESTART_PLAYER = "auto_restart_player"
    const val KEY_AUTO_RESTART_ONLY_WHEN_BT = "auto_restart_only_when_bt"
    const val KEY_ALLOW_FOREGROUND_LAUNCH = "allow_foreground_launch"
    const val KEY_TARGET_PACKAGE = "target_package"

    private const val PREFS = "bt_autoplay"
    private const val KEY_DELAY_MS = "delay_ms"
    private const val KEY_AUTO_RESTART_DELAY_SEC = "auto_restart_delay_sec"
    private const val KEY_MACS = "selected_macs"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** BT AutoPlay foreground service should run when either agent mode is on. */
    fun shouldRunService(): Boolean = enabled || keepPlayerService

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    /** Keep selected player's service alive for Origin Player / AVRCP (no MEDIA_PLAY). */
    var keepPlayerService: Boolean
        get() = prefs.getBoolean(KEY_KEEP_PLAYER_SERVICE, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_PLAYER_SERVICE, value).apply()

    /**
     * After the player process/service is force-stopped or bind dies,
     * automatically bring it back (requires [keepPlayerService]).
     */
    var autoRestartPlayer: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RESTART_PLAYER, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_RESTART_PLAYER, value).apply()

    /**
     * When true, auto-restart runs only while a selected BT trigger device is connected.
     */
    var autoRestartOnlyWhenBtConnected: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RESTART_ONLY_WHEN_BT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_RESTART_ONLY_WHEN_BT, value).apply()

    /** Delay before auto-restart after player death, in seconds. */
    var autoRestartDelaySec: Long
        get() = prefs.getLong(KEY_AUTO_RESTART_DELAY_SEC, 5L).coerceIn(1L, 120L)
        set(value) = prefs.edit()
            .putLong(KEY_AUTO_RESTART_DELAY_SEC, value.coerceIn(1L, 120L))
            .apply()

    /**
     * If false (default), never bring the player Activity to fullscreen —
     * only startService / bind / MediaSession prepare.
     */
    var allowForegroundLaunch: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_FOREGROUND_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_FOREGROUND_LAUNCH, value).apply()

    var delayMs: Long
        get() = prefs.getLong(KEY_DELAY_MS, 2500L).coerceIn(500L, 15000L)
        set(value) = prefs.edit().putLong(KEY_DELAY_MS, value.coerceIn(500L, 15000L)).apply()

    var targetPackage: String
        get() = prefs.getString(KEY_TARGET_PACKAGE, DEFAULT_TARGET_PACKAGE)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_TARGET_PACKAGE
        set(value) = prefs.edit().putString(KEY_TARGET_PACKAGE, value.trim()).apply()

    fun selectedMacs(): Set<String> =
        prefs.getStringSet(KEY_MACS, emptySet())?.map { it.uppercase() }?.toSet().orEmpty()

    fun setSelectedMacs(macs: Set<String>) {
        prefs.edit().putStringSet(KEY_MACS, macs.map { it.uppercase() }.toSet()).apply()
    }

    fun isMacSelected(mac: String): Boolean =
        selectedMacs().contains(mac.uppercase())

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
