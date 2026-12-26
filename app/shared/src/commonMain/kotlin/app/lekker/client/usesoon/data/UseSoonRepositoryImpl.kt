package app.lekker.client.usesoon.data

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.client.usesoon.domain.Dealt
import app.lekker.client.usesoon.domain.UseSoonRepository
import app.lekker.client.usesoon.domain.isSame
import app.lekker.usesoon.KeepInput
import app.lekker.usesoon.UseSoonItem
import app.lekker.usesoon.UseSoonList

/** The "use soon" part of the server's API. */
class UseSoonRepositoryImpl(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) : UseSoonRepository {
    // The server works it out from what was bought, stored and planned.
    override fun list(): Cached<UseSoonList> = cache.of("/api/use-soon", "use-soon", "shopping", "stock", "plan", "ingredients")

    override fun deal(item: UseSoonItem, how: Dealt) {
        val action = when (how) {
            Dealt.Used -> "used"
            Dealt.Snoozed -> "snooze"
            Dealt.Frozen -> "freeze"
        }
        list().change({ list -> list.copy(items = list.items.filterNot { it.isSame(item) }) }) {
            api.post<Unit, Map<String, String>>("/api/use-soon/${item.source}/${item.id}/$action", emptyMap())
            live.changed("stock")
        }
    }

    override fun setKeepDays(name: String, days: Int) = list().change({ list ->
        list.copy(items = list.items.map { if (it.keepName == name) it.copy(keepDays = days) else it })
    }) { save(KeepInput(name, days = days)) }

    override fun setHidden(name: String, hidden: Boolean) = list().change({ list ->
        if (hidden) list.copy(items = list.items.filter { it.keepName != name }, hidden = (list.hidden + name).distinct()) else list.copy(hidden = list.hidden - name)
    }) { save(KeepInput(name, hidden = hidden)) }

    private suspend fun save(input: KeepInput) = api.put<Unit, KeepInput>("/api/use-soon/keep-times", input)
}
