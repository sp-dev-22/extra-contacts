package com.spdev22.extracontacts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.IntentHelper

@Composable
fun ExtraContactsTab(
    state: UiState,
    vm: AppViewModel,
    onAddRequested: () -> Unit,
    onCall: (String) -> Unit,
    onSaveDefault: (ExtraContact) -> Unit,
    onCopyTo: (ExtraContact) -> Unit,
    onMoveTo: (ExtraContact) -> Unit,
    onLifeLimit: (ExtraContact) -> Unit,
    onRequestNotifications: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current

    var editing by remember { mutableStateOf<ExtraContact?>(null) }
    var actionsFor by remember { mutableStateOf<ExtraContact?>(null) }
    var confirmDelete by remember { mutableStateOf<ExtraContact?>(null) }
    var showManageTags by remember { mutableStateOf(false) }
    var saveTSpaceFor by remember { mutableStateOf<ExtraContact?>(null) }

    val selectionMode = state.extraSelection.isNotEmpty()
    val grouped = state.extraFilter == ExtraFilter.DUPLICATE_NUMBERS ||
        state.extraFilter == ExtraFilter.DUPLICATE_NAMES
    val tagOptions = listOf<String?>(null) + state.tags

    Column(Modifier.fillMaxSize()) {
        // Two filter layers: merge (left) and tags (right).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ScreenPadding)
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterDropdown(
                icon = AppIcons.Filter,
                current = state.extraFilter,
                options = ExtraFilter.entries.toList(),
                labelOf = { it.label },
                countOf = { extraCount(state, it) },
                onSelect = { vm.setExtraFilter(it) },
                modifier = Modifier.weight(1f)
            )
            FilterDropdown(
                icon = AppIcons.Tag,
                current = state.tagFilter,
                options = tagOptions,
                labelOf = { it ?: "All Categories" },
                countOf = { tag ->
                    if (tag == null) state.extra.size else tagCounts(state)[tag] ?: 0
                },
                onSelect = { vm.setTagFilter(it) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchField(
                value = state.extraQuery,
                hint = "Search",
                onValueChange = { vm.setExtraQuery(it) },
                modifier = Modifier.weight(1f)
            )
            FilterDropdown(
                icon = AppIcons.Sort,
                current = state.extraSort,
                options = ExtraSort.entries.toList(),
                labelOf = { it.label },
                countOf = { extraVisibleList(state).size },
                onSelect = { vm.setExtraSort(it) },
                modifier = Modifier.weight(0.75f)
            )
            IconButton(onClick = { showManageTags = true }) {
                Icon(AppIcons.Tag, contentDescription = "Categories", tint = p.accentSoft)
            }
        }
        Spacer(Modifier.height(10.dp))

        if (grouped) {
            val groups = remember(state) { extraGroups(state) }
            if (groups.isEmpty()) {
                EmptyState(
                    icon = AppIcons.Check,
                    title = "No duplicates",
                    subtitle = "Every entry in this view is unique. Nice and tidy."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(groups) { group ->
                        DuplicateGroupCard(
                            title = if (state.extraFilter == ExtraFilter.DUPLICATE_NAMES)
                                "Duplicate Name" else "Duplicate Number",
                            items = group,
                            keyOf = { it.id },
                            nameOf = { it.name },
                            numberOf = { it.phone },
                            onMerge = { keep -> vm.mergeExtraGroup(group, keep) },
                            onCall = { onCall(it.phone) },
                            onDelete = { vm.deleteExtra(it) }
                        )
                    }
                }
            }
        } else {
            val visible = remember(state) { extraVisibleList(state) }
            if (visible.isEmpty()) {
                EmptyState(
                    icon = AppIcons.Person,
                    title = if (state.extra.isEmpty()) "No Extra yet" else "No match",
                    subtitle = if (state.extra.isEmpty())
                        "Private and offline. Tap + to add."
                    else "Try another search/filter.",
                    content = if (state.extra.isEmpty()) {
                        {
                            Button(
                                onClick = onAddRequested,
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                            ) {
                                Icon(AppIcons.Add, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text("Add", color = Color.White)
                            }
                        }
                    } else null
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visible, key = { it.id }) { contact ->
                        ExtraContactCard(
                            contact = contact,
                            selectionMode = selectionMode,
                            selected = contact.id in state.extraSelection,
                            onClick = {
                                if (selectionMode) vm.toggleExtraSelection(contact.id)
                                else actionsFor = contact
                            },
                            onLongClick = { vm.toggleExtraSelection(contact.id) }
                        )
                    }
                }
            }
        }
    }

    actionsFor?.let { contact ->
        ExtraActionsSheet(
            contact = contact,
            onDismiss = { actionsFor = null },
            onCall = { onCall(contact.phone) },
            onWhatsapp = { IntentHelper.whatsapp(context, contact.phone) },
            onSms = { IntentHelper.sms(context, contact.phone) },
            onShare = { IntentHelper.share(context, "${contact.name}\n${contact.phone}") },
            defaultLabel = state.effectiveDefaultStorage().label,
            onSaveDefault = { actionsFor = null; onSaveDefault(contact) },
            onSaveTSpace = {
                actionsFor = null
                if (state.tSpaces.size > 1) {
                    saveTSpaceFor = contact
                } else {
                    vm.saveExtraToTSpace(listOf(contact))
                }
            },
            tSpaceSubtitle = if (state.tSpaces.size > 1) {
                "Choose space · original stays"
            } else {
                "To \"${selectedTSpace(state)?.name ?: "Main"}\" · original stays"
            },
            onCopyTo = { actionsFor = null; onCopyTo(contact) },
            onMoveTo = { actionsFor = null; onMoveTo(contact) },
            onLifeLimit = { actionsFor = null; onLifeLimit(contact) },
            onEdit = { editing = contact },
            onPin = { vm.togglePin(contact) },
            onDelete = { confirmDelete = contact }
        )
    }

    saveTSpaceFor?.let { contact ->
        TSpaceChooserSheet(
            title = "Save to T-Space",
            subtitle = "${contact.name} · staging copy, original stays. " +
                "Exact duplicates in the chosen space are skipped.",
            spaces = state.tSpaces,
            selectedSpaceId = state.selectedTSpaceId,
            onChoose = { space -> vm.saveExtraToTSpace(listOf(contact), space.id) },
            onDismiss = { saveTSpaceFor = null }
        )
    }

    editing?.let { contact ->
        ExtraContactDialog(
            initial = contact,
            allTags = state.tags,
            onAddTag = { vm.addTag(it) },
            onDismiss = { editing = null },
            onSave = { name, phone, tags, notes, email, birthday, lifeLimitAt ->
                vm.updateExtra(
                    contact.copy(
                        name = name, phone = phone, tags = tags, notes = notes,
                        email = email, birthday = birthday
                    ),
                    lifeLimitAt
                )
                if (lifeLimitAt > 0L) onRequestNotifications()
            }
        )
    }

    confirmDelete?.let { contact ->
        ConfirmDialog(
            title = "Delete to Trash?",
            message = "${contact.name} moves to Labs > Trash. Auto-delete after 30 days, with alerts 3, 2 and 1 day before.",
            confirmLabel = "Move to Trash",
            onConfirm = { vm.deleteExtra(contact) },
            onDismiss = { confirmDelete = null }
        )
    }

    if (showManageTags) {
        ManageTagsDialog(
            tags = state.tags,
            counts = tagCounts(state),
            onAdd = { vm.addTag(it) },
            onDelete = { vm.deleteTag(it) },
            onRename = { old, new -> vm.renameTag(old, new) },
            onDismiss = { showManageTags = false }
        )
    }
}
