package app.lekker.client.account.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.auth.ApiTokenDto
import app.lekker.auth.NewApiToken
import app.lekker.client.account.domain.ApiKeyRepository
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch

private const val USUAL_NAME = "Claude"

class ApiKeysViewModel(private val repository: ApiKeyRepository, session: Session) : ViewModel() {
    /** Where assistants find Lekker. */
    val address = "${session.server}/api/mcp"

    private val fetched = watch(repository.all())
    val keys: List<ApiTokenDto> get() = fetched.value.orEmpty()
    val changing = action()
    val error: String? get() = changing.error ?: fetched.error

    val name = TextFieldState(USUAL_NAME)

    /** The key that was just made, until they've put it somewhere safe. */
    var created by mutableStateOf<NewApiToken?>(null)
        private set

    fun create() = changing.run { created = repository.create(name.string.trim()) }

    fun forgetCreated() {
        created = null
        name.setTextAndPlaceCursorAtEnd(USUAL_NAME)
    }

    /** The one we're asking about, to be sure. */
    var removing by mutableStateOf<ApiTokenDto?>(null)

    fun remove(key: ApiTokenDto) = changing.run { repository.remove(key.id) }
}

/** The setup command for Claude Code, with the key filled in. */
fun claudeCommand(address: String, key: String) =
    """claude mcp add --transport http lekker $address --header "Authorization: Bearer $key""""
