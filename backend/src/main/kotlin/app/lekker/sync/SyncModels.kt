package app.lekker.sync

/** What to do with a change a phone sent. */
sealed interface Received {
    /** Not seen before: apply it. */
    data object New : Received

    /** The same change is being applied right now, so its answer isn't known yet. */
    data object InProgress : Received

    /** Already applied, with this answer. */
    data class Applied(val status: Int, val body: String?) : Received
}
