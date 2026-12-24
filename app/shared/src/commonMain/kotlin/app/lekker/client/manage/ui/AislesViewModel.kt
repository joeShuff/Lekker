package app.lekker.client.manage.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.ingredients.domain.AisleRepository
import app.lekker.client.ui.components.moved
import app.lekker.client.ui.watch
import app.lekker.ingredients.CategoryDto

class AislesViewModel(private val repository: AisleRepository) : ViewModel() {
    private val fetched = watch(repository.all())
    val aisles: List<CategoryDto> get() = fetched.value.orEmpty()
    val error: String? get() = fetched.error

    var editing by mutableStateOf<CategoryDto?>(null)
    var adding by mutableStateOf(false)

    fun move(from: Int, to: Int) = repository.reorder(aisles.map { it.id }.moved(from, to))
}

/** Adds an aisle, or changes this one. */
class AisleViewModel(private val aisle: CategoryDto?, private val repository: AisleRepository) : NamingViewModel(aisle?.name) {
    override suspend fun send(name: String) = repository.save(aisle?.id, name)

    override val deleteQuestion = aisle?.let { "Delete ${it.name}? What's in it will have no aisle." }

    override suspend fun sendDelete() {
        aisle?.let { repository.remove(it.id) }
    }
}
