package app.lekker.units

import app.lekker.core.AppConfig

val Units = UnitCatalogue(AppConfig::class.java.getResourceAsStream("/units.json")!!.bufferedReader().readText())
