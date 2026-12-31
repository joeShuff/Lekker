package app.lekker.client.ui.theme

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import app.lekker.client.domain.ThemeChoice

/** Has the phone draw what's round the app, such as the clock at the top, to go with a [dark] or light app. */
@Composable
fun MatchSystemBars(choice: ThemeChoice, dark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    SideEffect {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        activity.enableEdgeToEdge(style, style)
    }
}
