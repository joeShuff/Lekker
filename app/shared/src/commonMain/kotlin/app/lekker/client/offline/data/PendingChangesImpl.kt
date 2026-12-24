package app.lekker.client.offline.data

import app.lekker.client.data.LekkerApi
import app.lekker.client.domain.Session
import app.lekker.client.offline.domain.Failed
import app.lekker.client.offline.domain.PendingChanges

class PendingChangesImpl(private val outbox: Outbox, private val api: LekkerApi, private val session: Session) : PendingChanges {
    override val reachable: Boolean get() = api.reachable
    override val waiting: Int get() = outbox.waiting(session.owner).size
    override val failed: List<Failed> get() = outbox.failed(session.owner)

    override fun dismissFailed() = outbox.dismissFailed(session.owner)
}
