package app.lekker.imports

import app.lekker.auth.Ctx
import app.lekker.core.ApiError
import app.lekker.core.AppConfig
import app.lekker.core.EventBus
import app.lekker.core.badRequest
import app.lekker.core.conflict
import app.lekker.core.db
import app.lekker.core.notFound
import app.lekker.history.HouseholdEventDetails
import app.lekker.history.HouseholdEventKind
import app.lekker.history.recordHousehold
import app.lekker.household.isMember
import app.lekker.ingredients.CATEGORIES
import app.lekker.ingredients.INGREDIENTS
import app.lekker.photos.PhotoService
import app.lekker.plan.PLAN
import app.lekker.recipes.RECIPES
import app.lekker.shopping.SHOPPING
import app.lekker.shopping.ShoppingItemInput
import app.lekker.shopping.addItem
import app.lekker.shopping.listSummaries
import app.lekker.shopping.recordPastPurchase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

private const val ALREADY_BOUGHT = "Lekker already has it as bought that day"

/**
 * Runs import plugins. A run reads its source into an [ImportStore] in the background, works out
 * what importing each thing would do, and then either stops there as a preview or
 * saves everything. A preview is applied later, all of it or one kind at a time.
 */
class ImportService(
    config: AppConfig,
    private val events: EventBus,
    private val photos: PhotoService,
    val registry: ImportRegistry = ImportRegistry.default,
) {
    private val root = File(config.dataDir, "imports").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** The run each household has going: one at a time. */
    private val busy = ConcurrentHashMap<Long, Long>()
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val log = LoggerFactory.getLogger(ImportService::class.java)

    fun providers(): List<ImportProviderDto> = registry.providers.map { p ->
        ImportProviderDto(p.id, p.name, p.description, p.icon, p.actions.map { a -> ImportActionDto(a.id, a.name, a.description, formFields(a), a.connects) }, p.shoppingOnly)
    }

    suspend fun runs(ctx: Ctx): List<ImportRunDto> {
        db { failAbandonedRuns(busy.values.toSet()) }
        return db { runs(ctx.householdId, 20) }.map(::toDto)
    }

    suspend fun run(ctx: Ctx, id: Long): ImportRunDto {
        db { failAbandonedRuns(busy.values.toSet()) }
        return db { runs(ctx.householdId, 1, id) }.firstOrNull()?.let(::toDto) ?: notFound("Import not found")
    }

    /**
     * Starts [actionId] of [providerId] with the posted [values] and [files]. The run carries on
     * after this returns; its progress arrives on the [IMPORTS] topic. Takes over the [files].
     */
    suspend fun start(ctx: Ctx, providerId: String, actionId: String, values: Map<String, String>, files: Map<String, File>): ImportRunDto {
        val (provider, action) = registry.action(providerId, actionId) ?: notFound("Unknown import")
        val fields = formFields(action, connectFields(ctx, action, values))
        val checked = CheckedInput.check(fields, values, files)
        val preview = action.previewable && checked.bool(PREVIEW_FIELD)
        claim(ctx.householdId)
        val runId = try {
            db { createRun(ctx.householdId, ctx.userId, provider.id, action.id, preview, checked.shown(action.fields)) }
        } catch (e: Exception) {
            busy.remove(ctx.householdId)
            throw e
        }
        busy[ctx.householdId] = runId
        val store: ImportStore
        val input: ImportInput
        try {
            withContext(Dispatchers.IO) { ImportStore.sweep(root) }
            // A new run starts empty, even if a folder with its number was left behind.
            store = withContext(Dispatchers.IO) { ImportStore(File(root, runId.toString()).apply { deleteRecursively() }) }
            // Take the uploads into the run's folder: the request that brought them ends before the run does.
            // Only the files the form asks for, under names of our own: the ones sent could lead anywhere on the disk.
            val wanted = fields.filterIsInstance<ImportField.FileUpload>().map { it.id }
            val owned = withContext(Dispatchers.IO) {
                store.uploads.mkdirs()
                wanted.filter { it in files }.withIndex().associate { (i, id) ->
                    id to File(store.uploads, "upload-$i").also { files.getValue(id).copyTo(it, overwrite = true) }
                }
            }
            input = CheckedInput.check(fields, values, owned)
        } catch (e: Exception) {
            busy.remove(ctx.householdId)
            db { setRunStatus(runId, RunStatus.FAILED, error = WENT_WRONG) }
            throw e
        }
        launch(ctx.householdId, runId) {
            collect(runId, ctx.householdId, action, input, store)
            if (preview) {
                val report = withProgress(runId, ctx.householdId, "Checking what's new") { evaluate(ctx.householdId, provider.id, store) }
                db { setRunStatus(runId, RunStatus.PREVIEWED, report) }
            } else {
                apply(ctx, runId, provider.id, store, ImportKind.entries.toSet(), ImportReport(warnings = store.warnings()))
            }
        }
        events.publish(ctx.householdId, IMPORTS, runId)
        return run(ctx, runId)
    }

    /**
     * For an action with a Connect step: checks the source can be reached with [values] and
     * returns the fields that depend on it.
     */
    suspend fun connect(ctx: Ctx, providerId: String, actionId: String, values: Map<String, String>): List<ImportField> {
        val (_, action) = registry.action(providerId, actionId) ?: notFound("Unknown import")
        if (!action.connects) badRequest("That import has nothing to connect to")
        return connectFields(ctx, action, values)
    }

    private suspend fun connectFields(ctx: Ctx, action: ImportAction, values: Map<String, String>): List<ImportField> {
        if (!action.connects) return emptyList()
        val input = CheckedInput.check(action.fields, values, emptyMap(), shoppingLists(ctx))
        return try {
            withContext(Dispatchers.IO) { action.connect(input) }
        } catch (e: ImportProblem) {
            badRequest(e.message ?: "Couldn't connect")
        }
    }

    private suspend fun shoppingLists(ctx: Ctx) = db { listSummaries(ctx.householdId) }.map { FieldOption(it.id.toString(), it.name) }

    /** Imports the [kinds] a preview found. */
    suspend fun apply(ctx: Ctx, runId: Long, kinds: List<ImportKind>): ImportRunDto {
        val row = db { runRow(ctx.householdId, runId) } ?: notFound("Import not found")
        if (row.status != RunStatus.PREVIEWED) badRequest("That import isn't waiting to be applied")
        if (kinds.isEmpty()) badRequest("Choose what to import")
        val store = ImportStore(File(root, runId.toString()))
        if (!store.exists()) badRequest("That preview has expired. Run the import again.")
        claim(ctx.householdId)
        busy[ctx.householdId] = runId
        db { setRunStatus(runId, RunStatus.RUNNING, row.report) }
        launch(ctx.householdId, runId) { apply(ctx, runId, row.provider, store, kinds.toSet(), row.report ?: ImportReport()) }
        events.publish(ctx.householdId, IMPORTS, runId)
        return run(ctx, runId)
    }

    private companion object {
        /** For anything unexpected. The details are in the log: they can hold paths and addresses. */
        const val WENT_WRONG = "Something went wrong"
    }

    /** Waits for every run in progress. For tests. */
    suspend fun awaitIdle() = jobs.values.toList().joinAll()

    private fun claim(householdId: Long) {
        if (busy.putIfAbsent(householdId, -1) != null) conflict("An import is already running. Wait for it to finish first.")
    }

    private fun launch(householdId: Long, runId: Long, work: suspend () -> Unit) {
        val job = scope.launch {
            try {
                work()
            } catch (e: Exception) {
                val message = when (e) {
                    is ImportProblem, is ApiError -> e.message
                    else -> {
                        log.warn("Import run $runId failed", e)
                        WENT_WRONG
                    }
                }
                runCatching { db { setRunStatus(runId, RunStatus.FAILED, error = message) } }
            } finally {
                busy.remove(householdId)
                jobs.remove(runId)
                events.publish(householdId, IMPORTS, runId)
            }
        }
        jobs[runId] = job
    }

    /** Runs the plugin, keeping everything it sends in [store]. */
    private suspend fun collect(runId: Long, householdId: Long, action: ImportAction, input: ImportInput, store: ImportStore) {
        val latest = AtomicReference(RunProgress("Starting", 0))
        val sink = object : ImportSink {
            override fun recipe(draft: RecipeDraft) = store.add(draft)
            override fun meal(draft: MealDraft) = store.add(draft)
            override fun item(draft: ItemDraft) = store.add(draft)
            override fun purchase(draft: PurchaseDraft) = store.add(draft)
            override fun progress(label: String, done: Int, total: Int?) = latest.set(RunProgress(label, done, total))
            override fun warn(message: String) = store.warn(message)
            override fun failed(kind: ImportKind, name: String, error: String) = store.fail(StoredFailure(kind, name, error))
        }
        try {
            reportProgress(runId, householdId, latest) { action.run(input, sink) }
        } finally {
            withContext(Dispatchers.IO) { store.uploads.deleteRecursively() }
        }
    }

    /** Writes the latest progress to the run every half second while [work] runs. */
    private suspend fun <T> reportProgress(runId: Long, householdId: Long, latest: AtomicReference<RunProgress>, work: suspend () -> T): T {
        var shown: RunProgress? = null
        val ticker = scope.launch {
            while (isActive) {
                val now = latest.get()
                if (now != shown) {
                    db { setRunProgress(runId, now) }
                    events.publish(householdId, IMPORTS, runId)
                    shown = now
                }
                delay(500)
            }
        }
        try {
            return work()
        } finally {
            ticker.cancel()
        }
    }

    private suspend fun <T> withProgress(runId: Long, householdId: Long, label: String, work: suspend () -> T): T {
        db { setRunProgress(runId, RunProgress(label, 0)) }
        events.publish(householdId, IMPORTS, runId)
        return work()
    }

    /**
     * What importing everything in [store] would do, with the user's choices so far. Sections of
     * [previous] that are already imported stay as they were.
     */
    private suspend fun evaluate(householdId: Long, provider: String, store: ImportStore, previous: ImportReport? = null): ImportReport {
        val recipes = store.recipes()
        val meals = store.meals()
        val failures = store.failures()
        val choices = store.choices()
        val incoming = recipes.associateBy { it.externalId }
        val items = store.items()
        val purchases = store.purchases()
        val found = db {
            val lekker = recipeRefs(householdId)
            val recipeItems = recipes.filter { !it.forMealsOnly }.map { r ->
                val choice = choices[r.externalId]
                val match = matchRecipe(householdId, provider, r, choice)
                ReportItem(
                    r.recipe.name, match.outcome, match.reason, match.lekkerId,
                    sourceRecipe = r.externalId,
                    suggestion = if (match.outcome == Outcome.CREATE) closeName(r.recipe.name, lekker) else null,
                    chosen = choice != null,
                )
            }
            val mealItems = meals.map { m ->
                val source = m.recipeExternalId?.takeIf { it in incoming }
                val choice = source?.let { choices[it] }
                val recipeId = mealRecipe(householdId, provider, m, choice)
                val match = matchMeal(householdId, provider, m, recipeId)
                val reason = match.reason ?: when {
                    choice?.kind == ChoiceKind.OMIT -> "Its recipe is left out, so it's saved with just its title"
                    choice?.kind == ChoiceKind.LINK && recipeId != null -> "For \"${recipeRef(householdId, recipeId)?.name}\""
                    recipeId != null -> null
                    source != null -> "Its recipe is imported with it"
                    m.recipeName != null -> "Lekker has no recipe called \"${m.recipeName}\", so it's saved with just its title"
                    else -> null
                }
                ReportItem(m.title, match.outcome, reason, match.lekkerId, m.date, sourceRecipe = source, chosen = choice != null)
            }
            val lists = listSummaries(householdId).associate { it.id to it.name }
            val toBuy = items.map { i ->
                val match = matchItem(householdId, i, lists)
                ReportItem(i.name, match.outcome, match.reason, match.lekkerId)
            }
            val bought = boughtDays(householdId, purchases)
            val history = purchases.map { p ->
                if (bought.add(p.name, OffsetDateTime.parse(p.at))) ReportItem(p.name, Outcome.CREATE, date = day(p))
                else ReportItem(p.name, Outcome.LINK, ALREADY_BOUGHT, date = day(p))
            }
            mapOf(ImportKind.RECIPES to recipeItems, ImportKind.MEALS to mealItems, ImportKind.ITEMS to toBuy, ImportKind.PURCHASES to history)
        }
        val kept = previous?.sections.orEmpty().filter { it.applied }.associateBy { it.kind }
        return ImportReport(
            sections = sections(found.mapValues { (kind, items) -> kept[kind]?.items ?: (items + failedItems(failures, kind)) }),
            warnings = previous?.warnings ?: store.warnings(),
        )
    }

    /**
     * Sets what happens to one source recipe of a preview: leave it out, point it (and its meals)
     * at a Lekker recipe, or back to what the import works out. Returns the preview as it now is.
     */
    suspend fun choose(ctx: Ctx, runId: Long, request: RecipeChoiceRequest): ImportRunDto {
        val row = db { runRow(ctx.householdId, runId) } ?: notFound("Import not found")
        if (row.status != RunStatus.PREVIEWED) badRequest("That import isn't waiting to be applied")
        val store = ImportStore(File(root, runId.toString()))
        if (!store.exists()) badRequest("That preview has expired. Run the import again.")
        if (store.recipes().none { it.externalId == request.sourceRecipe }) notFound("That recipe isn't in this import")
        if (request.kind == ChoiceKind.LINK) {
            val id = request.recipeId ?: badRequest("Choose a recipe")
            db { recipeRef(ctx.householdId, id) } ?: notFound("Recipe not found")
        }
        store.choose(request.sourceRecipe, RecipeChoice(request.kind, request.recipeId.takeIf { request.kind == ChoiceKind.LINK }))
        val report = evaluate(ctx.householdId, row.provider, store, row.report)
        db { setRunStatus(runId, RunStatus.PREVIEWED, report) }
        events.publish(ctx.householdId, IMPORTS, runId)
        return run(ctx, runId)
    }

    /**
     * Saves the [kinds] from [store]. Meals whose recipe came in the same run bring that recipe
     * with them, so a meal never points at nothing. [previous] is the preview being applied.
     */
    private suspend fun apply(ctx: Ctx, runId: Long, provider: String, store: ImportStore, kinds: Set<ImportKind>, previous: ImportReport) {
        val householdId = ctx.householdId
        // Reading the source can take a long time, and they may have been taken out of the household since.
        if (!db { isMember(householdId, ctx.userId) }) throw ImportProblem("You're not in that household any more")
        val latest = AtomicReference(RunProgress("Importing", 0))
        val recipes = store.recipes()
        val meals = store.meals()
        val failures = store.failures()
        val byExternalId = recipes.associateBy { it.externalId }
        val choices = store.choices()
        val recipeResults = linkedMapOf<String, ReportItem>()
        val recipeIds = mutableMapOf<String, Long>()

        suspend fun importRecipe(r: StoredRecipe) {
            if (r.externalId in recipeResults) return
            val choice = choices[r.externalId]
            if (choice?.kind == ChoiceKind.OMIT) {
                recipeResults[r.externalId] = ReportItem(r.recipe.name, Outcome.OMIT, "Left out", applied = true, sourceRecipe = r.externalId, chosen = true)
                return
            }
            recipeResults[r.externalId] = try {
                val match = db { matchRecipe(householdId, provider, r, choice) }
                val wantsPhoto = match.outcome == Outcome.CREATE ||
                    match.outcome == Outcome.UPDATE && !db { recipeHasPhotos(match.lekkerId!!) }
                val photoId = if (wantsPhoto) store.photo(r)?.let { bytes ->
                    runCatching { photos.save(householdId, ctx.userId, bytes, r.photoType) }.getOrNull()
                } else null
                val id = db { saveImportedRecipe(householdId, ctx.userId, provider, r, match, photoId) }
                recipeIds[r.externalId] = id
                ReportItem(r.recipe.name, match.outcome, match.reason, id, applied = true, sourceRecipe = r.externalId, chosen = choice != null)
            } catch (e: Exception) {
                ReportItem(r.recipe.name, Outcome.FAIL, failureReason(e), applied = true)
            }
        }

        reportProgress(runId, householdId, latest) {
            if (ImportKind.RECIPES in kinds) {
                val own = recipes.filter { !it.forMealsOnly }
                own.forEachIndexed { i, r ->
                    latest.set(RunProgress("Importing recipes", i, own.size))
                    importRecipe(r)
                }
            }
            val mealItems = mutableListOf<ReportItem>()
            if (ImportKind.MEALS in kinds) {
                meals.forEachIndexed { i, m ->
                    latest.set(RunProgress("Importing meals", i, meals.size))
                    mealItems += try {
                        val choice = m.recipeExternalId?.let { choices[it] }
                        var recipeId = db { mealRecipe(householdId, provider, m, choice) }
                        if (recipeId == null && choice?.kind != ChoiceKind.OMIT) {
                            byExternalId[m.recipeExternalId]?.let { importRecipe(it); recipeId = recipeIds[it.externalId] }
                        }
                        val match = db { matchMeal(householdId, provider, m, recipeId) }
                        val id = db { saveImportedMeal(householdId, ctx.userId, provider, m, match, recipeId) }
                        val reason = match.reason ?: when {
                            choice?.kind == ChoiceKind.OMIT -> "Its recipe is left out, so it's saved with just its title"
                            recipeId == null && m.recipeName != null -> "Lekker has no recipe called \"${m.recipeName}\", so it's saved with just its title"
                            else -> null
                        }
                        ReportItem(m.title, match.outcome, reason, id, m.date, applied = true)
                    } catch (e: Exception) {
                        ReportItem(m.title, Outcome.FAIL, failureReason(e), date = m.date, applied = true)
                    }
                }
            }

            suspend fun <T> importEach(kind: ImportKind, label: String, drafts: List<T>, save: suspend (T) -> ReportItem, failed: (T, String?) -> ReportItem): List<ReportItem>? {
                if (kind !in kinds) return null
                return drafts.mapIndexed { i, d ->
                    latest.set(RunProgress(label, i, drafts.size))
                    try { save(d) } catch (e: Exception) { failed(d, failureReason(e)) }
                } + failedItems(failures, kind, applied = true)
            }
            val lists = db { listSummaries(householdId) }.associate { it.id to it.name }
            // Their history says where they came from.
            val source = ctx.copy(via = registry.provider(provider)?.name)
            val itemItems = importEach(ImportKind.ITEMS, "Importing shopping lists", store.items(), { d ->
                db {
                    val match = matchItem(householdId, d, lists)
                    val id = match.lekkerId ?: addItem(source, d.listId, ShoppingItemInput(
                        name = d.name, amount = d.amount, unit = d.unit, note = d.note, priority = if (d.urgent) "urgent" else null,
                    ))
                    ReportItem(d.name, match.outcome, match.reason, id, applied = true)
                }
            }, { d, why -> ReportItem(d.name, Outcome.FAIL, why, applied = true) })
            val purchases = store.purchases()
            val (bought, members) = db { boughtDays(householdId, purchases) to memberRefs(householdId) }
            val purchaseItems = importEach(ImportKind.PURCHASES, "Importing shopping history", purchases, { d ->
                db {
                    val at = OffsetDateTime.parse(d.at)
                    if (!bought.add(d.name, at)) return@db ReportItem(d.name, Outcome.LINK, ALREADY_BOUGHT, date = day(d), applied = true)
                    val by = members.firstOrNull { it.email.equals(d.byEmail, ignoreCase = true) }
                        ?: members.singleOrNull { it.name.equals(d.byName, ignoreCase = true) }
                    ReportItem(d.name, Outcome.CREATE, null, recordPastPurchase(householdId, d.name, d.amount, d.unit, d.note, by?.id, at), day(d), applied = true)
                }
            }, { d, why -> ReportItem(d.name, Outcome.FAIL, why, date = day(d), applied = true) })

            // Merge with the preview: what wasn't applied stays as it was.
            val before = previous.sections.associateBy { it.kind }
            val recipeSection = when {
                ImportKind.RECIPES in kinds -> recipeResults.values.toList() + failedItems(failures, ImportKind.RECIPES, applied = true)
                recipeResults.isEmpty() -> before[ImportKind.RECIPES]?.items.orEmpty()
                else -> {
                    // Some recipes came in with their meals: show those as done.
                    val done = recipeResults.values.associateBy { it.name }
                    val shown = before[ImportKind.RECIPES]?.items.orEmpty()
                    shown.map { done[it.name] ?: it } + recipeResults.values.filter { r -> shown.none { it.name == r.name } }
                }
            }
            val mealSection = if (ImportKind.MEALS in kinds) mealItems + failedItems(failures, ImportKind.MEALS, applied = true)
            else before[ImportKind.MEALS]?.items.orEmpty()
            val report = ImportReport(sections(mapOf(
                ImportKind.RECIPES to recipeSection,
                ImportKind.MEALS to mealSection,
                ImportKind.ITEMS to (itemItems ?: before[ImportKind.ITEMS]?.items.orEmpty()),
                ImportKind.PURCHASES to (purchaseItems ?: before[ImportKind.PURCHASES]?.items.orEmpty()),
            )), previous.warnings.ifEmpty { store.warnings() })
            val finished = report.sections.all { it.applied || it.items.none { i -> i.outcome != Outcome.FAIL } }
            val saved = mapOf("recipes" to recipeResults.values, "meals" to mealItems, "items" to itemItems.orEmpty(), "purchases" to purchaseItems.orEmpty())
                .mapValues { (_, items) -> items.count { it.outcome == Outcome.CREATE || it.outcome == Outcome.UPDATE } }.filterValues { it > 0 }
            db {
                // One line for the lot, as an import can bring in hundreds.
                if (saved.isNotEmpty()) recordHousehold(ctx, HouseholdEventKind.IMPORTED, source.via ?: provider, HouseholdEventDetails(imported = saved))
                setRunStatus(runId, if (finished) RunStatus.DONE else RunStatus.PREVIEWED, report)
            }
            if (finished) withContext(Dispatchers.IO) { store.delete() }
        }
        events.publish(householdId, RECIPES)
        events.publish(householdId, INGREDIENTS)
        events.publish(householdId, CATEGORIES)
        events.publish(householdId, PLAN)
        events.publish(householdId, SHOPPING)
    }

    /** A section for each kind that has anything, dated ones newest first. */
    private fun sections(items: Map<ImportKind, List<ReportItem>>) = items.filterValues { it.isNotEmpty() }
        .map { (kind, found) -> ReportSection(kind, found.all { it.applied }, found.sortedByDescending { it.date }) }

    /** The day something was bought, at home. */
    private fun day(p: PurchaseDraft) = OffsetDateTime.parse(p.at).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate().toString()

    private fun failedItems(failures: List<StoredFailure>, kind: ImportKind, applied: Boolean = false) =
        failures.filter { it.kind == kind }.map { ReportItem(it.name, Outcome.FAIL, it.error, applied = applied) }

    private fun failureReason(e: Exception) = when (e) {
        is ApiError, is ImportProblem -> e.message
        else -> {
            log.warn("Couldn't import something", e)
            WENT_WRONG
        }
    }

    private fun toDto(r: RunRecord): ImportRunDto {
        val found = registry.action(r.provider, r.action)
        return ImportRunDto(
            id = r.id,
            provider = r.provider,
            providerName = found?.first?.name ?: r.provider,
            action = r.action,
            actionName = found?.second?.name ?: r.action,
            status = r.status,
            preview = r.preview,
            startedAt = r.startedAt,
            finishedAt = r.finishedAt,
            progress = r.progress,
            report = r.report,
            error = r.error,
        )
    }
}
