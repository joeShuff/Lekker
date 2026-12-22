package app.lekker.client.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.auth.MeResponse
import app.lekker.client.LocalLekker
import app.lekker.client.data.rememberData
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_share
import app.lekker.client.resources.ic_user_minus
import app.lekker.client.ui.LocalNavigator
import app.lekker.client.ui.components.Action
import app.lekker.client.ui.components.Confirm
import app.lekker.client.ui.components.ErrorText
import app.lekker.client.ui.components.Field
import app.lekker.client.ui.components.LinkButton
import app.lekker.client.ui.components.OpenRow
import app.lekker.client.ui.components.Page
import app.lekker.client.ui.components.PageList
import app.lekker.client.ui.components.Panel
import app.lekker.client.ui.components.PickerField
import app.lekker.client.ui.components.PrimaryButton
import app.lekker.client.ui.components.RowGroup
import app.lekker.client.ui.components.SecondaryButton
import app.lekker.client.ui.components.SectionLabel
import app.lekker.client.ui.components.rememberAction
import app.lekker.client.ui.components.string
import app.lekker.client.ui.rememberShare
import app.lekker.client.ui.theme.link
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.Member
import app.lekker.household.UpdateHouseholdRequest
import org.jetbrains.compose.resources.painterResource

private val unitSystems = linkedMapOf(
    "metric" to "Metric (g, kg, ml, l)",
    "imperial" to "UK imperial (oz, lb, fl oz, pints)",
    "us" to "US (oz, lb, cups)",
)

/** The open household: its name, units and people, and moving between households. */
@Composable
fun HouseholdScreen(me: MeResponse) {
    val lekker = LocalLekker.current
    val fetched = rememberData<HouseholdDetail>("/api/household", "household")
    val change = rememberAction()
    var addingAnother by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    /** The household's name and units are part of who's signed in too, so both are fetched again. */
    fun send(block: suspend () -> Unit) = change.run {
        block()
        lekker.session.refresh()
        lekker.live.changed("household")
    }

    Page({ Text("Household") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            val household = fetched.value
            if (household == null) {
                item { if (fetched.error != null) ErrorText(fetched.error) else CircularProgressIndicator() }
                return@PageList
            }
            val isOwner = household.members.any { it.userId == me.id && it.role == "owner" }
            if (change.error != null || fetched.error != null) item(key = "error") { ErrorText(change.error ?: fetched.error) }
            item(key = "about") {
                About(household, change.busy) { send { lekker.api.patch<Unit, UpdateHouseholdRequest>("/api/household", it) } }
            }
            item(key = "people") {
                People(household.members, me.id, isOwner) { send { lekker.api.delete("/api/household/members/${it.userId}") } }
            }
            item(key = "invite") { InvitePanel(household.name) }
            item(key = "others") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (me.households.size > 1) Switcher(me, change)
                    if (addingAnother) {
                        HouseholdForms("${me.displayName}'s other home")
                    } else {
                        SecondaryButton("Join or start another household", { addingAnother = true }, Modifier.fillMaxWidth())
                    }
                    if (!isOwner) LinkButton("Leave household", { leaving = true }, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (leaving) {
        Confirm("Leave ${fetched.value?.name}? You'll need a new invite to come back.", "Leave", {
            send { lekker.api.delete("/api/household/members/${me.id}") }
        }, { leaving = false })
    }
}

@Composable
private fun About(household: HouseholdDetail, busy: Boolean, onChange: (UpdateHouseholdRequest) -> Unit) = Panel {
    val name = rememberTextFieldState(household.name)
    Field("Name", name)
    if (name.text.isNotBlank() && name.string.trim() != household.name) {
        PrimaryButton("Save name", { onChange(UpdateHouseholdRequest(name = name.string.trim())) }, Modifier.fillMaxWidth(), busy = busy)
    }
    PickerField(
        "Units",
        unitSystems[household.unitSystem].orEmpty(),
        unitSystems.keys.toList(),
        { unitSystems.getValue(it) },
        { onChange(UpdateHouseholdRequest(unitSystem = it)) },
    )
    Faint("Recipes are stored as written and converted when shown.")
}

@Composable
private fun People(members: List<Member>, me: Long, canRemove: Boolean, onRemove: (Member) -> Unit) = Column {
    var removing by remember { mutableStateOf<Member?>(null) }
    SectionLabel("People")
    RowGroup {
        members.forEachIndexed { index, person ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(person.displayName + if (person.userId == me) " (you)" else "")
                    Faint("${person.email} · ${person.role}")
                }
                if (canRemove && person.userId != me) {
                    IconButton({ removing = person }) {
                        Icon(painterResource(Res.drawable.ic_user_minus), "Remove ${person.displayName}", Modifier.size(20.dp))
                    }
                }
            }
        }
    }
    removing?.let { person ->
        Confirm("Remove ${person.displayName} from the household?", "Remove", { onRemove(person) }, { removing = null })
    }
}

@Composable
private fun InvitePanel(household: String) = Panel {
    val lekker = LocalLekker.current
    val share = rememberShare()
    val create = rememberAction()
    var invite by remember { mutableStateOf<Invite?>(null) }
    Text("Invite someone", style = MaterialTheme.typography.titleMedium)
    Faint("They join $household and share its recipes, lists and freezer.")
    ErrorText(create.error)
    val made = invite
    if (made == null) {
        SecondaryButton(
            "Create invite",
            { create.run { invite = lekker.api.post<Invite, Map<String, String>>("/api/household/invites", emptyMap()) } },
            Modifier.fillMaxWidth(),
            busy = create.busy,
        )
    } else {
        Text(
            made.code,
            Modifier.fillMaxWidth(),
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineMedium,
        )
        Faint("The code and its link work for 7 days.")
        PrimaryButton("Send invite link", { share("${lekker.session.server}/?invite=${made.code}") }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_share)
    }
}

@Composable
private fun Switcher(me: MeResponse, change: Action) {
    val session = LocalLekker.current.session
    SectionLabel("Switch household")
    RowGroup {
        me.households.forEach { household ->
            val open = household.id == me.currentHouseholdId
            OpenRow(household.name, { if (!open) change.run { session.switchHousehold(household.id) } }) {
                if (open) Icon(painterResource(Res.drawable.ic_check), "Open now", tint = MaterialTheme.colorScheme.link)
            }
        }
    }
}

@Composable
internal fun Faint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
