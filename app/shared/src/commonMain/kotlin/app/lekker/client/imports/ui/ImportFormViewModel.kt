package app.lekker.client.imports.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.imports.domain.ImportRepository
import app.lekker.client.imports.domain.WebsiteImport
import app.lekker.client.ui.action
import app.lekker.client.ui.watch
import app.lekker.imports.ImportActionDto
import app.lekker.imports.ImportField
import io.github.vinceglb.filekit.PlatformFile

/** Added by the server to every import that can be previewed. It goes last, after any fields that come from connecting. */
private const val PREVIEW = "preview"

/** What's filled in isn't saved when the phone puts the app away: it may hold a password, and that would write it to disk. */
class ImportFormViewModel(
    private val provider: String,
    private val action: String,
    link: String,
    private val repository: ImportRepository,
) : ViewModel() {
    private val fetched = watch(repository.providers())
    val loading: Boolean get() = fetched.value == null
    val error: String? get() = fetched.error

    /** Null while it loads, or when the server can't do it. */
    val form: ImportActionDto? get() = fetched.value?.find { it.id == provider }?.actions?.find { it.id == action }

    /** What has been changed. The other fields still say what they did to begin with. */
    private var changes by mutableStateOf(if (link.isEmpty()) emptyMap() else mapOf(WebsiteImport.LINK to link))
    private var files by mutableStateOf(emptyMap<String, PlatformFile>())

    /** Fields that only exist once connected, such as Tandoor's meal types. */
    private var extra by mutableStateOf<List<ImportField>?>(null)

    /** Whether it has connected and there's more to fill in. */
    val connected: Boolean get() = !extra.isNullOrEmpty()

    /** Whether the next step is to connect. */
    val connecting: Boolean get() = form?.connect == true && extra == null
    private val base: List<ImportField> get() = form?.fields.orEmpty().filter { it.id != PREVIEW }
    private val all: List<ImportField>
        get() = if (connecting) base else base + extra.orEmpty() + form?.fields.orEmpty().filter { it.id == PREVIEW }
    val shown: List<ImportField> get() = all.shownFor(all.associate { it.id to value(it) })
    val previewing: Boolean get() = all.any { it.id == PREVIEW && value(it) == "true" }

    fun value(field: ImportField): String = changes[field.id] ?: field.initial()

    fun file(field: ImportField): PlatformFile? = files[field.id]

    fun change(field: ImportField, value: String) {
        changes = changes + (field.id to value)
        sending.clearError()
        // It has to connect again once what it connected with has changed.
        if (field is ImportField.Text && field in base) extra = null
    }

    fun choose(field: ImportField, file: PlatformFile) {
        files = files + (field.id to file)
        sending.clearError()
    }

    val sending = action()

    /** The import, once it has started. */
    var startedRun by mutableStateOf<Long?>(null)
        private set

    fun send() {
        val fields = shown
        val filled = fields.filter { value(it).isNotEmpty() }.associate { it.id to value(it) }
        sending.run {
            if (connecting) {
                extra = repository.connect(provider, action, filled)
            } else {
                startedRun = repository.start(provider, action, filled, files.filterKeys { id -> fields.any { it.id == id } }).id
            }
        }
    }
}
