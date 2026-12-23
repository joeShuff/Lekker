package app.lekker

import app.lekker.imports.RecipeRef
import app.lekker.imports.closeName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NameMatchTest {
    private val lekker = listOf(
        RecipeRef(1, "Crispy Chicken Goujon Wraps"),
        RecipeRef(2, "Mac & Cheese"),
        RecipeRef(3, "Chicken Curry"),
        RecipeRef(4, "Bolognese"),
    )

    @Test
    fun `finds names a letter or two apart`() {
        assertEquals(1L, closeName("Crispy Chicken Goujons Wraps", lekker)?.id)
        assertEquals(2L, closeName("Mac and Cheese", lekker)?.id)
        assertEquals(3L, closeName("Chicken Currys", lekker)?.id)
    }

    @Test
    fun `leaves different and identical names alone`() {
        assertNull(closeName("Beef Curry", lekker))
        assertNull(closeName("Swedish Meatball Recipe", lekker))
        assertNull(closeName("bolognese", lekker), "the same name is matched already")
    }
}
