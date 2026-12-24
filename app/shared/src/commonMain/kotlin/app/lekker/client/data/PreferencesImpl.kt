package app.lekker.client.data

import app.lekker.client.domain.Preferences
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set

/** Kept in the phone's settings. */
class PreferencesImpl(private val settings: Settings) : Preferences {
    override operator fun get(key: String): Long? = settings.getLongOrNull(PREFIX + key)

    override operator fun set(key: String, value: Long) {
        settings[PREFIX + key] = value
    }

    internal companion object {
        const val PREFIX = "pref."
    }
}
