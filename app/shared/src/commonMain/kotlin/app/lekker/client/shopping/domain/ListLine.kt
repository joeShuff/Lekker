package app.lekker.client.shopping.domain

import app.lekker.shopping.ShoppingItemInput

/** An ingredient that could go on a list. */
class ListLine(
    val key: String,
    val label: String,
    val detail: String? = null,
    /** Why it starts unticked, like having some already. */
    val skipReason: String? = null,
    val input: ShoppingItemInput,
)
