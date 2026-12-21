package app.lekker.imports

import io.github.classgraph.ClassGraph
import org.slf4j.LoggerFactory

/** Where import plugins live. Every [ImportProvider] in this package (or below it) is picked up. */
const val PROVIDERS_PACKAGE = "app.lekker.imports.providers"

/** The import plugins found on the classpath, checked so a broken one stops startup rather than vanishing. */
class ImportRegistry(val providers: List<ImportProvider>) {
    init {
        val ids = providers.map { it.id }
        ids.groupBy { it }.filterValues { it.size > 1 }.keys.firstOrNull()?.let { error("Two import providers have the id '$it'") }
        providers.forEach(::check)
    }

    fun provider(id: String): ImportProvider? = providers.firstOrNull { it.id == id }

    fun action(providerId: String, actionId: String): Pair<ImportProvider, ImportAction>? {
        val p = provider(providerId) ?: return null
        return p.actions.firstOrNull { it.id == actionId }?.let { p to it }
    }

    private fun check(p: ImportProvider) {
        require(p.id.matches(ID)) { "Import provider id '${p.id}' must be lower-case letters, digits and dashes" }
        require(p.actions.isNotEmpty()) { "Import provider '${p.id}' has no actions" }
        p.actions.groupBy { it.id }.filterValues { it.size > 1 }.keys.firstOrNull()
            ?.let { error("Import provider '${p.id}' has two actions with the id '$it'") }
        for (a in p.actions) {
            val where = "${p.id}/${a.id}"
            require(a.id.matches(ID)) { "Import action id '$where' must be lower-case letters, digits and dashes" }
            a.fields.groupBy { it.id }.filterValues { it.size > 1 }.keys.firstOrNull()
                ?.let { error("Import action '$where' has two fields with the id '$it'") }
            for (f in a.fields) {
                require(f.id != PREVIEW_FIELD) { "Import action '$where' can't use the field id '$PREVIEW_FIELD'" }
                f.showWhen?.let { s -> require(a.fields.any { it.id == s.field && it !== f }) { "Field '${f.id}' of '$where' depends on unknown field '${s.field}'" } }
                when (f) {
                    is ImportField.Dropdown -> {
                        require(f.options.isNotEmpty()) { "Dropdown '${f.id}' of '$where' has no options" }
                        require(f.default == null || f.options.any { it.value == f.default }) { "Dropdown '${f.id}' of '$where' defaults to a value it doesn't offer" }
                    }
                    is ImportField.Radio -> require(f.options.any { it.value == f.default }) { "Radio '${f.id}' of '$where' defaults to a value it doesn't offer" }
                    is ImportField.Number -> require(f.min == null || f.max == null || f.min <= f.max) { "Number '${f.id}' of '$where' has min above max" }
                    else -> {}
                }
            }
        }
    }

    companion object {
        private val ID = Regex("[a-z0-9][a-z0-9-]*")
        private val log = LoggerFactory.getLogger(ImportRegistry::class.java)

        /** The plugins in [PROVIDERS_PACKAGE], scanned once. */
        val default: ImportRegistry by lazy { scan() }

        /** Scans [packageName] for classes implementing [ImportProvider]: Kotlin objects, or classes with a no-argument constructor. */
        fun scan(packageName: String = PROVIDERS_PACKAGE): ImportRegistry {
            val found = ClassGraph().enableClassInfo().acceptPackages(packageName).scan().use { scan ->
                scan.getClassesImplementing(ImportProvider::class.java)
                    .filter { !it.isAbstract && !it.isInterface && !it.isAnonymousInnerClass }
                    .loadClasses()
            }
            val providers = found.map { cls ->
                val instance = runCatching { cls.getField("INSTANCE").get(null) }.getOrNull()
                    ?: cls.getDeclaredConstructor().newInstance()
                instance as ImportProvider
            }.sortedBy { it.name.lowercase() }
            log.info("Import providers: {}", providers.joinToString { it.id }.ifEmpty { "none" })
            return ImportRegistry(providers)
        }
    }
}

/** The field every previewable action gets, added by the engine. */
const val PREVIEW_FIELD = "preview"
