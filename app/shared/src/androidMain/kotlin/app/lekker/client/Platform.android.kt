package app.lekker.client

import android.content.Context
import app.lekker.client.timers.AndroidAlarms
import com.russhwolf.settings.SharedPreferencesSettings
import io.ktor.client.engine.okhttp.OkHttp

/** Keeps the sign-in in the app's private storage, which other apps can't read and backups leave out. */
fun createLekker(context: Context) = Lekker(
    settings = SharedPreferencesSettings(context.getSharedPreferences("session", Context.MODE_PRIVATE)),
    engine = OkHttp.create(),
    alarms = AndroidAlarms(context),
)
