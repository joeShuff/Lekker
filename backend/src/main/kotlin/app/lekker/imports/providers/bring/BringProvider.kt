package app.lekker.imports.providers.bring

import app.lekker.imports.FieldOption
import app.lekker.imports.ImportAction
import app.lekker.imports.ImportField
import app.lekker.imports.ImportInput
import app.lekker.imports.ImportProblem
import app.lekker.imports.ImportProvider
import app.lekker.imports.ImportSink
import app.lekker.imports.ItemDraft
import app.lekker.imports.PurchaseDraft
import app.lekker.imports.TextKind
import app.lekker.imports.requiredText
import app.lekker.units.IngredientLineParser
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Bring! (getbring.com), the shopping list app. */
object BringProvider : ImportProvider {
    override val id = "bring"
    override val name = "Bring!"
    override val description = "Bring your shopping lists and what you've bought across from the Bring! app."
    override val icon = "shopping-basket"
    override val shoppingOnly = true
    override val actions = listOf<ImportAction>(BringAccount)
}

/** What an item's "goes on" dropdown says for leaving a Bring list's items behind. */
private const val NOWHERE = "none"

object BringAccount : ImportAction {
    override val id = "account"
    override val name = "From your Bring! account"
    override val description = "Sign in to bring in what's on your lists and what you've ticked off them."
    override val connects = true

    override val fields = listOf(
        ImportField.Text("email", "Bring! email", required = true),
        ImportField.Text("password", "Bring! password", required = true, kind = TextKind.PASSWORD,
            help = "It's only used for this import and never saved. If you sign in to Bring! with Google or Apple, set a password in Bring! first."),
    )

    /** For each Bring list: which Lekker list its items go on, and whether to bring its history. */
    override suspend fun connect(input: ImportInput): List<ImportField> = client(input).lists().flatMap { l ->
        listOf(
            ImportField.Dropdown(
                id = "items-${l.listUuid}",
                label = "What's on “${l.name}” goes on",
                options = input.shoppingLists + FieldOption(NOWHERE, "Nowhere, leave it out"),
                required = true,
                default = (input.shoppingLists.firstOrNull { it.label.equals(l.name.trim(), ignoreCase = true) } ?: input.shoppingLists.firstOrNull())?.value ?: NOWHERE,
            ),
            ImportField.Checkbox("history-${l.listUuid}", "Import what was bought from “${l.name}”", default = true,
                help = "As far back as Bring! still remembers, plus the last time you bought anything older. It improves Lekker's suggestions."),
        )
    }

    private fun client(input: ImportInput) =
        BringClient(input.requiredText("email", "Bring! email"), input.requiredText("password", "Bring! password"))

    override suspend fun run(input: ImportInput, out: ImportSink) {
        val client = client(input)
        val lists = client.lists()
        val bought = mutableListOf<PurchaseDraft>()
        lists.forEachIndexed { i, list ->
            out.progress("Reading lists", i, lists.size)
            val goesOn = input.choice("items-${list.listUuid}")?.toLongOrNull()
            val history = input.bool("history-${list.listUuid}")
            if (goesOn == null && !history) return@forEachIndexed
            val names = client.names(list.listUuid)

            val items = client.items(list.listUuid)
            if (goesOn != null) items.purchase.forEach { item ->
                val line = readItem(item, names)
                out.item(ItemDraft(goesOn, line.name, line.amount, line.unit, line.note, urgent = item.attributes.any { it.content.urgent == true }))
            }
            if (history) {
                val people = client.members(list.listUuid).associateBy { it.publicUuid }
                fun buy(at: String, item: BringItem, userId: String?) {
                    val line = readItem(item, names)
                    val by = people[userId]
                    bought += PurchaseDraft(at, line.name, line.amount, line.unit, line.note, by?.name, by?.email)
                }
                val activity = client.activity(list.listUuid)
                activity.timeline.filter { it.type == "LIST_ITEMS_REMOVED" }.forEach { a ->
                    a.content.items.forEach { buy(a.content.sessionDate, it, a.content.publicUserUuid) }
                }
                if (activity.totalEvents > activity.timeline.size) {
                    out.warn("Bring! only shares the latest part of the history of “${list.name}”.")
                }
                val known = activity.timeline.filter { it.type == "LIST_ITEMS_REMOVED" }.flatMap { a -> a.content.items.map { it.itemId } }.toSet()
                try {
                    lastBought(client, list, items.recently.filter { it.itemId !in known }, out, ::buy)
                } catch (e: ImportProblem) {
                    // What came before is still worth having.
                    out.warn("Couldn't get older history of “${list.name}”: ${e.message}")
                }
            }
        }
        // Ticked, put back and ticked again is one purchase.
        bought.distinctBy { it.name.lowercase() to OffsetDateTime.parse(it.at).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.forEach(out::purchase)
    }

    /**
     * When each of [items], which the activity doesn't go back far enough for, was last ticked off.
     * That's one request an item, as Bring's own app makes when one is opened.
     */
    private fun lastBought(client: BringClient, list: BringList, items: List<BringItem>, out: ImportSink, buy: (String, BringItem, String?) -> Unit) {
        var found = 0
        for ((i, item) in items.withIndex()) {
            // None of the first few known: Bring no longer answers this, so don't keep asking.
            if (i == 10 && found == 0) break
            out.progress("Reading older history", i, items.size)
            val last = client.lastChange(list.listUuid, item.itemId) ?: continue
            found++
            if (last.action == "RECENTLY") utc(last.dateTimeUtc)?.let { buy(it, item, last.publicUserUuid) }
        }
        client.predictions(list.listUuid).forEach { p -> p.lastPurchase?.let(::utc)?.let { buy(it, BringItem(p.itemId), null) } }
    }

    /** Bring's statistics may leave the zone off their UTC times. Null when it's not a time at all. */
    private fun utc(time: String): String? = runCatching { OffsetDateTime.parse(time) }
        .recoverCatching { LocalDateTime.parse(time).atOffset(ZoneOffset.UTC) }.getOrNull()?.toString()

    private class Line(val name: String, val amount: Double?, val unit: String?, val note: String?)

    /** Bring keeps "2 kg" and "the posh one" in the same place, so what reads as an amount becomes one and the rest is a note. */
    private fun readItem(item: BringItem, names: Map<String, String>): Line {
        val name = names[item.itemId] ?: item.itemId
        val details = item.specification.trim().ifEmpty { return Line(name, null, null, null) }
        val parsed = IngredientLineParser.parse("$details $name")
        return if (parsed.amount != null && parsed.name == name) Line(name, parsed.amount, parsed.unit, parsed.note) else Line(name, null, null, details)
    }
}
