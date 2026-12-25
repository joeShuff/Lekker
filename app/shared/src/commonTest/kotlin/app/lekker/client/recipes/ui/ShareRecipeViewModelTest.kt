package app.lekker.client.recipes.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.lekker.client.ViewModelTest
import app.lekker.client.data.lekkerJson
import app.lekker.recipes.RecipeShare
import app.lekker.recipes.RecipeShareInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShareRecipeViewModelTest : ViewModelTest() {
    private val path = "/api/recipes/1/share"

    private fun sharing(share: RecipeShare, test: suspend (ShareRecipeViewModel) -> Unit) = signedIn {
        server.answer("GET $path", share)
        listOf("POST", "PATCH", "DELETE").forEach { server.answers["$it $path"] = "{}" }
        val viewModel = ShareRecipeViewModel(1, server.app.koin.get(), server.session)
        until { viewModel.share != null }
        test(viewModel)
    }

    @Test
    fun makesALinkAndEndsIt() = sharing(RecipeShare()) { viewModel ->
        assertNull(viewModel.url)
        server.answer("GET $path", RecipeShare("abc"))
        viewModel.start()
        until { !viewModel.changing.busy }
        assertEquals("https://lekker.test/share/abc", viewModel.url)

        server.answer("GET $path", RecipeShare())
        viewModel.stop()
        until { !viewModel.changing.busy }
        assertNull(viewModel.url)
    }

    @Test
    fun changesOnlyWhatWasTapped() = sharing(RecipeShare("abc", showNotes = true)) { viewModel ->
        viewModel.toggleNotes()
        until { !viewModel.changing.busy }
        assertEquals(RecipeShareInput(showNotes = false), lekkerJson.decodeFromString(server.bodies.getValue("PATCH $path")))

        viewModel.typePassword()
        viewModel.password.setTextAndPlaceCursorAtEnd("cake")
        viewModel.savePassword()
        until { !viewModel.changing.busy }
        assertEquals(RecipeShareInput(password = "cake"), lekkerJson.decodeFromString(server.bodies.getValue("PATCH $path")))
        assertEquals("" to false, viewModel.password.text.toString() to viewModel.typingPassword)
    }
}
