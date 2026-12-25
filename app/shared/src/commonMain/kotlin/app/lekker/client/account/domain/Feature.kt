package app.lekker.client.account.domain

import app.lekker.household.FeatureChanges
import app.lekker.household.HouseholdFeatures

/** A part of Lekker that a household can turn off. */
enum class Feature(val label: String, val details: String) {
    Plan("Plan", "The meal plan, Fill my week and Use soon"),
    Shopping("Shopping", "Shopping lists, shops and aisles"),
    Freezer("Freezer", "What's in the freezer, fridge and cupboard"),
}

fun Feature.isOn(features: HouseholdFeatures) = when (this) {
    Feature.Plan -> features.plan
    Feature.Shopping -> features.shopping
    Feature.Freezer -> features.freezer
}

/** Turns only this one on or off. */
fun Feature.change(on: Boolean) = when (this) {
    Feature.Plan -> FeatureChanges(plan = on)
    Feature.Shopping -> FeatureChanges(shopping = on)
    Feature.Freezer -> FeatureChanges(freezer = on)
}
