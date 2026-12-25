package app.lekker.client.account.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekker.auth.MeResponse
import app.lekker.client.account.domain.Feature
import app.lekker.client.account.domain.isOn
import app.lekker.client.resources.Res
import app.lekker.client.resources.ic_check
import app.lekker.client.resources.ic_share
import app.lekker.client.resources.ic_user_minus
import app.lekker.client.ui.LocalNavigator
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
import app.lekker.client.ui.components.Segments
import app.lekker.client.ui.components.TickRow
import app.lekker.client.ui.rememberShare
import app.lekker.client.ui.theme.link
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.Member
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val unitSystems = linkedMapOf(
    "metric" to "Metric (g, kg, ml, l)",
    "imperial" to "UK imperial (oz, lb, fl oz, pints)",
    "us" to "US (oz, lb, cups)",
)

/** The open household: its name, units and people, and moving between households. */
@Composable
fun HouseholdScreen(me: MeResponse, viewModel: HouseholdViewModel = koinViewModel { parametersOf(me.id) }) {
    Page({ Text("Household") }, back = LocalNavigator.current::back) { padding ->
        PageList(padding, spacing = 24.dp) {
            val household = viewModel.household
            if (household == null) {
                item { if (viewModel.error != null) ErrorText(viewModel.error) else CircularProgressIndicator() }
                return@PageList
            }
            if (viewModel.error != null) item(key = "error") { ErrorText(viewModel.error) }
            item(key = "about") { About(household, viewModel) }
            item(key = "features") {
                Column {
                    SectionLabel("Features")
                    Features(household, viewModel)
                }
            }
            item(key = "people") { People(household.members, viewModel) }
            item(key = "invite") { InvitePanel(household.name, viewModel) }
            item(key = "others") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (me.households.size > 1) Switcher(me, viewModel::switchTo)
                    if (viewModel.addingAnother) {
                        HouseholdForms("${me.displayName}'s other home")
                    } else {
                        SecondaryButton("Join or start another household", viewModel::addAnother, Modifier.fillMaxWidth())
                    }
                    if (!viewModel.isOwner) {
                        LinkButton("Leave household", { viewModel.askingToLeave = true }, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    viewModel.removing?.let { person ->
        Confirm("Remove ${person.displayName} from the household?", "Remove", { viewModel.remove(person) }, { viewModel.removing = null })
    }
    if (viewModel.askingToLeave) {
        Confirm(
            "Leave ${viewModel.household?.name}? You'll need a new invite to come back.",
            "Leave",
            viewModel::leave,
            { viewModel.askingToLeave = false },
        )
    }
}

@Composable
private fun About(household: HouseholdDetail, viewModel: HouseholdViewModel) = Panel {
    Field("Name", viewModel.name)
    if (viewModel.renamed) PrimaryButton("Save name", viewModel::saveName, Modifier.fillMaxWidth(), busy = viewModel.changing.busy)
    PickerField(
        "Units",
        unitSystems[household.unitSystem].orEmpty(),
        unitSystems.keys.toList(),
        { unitSystems.getValue(it) },
        viewModel::chooseUnits,
    )
    Faint("Recipes are stored as written and converted when shown.")
}

/** What to hide for everyone. */
@Composable
private fun Features(household: HouseholdDetail, viewModel: HouseholdViewModel) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    RowGroup {
        Feature.entries.forEachIndexed { index, feature ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            val on = feature.isOn(household.features)
            TickRow(on, feature.label, feature.details, { viewModel.turn(feature, !on) })
        }
    }
    Faint(
        "Untick what you don't use to hide it for everyone in ${household.name}. Nothing is deleted, so it's all still there if you turn it back on.",
    )
}

@Composable
private fun People(members: List<Member>, viewModel: HouseholdViewModel) = Column {
    SectionLabel("People")
    RowGroup {
        members.forEachIndexed { index, person ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(person.displayName + if (viewModel.isMe(person)) " (you)" else "")
                    Faint("${person.email} · ${person.role}")
                }
                if (viewModel.canRemove(person)) {
                    IconButton({ viewModel.removing = person }) {
                        Icon(painterResource(Res.drawable.ic_user_minus), "Remove ${person.displayName}", Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun InvitePanel(household: String, viewModel: HouseholdViewModel) = Panel {
    val share = rememberShare()
    Text("Invite someone", style = MaterialTheme.typography.titleMedium)
    Faint("They join $household and share its recipes, lists and freezer.")
    val invite = viewModel.invite
    if (invite != null) {
        Text(
            invite.code,
            Modifier.fillMaxWidth(),
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineMedium,
        )
        Faint("The code and its link work for 7 days, for ${if (invite.singleUse) "one person" else "any number of people"}.")
        PrimaryButton("Send invite link", { viewModel.inviteLink?.let(share) }, Modifier.fillMaxWidth(), icon = Res.drawable.ic_share)
    }
    Segments(listOf(true, false), viewModel.singleUse, { if (it) "One use" else "Unlimited" }, { viewModel.singleUse = it })
    ErrorText(viewModel.inviting.error)
    SecondaryButton(
        if (invite == null) "Create invite" else "Create another invite",
        viewModel::createInvite,
        Modifier.fillMaxWidth(),
        busy = viewModel.inviting.busy,
    )
}

@Composable
private fun Switcher(me: MeResponse, onSwitch: (Long) -> Unit) {
    SectionLabel("Switch household")
    RowGroup {
        me.households.forEach { household ->
            val open = household.id == me.currentHouseholdId
            OpenRow(household.name, { if (!open) onSwitch(household.id) }) {
                if (open) Icon(painterResource(Res.drawable.ic_check), "Open now", tint = MaterialTheme.colorScheme.link)
            }
        }
    }
}

@Composable
internal fun Faint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
