package app.lekker.client.recipes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lekker.client.domain.formatMinutes
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_clock
import app.lekker.client.ui.components.Photo
import app.lekker.recipes.RecipeSummary

/** A recipe in a list, with anything worth [saying] about it underneath its name. */
@Composable
internal fun RecipeRow(recipe: RecipeSummary, onOpen: () -> Unit, saying: @Composable () -> Unit) {
    Surface(
        onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(recipe.coverPhotoId, Modifier.size(72.dp).clip(MaterialTheme.shapes.medium), thumbnail = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(recipe.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val time = formatMinutes(recipe.totalMinutes)
                if (time.isNotEmpty()) Fact(Res.drawable.ic_clock, time)
                saying()
            }
        }
    }
}

@Composable
internal fun Faint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
