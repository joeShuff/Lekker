package app.lekker.android

import android.app.Application
import app.lekker.client.androidModule
import app.lekker.client.startLekker

class LekkerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startLekker(androidModule(this))
    }
}
