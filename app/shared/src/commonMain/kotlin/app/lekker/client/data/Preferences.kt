package app.lekker.client.data

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set

/** Small choices remembered on this phone, like which list was open. Signing out forgets them. */
class Preferences(private val settings: Settings) {
    operator fun get(key: String): Long? = settings.getLongOrNull(PREFIX + key)

    operator fun set(key: String, value: Long) {
        settings[PREFIX + key] = value
    }

    internal companion object {
        const val PREFIX = "pref."
    }
}
