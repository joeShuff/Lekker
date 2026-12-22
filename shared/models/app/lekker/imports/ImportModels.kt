package app.lekker.imports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The query key and event topic for import runs. */
const val IMPORTS = "imports"

@Serializable
enum class ImportKind {
    @SerialName("recipes") RECIPES,
    @SerialName("meals") MEALS,
}

@Serializable
data class ImportActionDto(
    val id: String,
    val name: String,
    val description: String,
    val fields: List<ImportField>,
    /** The form has a Connect step first: post the fields to `/connect` to get the rest. */
    val connect: Boolean = false,
)

@Serializable
data class ImportProviderDto(
    val id: String,
    val name: String,
    val description: String,
    val icon: String,
    val actions: List<ImportActionDto>,
)

@Serializable
enum class RunStatus {
    @SerialName("running") RUNNING,
    /** Read and checked, waiting for the user to choose what to import. */
    @SerialName("previewed") PREVIEWED,
    @SerialName("done") DONE,
    @SerialName("failed") FAILED,
}

@Serializable
data class RunProgress(val label: String, val done: Int, val total: Int? = null)

@Serializable
enum class Outcome {
    /** New in Lekker. */
    @SerialName("create") CREATE,
    /** An existing recipe overwritten with the source's version. */
    @SerialName("update") UPDATE,
    /** Lekker already had it (same name, link or day); now linked, left as it was. */
    @SerialName("link") LINK,
    /** Brought in by an earlier import. */
    @SerialName("skip") SKIP,
    @SerialName("fail") FAIL,
}

@Serializable
data class ReportItem(
    val name: String,
    val outcome: Outcome,
    val reason: String? = null,
    /** The recipe or meal in Lekker, once there is one. */
    val lekkerId: Long? = null,
    /** A meal's day, so the report can list them in order. */
    val date: String? = null,
    /** False while it's only a preview: [outcome] is what importing would do. */
    val applied: Boolean = false,
)

/** What happened, or would happen, to every recipe or every meal of a run. */
@Serializable
data class ReportSection(
    val kind: ImportKind,
    /** False while it's a preview: the items say what importing would do. */
    val applied: Boolean = false,
    val items: List<ReportItem>,
)

@Serializable
data class ImportReport(
    val sections: List<ReportSection> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
data class ImportRunDto(
    val id: Long,
    val provider: String,
    val providerName: String,
    val action: String,
    val actionName: String,
    val status: RunStatus,
    val preview: Boolean,
    val startedAt: String,
    val finishedAt: String? = null,
    val progress: RunProgress? = null,
    val report: ImportReport? = null,
    val error: String? = null,
)

@Serializable
data class ApplyRequest(val kinds: List<ImportKind> = ImportKind.entries)
