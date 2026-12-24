package app.lekker.client.domain

/** Keeps the app in step with the server, and with who is signed in. */
interface Sync {
    /** Runs until cancelled, which is while the app is on screen. */
    suspend fun run()
}
