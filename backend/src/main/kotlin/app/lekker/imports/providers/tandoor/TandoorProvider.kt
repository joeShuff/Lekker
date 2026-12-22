package app.lekker.imports.providers.tandoor

import app.lekker.imports.FieldOption
import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportProblem
import app.lekker.imports.ImportProvider
import app.lekker.imports.ImportSink
import app.lekker.imports.IngredientHint
import app.lekker.imports.PhotoData
import app.lekker.imports.RecipeDraft

/** What to do with recipes Lekker already has. Top-level, so the actions can share it whichever loads first. */
internal val existingRecipesField = ImportField.Radio(
    id = "existing",
    label = "Recipes Lekker already has",
    options = listOf(
        FieldOption("skip", "Leave them as they are"),
        FieldOption("update", "Replace them with Tandoor's version"),
    ),
    help = "Matched by name. Replacing keeps their photos but overwrites any changes made in Lekker.",
    default = "skip",
)

/** Tandoor Recipes (tandoor.dev), the recipe manager Lekker replaced. */
object TandoorProvider : ImportProvider {
    override val id = "tandoor"
    override val name = "Tandoor"
    override val description = "Bring your recipes and meal history across from Tandoor Recipes."
    override val icon = "chef-hat"
    override val actions = listOf<ImportAction>(FromExport, TandoorServer)

    object FromExport : ImportAction {
        override val id = "export"
        override val name = "From an export zip"
        override val description = "Upload the zip Tandoor gives you from Export. Recipes only: meal plans aren't in it."
        override val fields = listOf(
            ImportField.FileUpload(
                id = "file",
                label = "Export file",
                accept = listOf(".zip", ".json", "application/zip"),
                help = "In Tandoor, go to Export, choose Default as the format and export all recipes.",
            ),
            existingRecipesField,
        )

        override suspend fun run(input: ImportInput, out: ImportSink) {
            val file = input.file("file") ?: throw ImportProblem("Choose your Tandoor export file")
            val update = input.choice("existing") == "update"
            val unknownUnits = sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)
            var read = 0
            try {
                TandoorExport.readEntries(file) { i, total, entry ->
                    out.progress("Reading recipes", i, total)
                    val hints = mutableListOf<IngredientHint>()
                    val recipe = runCatching { TandoorExport.toInput(entry.json, unknownUnits, hints) }.getOrElse {
                        out.failed(ImportKind.RECIPES, entry.label, it.message ?: "Couldn't read it")
                        return@readEntries
                    }
                    // Tandoor names each recipe's zip after its id, which is what its API uses too.
                    val externalId = entry.label.substringAfterLast('/').removeSuffix(".zip").takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
                        ?: "name:${recipe.name.lowercase()}"
                    out.recipe(RecipeDraft(
                        externalId = externalId,
                        recipe = recipe,
                        photo = entry.image?.let { PhotoData(it, entry.imageType) },
                        updateExisting = update,
                        ingredientHints = hints,
                    ))
                    read++
                }
            } catch (e: java.util.zip.ZipException) {
                throw ImportProblem("Couldn't read that file: ${e.message}")
            }
            if (read == 0) out.warn("No recipes were found in that file.")
            if (unknownUnits.isNotEmpty()) {
                out.warn("These units weren't recognised, so they're kept in the ingredient notes: ${unknownUnits.joinToString(", ")}.")
            }
        }
    }
}
