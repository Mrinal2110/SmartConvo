package app.smartconvo.admin

import android.app.Application

class AdminApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
    }
}
