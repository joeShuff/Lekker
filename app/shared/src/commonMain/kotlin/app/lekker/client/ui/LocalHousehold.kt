package app.lekker.client.ui

import androidx.compose.runtime.staticCompositionLocalOf
import app.lekker.auth.HouseholdSummary

/** The household that's open, for the pages inside the tabs. */
val LocalHousehold = staticCompositionLocalOf<HouseholdSummary> { error("Only pages inside the tabs have a household") }
