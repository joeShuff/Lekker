package app.lekker.client.account.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.lekker.client.ViewModelTest
import app.lekker.client.account.domain.Feature
import app.lekker.client.ui.components.string
import app.lekker.household.HouseholdDetail
import app.lekker.household.Member
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HouseholdViewModelTest : ViewModelTest() {
    private val joe = Member(1, "Joe", "joe@example.com", "owner")
    private val sam = Member(2, "Sam", "sam@example.com", "member")

    private fun viewModel(myId: Long): HouseholdViewModel {
        server.answer("GET /api/household", HouseholdDetail(1, "Home", "metric", members = listOf(joe, sam)))
        return HouseholdViewModel(myId, server.app.koin.get(), server.session)
    }

    @Test
    fun onlyTheOwnerCanRemoveOthers() = signedIn {
        val owner = viewModel(joe.userId)
        until { owner.household != null }
        assertTrue(owner.canRemove(sam))
        assertFalse(owner.canRemove(joe))
        val member = viewModel(sam.userId)
        until { member.household != null }
        assertFalse(member.canRemove(joe))
    }

    @Test
    fun offersToSaveADifferentName() = signedIn {
        server.answers["PATCH /api/household"] = "{}"
        val viewModel = viewModel(joe.userId)
        until { viewModel.household != null }
        assertEquals("Home", viewModel.name.string)
        assertFalse(viewModel.renamed)
        viewModel.name.setTextAndPlaceCursorAtEnd(" Cottage ")
        assertTrue(viewModel.renamed)
        viewModel.saveName()
        until { viewModel.changing.done }
        assertEquals("""{"name":"Cottage"}""", server.bodies["PATCH /api/household"])
    }

    @Test
    fun turnsOneFeatureOff() = signedIn {
        server.answers["PATCH /api/household"] = "{}"
        val viewModel = viewModel(joe.userId)
        viewModel.turn(Feature.Freezer, false)
        until { viewModel.changing.done }
        assertEquals("""{"features":{"freezer":false}}""", server.bodies["PATCH /api/household"])
    }

    @Test
    fun makesALinkToSend() = signedIn {
        server.answers["POST /api/household/invites"] = """{"code":"7KQ2XA9B","expiresAt":"2026-12-31T00:00:00Z"}"""
        val viewModel = viewModel(joe.userId)
        viewModel.createInvite()
        until { viewModel.inviteLink != null }
        assertEquals("https://lekker.test/?invite=7KQ2XA9B", viewModel.inviteLink)
        assertEquals("""{"singleUse":true}""", server.bodies["POST /api/household/invites"])
        viewModel.singleUse = false
        viewModel.createInvite()
        until { viewModel.inviting.done }
        assertEquals("""{"singleUse":false}""", server.bodies["POST /api/household/invites"])
    }
}
