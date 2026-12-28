package app.lekker.history

import app.lekker.auth.Ctx
import app.lekker.core.iso
import app.lekker.core.now
import app.lekker.household.Users
import app.lekker.plan.planHistory
import app.lekker.shopping.shoppingHistory
import app.lekker.stock.stockHistory
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Instant

/** Two weeks, the same as the plan's and the shopping lists' own histories. Everything older is only in the database. */
private const val HISTORY_DAYS = 14L
private const val HISTORY_LIMIT = 500

fun JdbcTransaction.recordHousehold(ctx: Ctx, kind: HouseholdEventKind, name: String, details: HouseholdEventDetails = HouseholdEventDetails()) =
    recordHousehold(ctx.householdId, ctx.userId, kind, name, details.copy(via = ctx.via))

/** Adds a line to the household's history. */
fun JdbcTransaction.recordHousehold(
    householdId: Long, userId: Long, kind: HouseholdEventKind, name: String, details: HouseholdEventDetails = HouseholdEventDetails(),
) {
    HouseholdEvents.insert {
        it[HouseholdEvents.householdId] = householdId
        it[HouseholdEvents.kind] = kind.code
        it[HouseholdEvents.name] = name
        it[HouseholdEvents.userId] = userId
        it[at] = now()
        it[HouseholdEvents.details] = details
    }
}

private val areas = HouseholdEventKind.entries.associate { it.code to it.area }

/** Everything that happened in the household in the last [HISTORY_DAYS] days, newest first. */
fun JdbcTransaction.householdHistory(householdId: Long): List<HistoryEntry> {
    val since = now().minusDays(HISTORY_DAYS)
    val entries = planHistory(householdId).map { HistoryEntry(HistoryArea.PLAN, it.at, meal = it) } +
        shoppingHistory(householdId).map { HistoryEntry(HistoryArea.SHOPPING, it.at, item = it) } +
        stockHistory(householdId, since, HISTORY_LIMIT).map { HistoryEntry(HistoryArea.FREEZER, it.at, stock = it) } +
        householdEvents(householdId).map { HistoryEntry(areas[it.kind] ?: HistoryArea.HOUSEHOLD, it.at, event = it) }
    return entries.sortedByDescending { Instant.parse(it.at) }
}

/** What happened to the household's recipes, lists, people and settings in the last [HISTORY_DAYS] days, newest first. */
fun JdbcTransaction.householdEvents(householdId: Long): List<HouseholdEventDto> =
    HouseholdEvents.join(Users, JoinType.LEFT, HouseholdEvents.userId, Users.id).selectAll()
        .where { (HouseholdEvents.householdId eq householdId) and (HouseholdEvents.at greaterEq now().minusDays(HISTORY_DAYS)) }
        .orderBy(HouseholdEvents.at to SortOrder.DESC, HouseholdEvents.id to SortOrder.DESC).limit(HISTORY_LIMIT)
        .map {
            HouseholdEventDto(
                id = it[HouseholdEvents.id].value,
                kind = it[HouseholdEvents.kind],
                name = it[HouseholdEvents.name],
                by = it.getOrNull(Users.displayName),
                at = it[HouseholdEvents.at].iso(),
                details = it[HouseholdEvents.details],
            )
        }
