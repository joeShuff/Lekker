package app.lekker.client.domain

/** Something the server knows, as far as this phone has heard. The screen follows when any of it changes. */
interface Fetched<out T : Any> {
    /** Null until it has been fetched once. Changes made here show straight away. */
    val value: T?

    /** What went wrong with the last fetch or change. Having no connection only counts while there's nothing to show. */
    val error: String?

    /** True when [value] is only what the phone remembers from the last time the app was open. */
    val isOld: Boolean

    /** Fetches it again. Safe to call at any time. */
    suspend fun refresh()

    /** Fetches it now, and again whenever it may have changed. Runs until cancelled. */
    suspend fun keepFresh()
}
