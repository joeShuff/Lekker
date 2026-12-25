package app.lekker.client.imports.domain

import app.lekker.client.domain.Fetched
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto
import app.lekker.imports.RecipeChoiceRequest
import io.github.vinceglb.filekit.PlatformFile

/** Importing from elsewhere. A provider is somewhere to import from, and its actions are the ways to do it. */
interface ImportRepository {
    fun providers(): Fetched<List<ImportProviderDto>>

    fun runs(): Fetched<List<ImportRunDto>>

    fun run(id: Long): Fetched<ImportRunDto>

    /** Signs in to the provider with what's in the form so far. Answers the rest of its fields. */
    suspend fun connect(provider: String, action: String, values: Map<String, String>): List<ImportField>

    /** Starts an import, or a preview of one. */
    suspend fun start(provider: String, action: String, values: Map<String, String>, files: Map<String, PlatformFile>): ImportRunDto

    /** Says what should happen to one of the recipes in a preview. */
    suspend fun choose(runId: Long, choice: RecipeChoiceRequest)

    /** Imports these [kinds] of thing from a preview. */
    suspend fun apply(runId: Long, kinds: List<ImportKind>)
}
