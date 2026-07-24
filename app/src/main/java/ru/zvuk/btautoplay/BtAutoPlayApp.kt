package ru.zvuk.btautoplay

import android.app.Application

class BtAutoPlayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EventLog.init(this)
        Prefs.init(this)
    }
}
