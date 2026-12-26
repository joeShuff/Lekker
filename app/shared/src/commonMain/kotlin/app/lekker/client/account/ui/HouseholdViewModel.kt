package app.lekker.client.account.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.lekker.client.account.domain.Feature
import app.lekker.client.account.domain.HouseholdRepository
import app.lekker.client.account.domain.change
import app.lekker.client.domain.Session
import app.lekker.client.ui.action
import app.lekker.client.ui.components.string
import app.lekker.client.ui.watch
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.Member
import app.lekker.household.UpdateHouseholdRequest

class HouseholdViewModel(private val myId: Long, private val repository: HouseholdRepository, private val session: Session) : ViewModel() {
    private val fetched = watch(repository.open())
    val household: HouseholdDetail? get() = fetched.value

    /** Renaming, removing people, leaving and switching. */
    val changing = action()
    val error: String? get() = changing.error ?: fetched.error

    /** Starts as the current name, so only for when there's a [household]. */
    val name by lazy { TextFieldState(household?.name.orEmpty()) }
    val renamed: Boolean get() = name.text.isNotBlank() && name.string.trim() != household?.name

    fun saveName() = changing.run { repository.edit(UpdateHouseholdRequest(name = name.string.trim())) }

    fun chooseUnits(system: String) = changing.run { repository.edit(UpdateHouseholdRequest(unitSystem = system)) }

    // Features

    fun turn(feature: Feature, on: Boolean) = changing.run { repository.edit(UpdateHouseholdRequest(features = feature.change(on))) }

    // People

    val isOwner: Boolean get() = household?.members.orEmpty().any { it.userId == myId && it.role == "owner" }

    fun isMe(person: Member) = person.userId == myId

    fun canRemove(person: Member) = isOwner && !isMe(person)

    /** Who we're asking about, to be sure. */
    var removing by mutableStateOf<Member?>(null)

    fun remove(person: Member) = changing.run { repository.removeMember(person.userId) }

    val inviting = action()
    var invite by mutableStateOf<Invite?>(null)
        private set
    val inviteLink: String? get() = invite?.let { "${session.server}/?invite=${it.code}" }

    /** Whether the next invite is for one person. */
    var singleUse by mutableStateOf(true)

    fun createInvite() = inviting.run { invite = repository.invite(singleUse) }

    // Other households

    var addingAnother by mutableStateOf(false)
        private set

    fun addAnother() {
        addingAnother = true
    }

    fun switchTo(householdId: Long) = changing.run { session.switchHousehold(householdId) }

    /** Whether we're asking if they're sure. */
    var askingToLeave by mutableStateOf(false)

    fun leave() = changing.run { repository.removeMember(myId) }
}
