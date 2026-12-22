package app.lekker.imports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An option of a dropdown or radio field. */
@Serializable
data class FieldOption(val value: String, val label: String)

/** Shows a field only while another field has a given value, e.g. a checkbox is "true". */
@Serializable
data class ShowWhen(val field: String, val equals: String)

@Serializable
enum class TextKind {
    @SerialName("plain") PLAIN,
    @SerialName("url") URL,
    /** Hidden while typed, and never stored, logged or put in a report. */
    @SerialName("password") PASSWORD,
}

/** A setting an action asks for. The Import page draws one control per field type. */
@Serializable
sealed class ImportField {
    abstract val id: String
    abstract val label: String
    abstract val help: String?
    abstract val required: Boolean
    abstract val showWhen: ShowWhen?

    @Serializable @SerialName("text")
    data class Text(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val kind: TextKind = TextKind.PLAIN,
        val placeholder: String? = null,
    ) : ImportField()

    @Serializable @SerialName("checkbox")
    data class Checkbox(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val showWhen: ShowWhen? = null,
        val default: Boolean = false,
    ) : ImportField() {
        override val required: Boolean get() = false
    }

    @Serializable @SerialName("dropdown")
    data class Dropdown(
        override val id: String,
        override val label: String,
        val options: List<FieldOption>,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: String? = null,
    ) : ImportField()

    @Serializable @SerialName("radio")
    data class Radio(
        override val id: String,
        override val label: String,
        val options: List<FieldOption>,
        override val help: String? = null,
        override val showWhen: ShowWhen? = null,
        val default: String = options.first().value,
    ) : ImportField() {
        override val required: Boolean get() = true
    }

    @Serializable @SerialName("file")
    data class FileUpload(
        override val id: String,
        override val label: String,
        /** File types the picker offers, e.g. ".zip" or "application/json". */
        val accept: List<String> = emptyList(),
        override val help: String? = null,
        override val required: Boolean = true,
        override val showWhen: ShowWhen? = null,
    ) : ImportField()

    @Serializable @SerialName("date")
    data class Date(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: String? = null,
    ) : ImportField()

    @Serializable @SerialName("number")
    data class Number(
        override val id: String,
        override val label: String,
        override val help: String? = null,
        override val required: Boolean = false,
        override val showWhen: ShowWhen? = null,
        val default: Int? = null,
        val min: Int? = null,
        val max: Int? = null,
    ) : ImportField()
}
