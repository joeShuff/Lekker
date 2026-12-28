package app.lekker.history

import app.lekker.auth.Ctx
import app.lekker.core.db

/** The household's history: every feature's events together. Each feature records its own, and undoes them. */
class HistoryService {
    /** What happened in the household lately, newest first. */
    suspend fun recent(ctx: Ctx) = db { householdHistory(ctx.householdId) }
}
