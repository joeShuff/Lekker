package app.lekker.client.domain

enum class ThemeChoice(val label: String) { System("Match phone"), Light("Light"), Dark("Dark") }

/** Whether Lekker is light or dark on this phone. Signing out leaves it alone. */
interface ThemeSetting {
    val choice: ThemeChoice

    fun choose(choice: ThemeChoice)
}
