package app.lekker.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.lekker.client.App
import app.lekker.client.openRecipe
import app.lekker.client.timers.data.tappedTimer
import app.lekker.client.ui.theme.MatchSystemBars

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not when the phone was only turned round.
        if (savedInstanceState == null) openTimer(intent)
        setContent { App { theme, dark -> MatchSystemBars(theme, dark) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openTimer(intent)
    }

    private fun openTimer(intent: Intent) {
        intent.tappedTimer()?.let { (recipe, step) -> openRecipe(recipe, step) }
    }
}
