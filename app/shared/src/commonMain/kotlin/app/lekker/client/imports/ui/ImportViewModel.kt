package app.lekker.client.imports.ui

import androidx.lifecycle.ViewModel
import app.lekker.client.imports.domain.ImportRepository
import app.lekker.client.ui.watch
import app.lekker.imports.ImportProviderDto
import app.lekker.imports.ImportRunDto

class ImportViewModel(repository: ImportRepository) : ViewModel() {
    private val fetchedProviders = watch(repository.providers())
    private val fetchedRuns = watch(repository.runs())

    /** Null while they load. */
    val providers: List<ImportProviderDto>? get() = fetchedProviders.value
    val error: String? get() = fetchedProviders.error
    val recent: List<ImportRunDto> get() = fetchedRuns.value.orEmpty()
}
