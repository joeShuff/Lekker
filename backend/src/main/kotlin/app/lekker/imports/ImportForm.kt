package app.lekker.imports

import app.lekker.core.badRequest
import java.io.File
import java.net.URI
import java.time.LocalDate

/** The fields a form shows for an action: its own, plus "Preview before importing" when it can preview. */
fun formFields(action: ImportAction, connected: List<ImportField> = emptyList()): List<ImportField> =
    if (!action.previewable) action.fields + connected
    else action.fields + connected + ImportField.Checkbox(
        id = PREVIEW_FIELD,
        label = "Preview before importing",
        help = "See what would be imported, then choose what to bring in.",
        default = true,
    )

/**
 * Checks what was posted against an action's fields and gives the action typed values.
 * Fields hidden by their [ShowWhen] aren't required. Unknown values are ignored.
 */
class CheckedInput(
    private val values: Map<String, Any?>,
    private val files: Map<String, File>,
    override val shoppingLists: List<FieldOption>,
) : ImportInput {
    override fun text(id: String) = values[id] as? String
    override fun bool(id: String) = values[id] as? Boolean ?: false
    override fun choice(id: String) = values[id] as? String
    override fun date(id: String) = values[id] as? LocalDate
    override fun number(id: String) = values[id] as? Int
    override fun file(id: String) = files[id]

    /** Values safe to keep with the run: no passwords, no files. */
    fun shown(fields: List<ImportField>): Map<String, String> = fields
        .filter { f -> f !is ImportField.FileUpload && !(f is ImportField.Text && f.kind == TextKind.PASSWORD) }
        .mapNotNull { f -> values[f.id]?.let { f.id to it.toString() } }
        .toMap()

    companion object {
        fun check(fields: List<ImportField>, raw: Map<String, String>, files: Map<String, File>, shoppingLists: List<FieldOption> = emptyList()): CheckedInput {
            val values = mutableMapOf<String, Any?>()
            fun rawValue(f: ImportField) = raw[f.id]?.trim()?.ifEmpty { null }
            // Checkboxes and choices first, so showWhen can look at them.
            fun shownNow(f: ImportField): Boolean {
                val s = f.showWhen ?: return true
                val other = fields.firstOrNull { it.id == s.field } ?: return true
                if (!shownNow(other)) return false
                val v = when (other) {
                    is ImportField.Checkbox -> (rawValue(other)?.let(::parseBool) ?: other.default).toString()
                    is ImportField.Radio -> rawValue(other) ?: other.default
                    is ImportField.Dropdown -> rawValue(other) ?: other.default
                    else -> rawValue(other)
                }
                return v == s.equals
            }
            for (f in fields) {
                if (!shownNow(f)) continue
                val v = rawValue(f)
                fun missing(): Nothing = badRequest("${f.label} is needed")
                values[f.id] = when (f) {
                    is ImportField.Text -> {
                        if (v == null && f.required) missing()
                        if (v != null && f.kind == TextKind.URL) {
                            val uri = runCatching { URI(v) }.getOrNull()
                            if (uri?.scheme !in setOf("http", "https") || uri?.host.isNullOrBlank()) badRequest("${f.label} must be an http or https link")
                        }
                        v
                    }
                    is ImportField.Checkbox -> v?.let(::parseBool) ?: f.default
                    is ImportField.Dropdown -> {
                        val chosen = v ?: f.default
                        if (chosen == null && f.required) missing()
                        if (chosen != null && f.options.none { it.value == chosen }) badRequest("Choose one of the options for ${f.label}")
                        chosen
                    }
                    is ImportField.Radio -> {
                        val chosen = v ?: f.default
                        if (f.options.none { it.value == chosen }) badRequest("Choose one of the options for ${f.label}")
                        chosen
                    }
                    is ImportField.Date -> {
                        val s = v ?: f.default
                        if (s == null && f.required) missing()
                        s?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: badRequest("${f.label} must be a date") }
                    }
                    is ImportField.Number -> {
                        val n = v?.let { it.toIntOrNull() ?: badRequest("${f.label} must be a whole number") } ?: f.default
                        if (n == null && f.required) missing()
                        if (n != null && (f.min != null && n < f.min || f.max != null && n > f.max)) {
                            badRequest("${f.label} must be between ${f.min ?: "any"} and ${f.max ?: "any"}")
                        }
                        n
                    }
                    is ImportField.FileUpload -> {
                        if (files[f.id] == null && f.required) badRequest("Choose a file for ${f.label}")
                        null
                    }
                }
            }
            val shownFiles = files.filterKeys { id -> fields.any { it.id == id && it is ImportField.FileUpload && shownNow(it) } }
            return CheckedInput(values, shownFiles, shoppingLists)
        }

        private fun parseBool(s: String) = s.lowercase() in setOf("true", "on", "1", "yes")
    }
}
