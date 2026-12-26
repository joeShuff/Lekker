package app.lekker.client.usesoon.domain

import app.lekker.client.domain.Fetched
import app.lekker.usesoon.UseSoonItem
import app.lekker.usesoon.UseSoonList

/** What was done about something that should be eaten. */
enum class Dealt { Used, Snoozed, Frozen }

/** What to eat first, as the server guesses. Changes show straight away, and are taken back if the server refuses. */
interface UseSoonRepository {
    fun list(): Fetched<UseSoonList>

    /** It's used up, still fine for a couple of days, or in the freezer. It leaves the list. */
    fun deal(item: UseSoonItem, how: Dealt)

    /** Remembers how many days something keeps, by its [UseSoonItem.keepName]. */
    fun setKeepDays(name: String, days: Int)

    /** Never shows something, or shows it again. */
    fun setHidden(name: String, hidden: Boolean)
}
