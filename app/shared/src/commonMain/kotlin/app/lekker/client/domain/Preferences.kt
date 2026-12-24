package app.lekker.client.domain

/** Small choices remembered on this phone, like which list was open. Signing out forgets them. */
interface Preferences {
    operator fun get(key: String): Long?

    operator fun set(key: String, value: Long)
}
