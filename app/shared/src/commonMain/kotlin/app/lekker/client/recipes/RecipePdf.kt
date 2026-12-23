package app.lekker.client.recipes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.lekker.client.LocalLekker
import app.lekker.client.data.ApiException
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_download
import app.lekker.client.ui.components.Action
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.recipes.RecipeDetail
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.exceptions.FileKitException
import io.github.vinceglb.filekit.write
import kotlinx.io.IOException

/** Has the server make a PDF of the recipe for so many [servings], then asks where to keep it. [save] says how it went. */
@Composable
fun DownloadPdfButton(recipe: RecipeDetail, servings: Int, save: Action) {
    val api = LocalLekker.current.api
    val path = "/api/recipes/${recipe.id}/pdf?servings=$servings"
    var made by remember { mutableStateOf<ByteArray?>(null) }
    val saver = rememberFileSaverLauncher(FileKitDialogSettings.createDefault()) { file ->
        if (file != null) {
            save.run {
                // Android can close the app while you choose a place, and what was downloaded goes with it.
                val pdf = made ?: api.download(path)
                try {
                    file.write(pdf)
                } catch (_: FileKitException) {
                    throw ApiException("Couldn't save the PDF there")
                } catch (_: IOException) {
                    throw ApiException("Couldn't save the PDF there")
                }
            }
        }
    }
    SecondaryButton(
        "Download PDF",
        {
            save.run {
                made = api.download(path)
                saver.launch(fileName(recipe.name), defaultExtension = "pdf")
            }
        },
        busy = save.busy,
        icon = Res.drawable.ic_download,
    )
}

/** [name] without what phones and computers don't allow in the name of a file. */
internal fun fileName(name: String) = name.map { if (it in "/\\:*?\"<>|" || it.isISOControl()) ' ' else it }
    .joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ").trim('.', ' ').ifEmpty { "Recipe" }
