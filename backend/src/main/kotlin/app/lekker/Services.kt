package app.lekker

import app.lekker.auth.AuthService
import app.lekker.core.AppConfig
import app.lekker.core.EventBus
import app.lekker.household.HouseholdService

/**
 * One of each service. Routes and MCP tools reach data only through these, so
 * the database stays behind them.
 */
class Services(config: AppConfig, val events: EventBus) {
    val auth = AuthService(config)
    val households = HouseholdService(events)
}
