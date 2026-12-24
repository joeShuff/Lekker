package app.lekker.client.imports

import app.lekker.client.data.Cache
import app.lekker.client.data.Cached
import app.lekker.client.data.LekkerApi
import app.lekker.client.data.LiveUpdates
import app.lekker.imports.ApplyRequest
import app.lekker.imports.ImportField
import app.lekker.imports.ImportKind
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto
import app.lekker.imports.RecipeChoiceRequest
import io.github.vinceglb.filekit.PlatformFile

private const val TOPIC = "imports"

/** The importing part of the server's API. A provider is somewhere to import from, and its actions are the ways to do it. */
class ImportRepository(private val cache: Cache, private val api: LekkerApi, private val live: LiveUpdates) {
    fun providers(): Cached<List<ImportProviderDto>> = cache.of("/api/import/providers", TOPIC)

    fun runs(): Cached<List<ImportRunDto>> = cache.of("/api/import/runs", TOPIC)

    fun run(id: Long): Cached<ImportRunDto> = cache.of("/api/import/runs/$id", TOPIC)

    /** Signs in to the provider with what's in the form so far. Answers the rest of its fields. */
    suspend fun connect(provider: String, action: String, values: Map<String, String>): List<ImportField> =
        api.postForm("/api/import/$provider/$action/connect", values)

    /** Starts an import, or a preview of one. */
    suspend fun start(provider: String, action: String, values: Map<String, String>, files: Map<String, PlatformFile>): ImportRunDto {
        val run = api.postForm<ImportRunDto>("/api/import/$provider/$action", values, files)
        live.changed(TOPIC)
        return run
    }

    /** Says what should happen to one of the recipes in a preview. */
    suspend fun choose(runId: Long, choice: RecipeChoiceRequest) {
        api.put<ImportRunDto, RecipeChoiceRequest>("/api/import/runs/$runId/choices", choice)
        run(runId).refresh()
    }

    /** Imports these [kinds] of thing from a preview. */
    suspend fun apply(runId: Long, kinds: List<ImportKind>) {
        api.post<ImportRunDto, ApplyRequest>("/api/import/runs/$runId/apply", ApplyRequest(kinds))
        live.changed(TOPIC)
    }
}
