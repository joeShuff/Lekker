package app.lekker.client.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lekker.client.domain.ThemeChoice
import app.lekker.client.domain.ThemeSetting
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set

/** Kept in the phone's settings. */
class ThemeSettingImpl(private val settings: Settings) : ThemeSetting {
    override var choice by mutableStateOf(ThemeChoice.entries.find { it.name == settings.getStringOrNull(KEY) } ?: ThemeChoice.System)
        private set

    override fun choose(choice: ThemeChoice) {
        this.choice = choice
        settings[KEY] = choice.name
    }

    private companion object {
        const val KEY = "theme"
    }
}
