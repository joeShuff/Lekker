package app.lekker.client.data

import app.lekker.auth.MeResponse
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.serialization.SerializationException

/** What the phone remembers between launches: the server, the session token and who is signed in. */
class SessionStore(private val settings: Settings) {
    var server: String?
        get() = settings.getStringOrNull("server")
        set(value) = put("server", value)

    val token: String?
        get() = settings.getStringOrNull("token")

    /** The last known account, so the app opens signed in even without a connection. */
    val me: MeResponse?
        get() = settings.getStringOrNull("me")?.let {
            try {
                lekkerJson.decodeFromString<MeResponse>(it)
            } catch (_: SerializationException) {
                null // Saved by a version of the app with a different shape. The server has the real one.
            }
        }

    fun signIn(token: String, me: MeResponse) {
        put("token", token)
        updateMe(me)
    }

    fun updateMe(me: MeResponse) = put("me", lekkerJson.encodeToString(me))

    /** Forgets everything but the server. */
    fun signOut() {
        put("token", null)
        put("me", null)
        settings.keys.filter { it.startsWith(PreferencesImpl.PREFIX) }.forEach(settings::remove)
    }

    private fun put(key: String, value: String?) {
        if (value == null) settings.remove(key) else settings[key] = value
    }
}
