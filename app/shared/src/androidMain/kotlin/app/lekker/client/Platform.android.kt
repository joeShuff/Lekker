package app.lekker.client

import android.content.Context
import app.lekker.client.offline.SavedFiles
import app.lekker.client.timers.Alarms
import app.lekker.client.timers.AndroidAlarms
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.io.files.Path
import org.koin.dsl.module

/** What only Android can make. */
fun androidModule(context: Context) = module {
    // The app's private storage, which other apps can't read and backups leave out.
    single<Settings> { SharedPreferencesSettings(context.getSharedPreferences("session", Context.MODE_PRIVATE)) }
    single<HttpClientEngine> { OkHttp.create() }
    single<Alarms> { AndroidAlarms(context) }
    single { SavedFiles(Path(context.noBackupFilesDir.path, "lekker")) }
}
