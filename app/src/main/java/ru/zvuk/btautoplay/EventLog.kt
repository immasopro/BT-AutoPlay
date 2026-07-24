package ru.zvuk.btautoplay

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object EventLog {
    private const val PREFS = "zvuk_bt_autoplay_log"
    private const val KEY_LINES = "lines"
    private const val MAX_LINES = 80

    private lateinit var prefs: SharedPreferences
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val listeners = mutableListOf<() -> Unit>()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun add(message: String) {
        val line = "${timeFormat.format(Date())}  $message"
        val current = lines().toMutableList()
        current.add(0, line)
        while (current.size > MAX_LINES) {
            current.removeAt(current.lastIndex)
        }
        prefs.edit().putString(KEY_LINES, current.joinToString("\n")).apply()
        listeners.toList().forEach { it.invoke() }
    }

    fun lines(): List<String> {
        val raw = prefs.getString(KEY_LINES, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split('\n')
    }

    fun text(): String = lines().joinToString("\n").ifBlank { "Лог пуст" }

    fun clear() {
        prefs.edit().remove(KEY_LINES).apply()
        listeners.toList().forEach { it.invoke() }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }
}
