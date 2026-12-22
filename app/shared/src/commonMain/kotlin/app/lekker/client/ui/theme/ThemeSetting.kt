package app.lekker.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set

enum class ThemeChoice(val label: String) { System("Match phone"), Light("Light"), Dark("Dark") }

/** Whether Lekker is light or dark on this phone. Signing out leaves it alone. */
class ThemeSetting(private val settings: Settings) {
    var choice by mutableStateOf(ThemeChoice.entries.find { it.name == settings.getStringOrNull(KEY) } ?: ThemeChoice.System)
        private set

    fun choose(choice: ThemeChoice) {
        this.choice = choice
        settings[KEY] = choice.name
    }

    private companion object {
        const val KEY = "theme"
    }
}

/** Has the phone draw what's round the app, such as the clock at the top, to go with a [dark] or light app. */
@Composable
expect fun MatchSystemBars(choice: ThemeChoice, dark: Boolean)
