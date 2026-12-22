package app.lekker.client

import android.content.Context
import app.lekker.client.timers.AndroidAlarms
import app.lekker.client.offline.SavedFiles
import com.russhwolf.settings.SharedPreferencesSettings
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.io.files.Path

/** Keeps the sign-in in the app's private storage, which other apps can't read and backups leave out. */
fun createLekker(context: Context) = Lekker(
    settings = SharedPreferencesSettings(context.getSharedPreferences("session", Context.MODE_PRIVATE)),
    engine = OkHttp.create(),
    alarms = AndroidAlarms(context),
    files = SavedFiles(Path(context.noBackupFilesDir.path, "lekker")),
)
