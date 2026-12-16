package com.spdev22.extracontacts.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.IntentHelper

@Composable
fun DeviceContactsTab(
    state: UiState,
    vm: AppViewModel,
    onAddRequested: () -> Unit,
    onCall: (String) -> Unit,
    onSaveDefault: (DeviceContact) -> Unit,
    onCopyTo: (DeviceContact) -> Unit,
    onMoveTo: (DeviceContact) -> Unit,
    onLifeLimit: (DeviceContact) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current

    var actionsFor by remember { mutableStateOf<DeviceContact?>(null) }
    var confirmDelete by remember { mutableStateOf<DeviceContact?>(null) }
    var pendingMerge by remember { mutableStateOf<Pair<List<DeviceContact>, Long>?>(null) }
    var showStores by remember { mutableStateOf(false) }
    var categoriesFor by remember { mutableStateOf<DeviceContact?>(null) }
    var showManageCategories by remember { mutableStateOf(false) }
    var saveTSpaceFor by remember { mutableStateOf<DeviceContact?>(null) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        vm.onPermissionResult(result[Manifest.permission.READ_CONTACTS] == true)
    }

    if (!state.hasPermission) {
        Column(Modifier.fillMaxSize()) {
            EmptyState(
                icon = AppIcons.Shield,
                title = "Phonebook Contacts",
                subtitle = "Phone, SIM, Gmail, WhatsApp and Telegram contacts. " +
                    "Nothing is uploaded by this app; Gmail may sync by itself.",
                content = {
                    Button(
                        onClick = {
                            permLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CONTACTS,
                                    Manifest.permission.WRITE_CONTACTS,
                                    Manifest.permission.CALL_PHONE
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Text("Allow", color = Color.White)
                    }
                }
            )
        }
        return
    }

    val selectionMode = state.deviceSelection.isNotEmpty()
    val grouped = state.mergeFilter != MergeFilter.ALL
    val storeOptions = listOf<String?>(null) + state.storages.filter { !it.isExtra }.map { it.key }
    val categoryOptions = listOf<String?>(null) + state.tags

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(ScreenPadding).padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterDropdown(
                icon = AppIcons.Bookmark,
                current = state.storageKeyFilter,
                options = storeOptions,
                labelOf = { key -> state.storageByKey(key)?.label ?: "All" },
                countOf = { key ->
                    if (key == null) state.device.size
                    else state.storageByKey(key)?.count ?: 0
                },
                onSelect = { vm.setStorageKeyFilter(it) },
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showStores = true }) {
                Icon(AppIcons.Filter, contentDescription = "Storages", tint = p.accentSoft)
            }
            IconButton(onClick = { vm.loadDeviceContacts() }) {
                Icon(AppIcons.Refresh, contentDescription = "Reload", tint = p.textDim)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterDropdown(
                icon = AppIcons.Sort,
                current = state.mergeFilter,
                options = MergeFilter.entries.toList(),
                labelOf = { it.label },
                countOf = { mergeCount(state, it) },
                onSelect = { vm.setMergeFilter(it) },
                modifier = Modifier.weight(1f)
            )
            FilterDropdown(
                icon = AppIcons.Tag,
                current = state.deviceTagFilter,
                options = categoryOptions,
                labelOf = { it ?: "All Categories" },
                countOf = { deviceTagCount(state, it) },
                onSelect = { vm.setDeviceTagFilter(it) },
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showManageCategories = true }) {
                Icon(
                    AppIcons.Tag,
                    contentDescription = "Categories",
                    tint = p.accentSoft
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        SearchField(
            value = state.deviceQuery,
            hint = "Search",
            onValueChange = { vm.setDeviceQuery(it) },
            modifier = Modifier.padding(ScreenPadding)
        )
        Spacer(Modifier.height(10.dp))

        when {
            state.loadingDevice && !state.deviceLoaded -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 60.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = p.accent)
                    Spacer(Modifier.height(14.dp))
                    Text("Loading…", color = p.textDim)
                }
            }

            grouped -> {
                val groups = remember(state) { mergeGroups(state) }
                if (groups.isEmpty()) {
                    EmptyState(
                        icon = AppIcons.Check,
                        title = "No duplicates",
                        subtitle = "Nothing to merge in the current view. " +
                            "Tip: hide a store to merge only within another one."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(groups) { group ->
                            DuplicateGroupCard(
                                title = if (state.mergeFilter == MergeFilter.DUPLICATE_NAMES)
                                    "Duplicate Name" else "Duplicate Number",
                                items = group,
                                keyOf = { it.rawContactId },
                                nameOf = { it.name },
                                numberOf = { it.phone },
                                onMerge = { keep -> pendingMerge = group to keep },
                                onCall = { onCall(it.phone) },
                                onDelete = { vm.deleteDeviceContact(it) }
                            )
                        }
                    }
                }
            }

            else -> {
                val visible = remember(state) { deviceVisibleList(state) }
                if (visible.isEmpty()) {
                    EmptyState(
                        icon = AppIcons.Contacts,
                        title = "No Phonebook contacts",
                        subtitle = if (state.hiddenStorageKeys.isNotEmpty() || state.hiddenKinds.isNotEmpty())
                            "Some storages are hidden."
                        else "No match for search/filter.",
                        content = {
                            Button(
                                onClick = onAddRequested,
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                            ) {
                                Text("Add", color = Color.White)
                            }
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(visible, key = { it.rawContactId }) { contact ->
                            DeviceContactCard(
                                contact = contact,
                                selectionMode = selectionMode,
                                selected = contact.rawContactId in state.deviceSelection,
                                onClick = {
                                    if (selectionMode) vm.toggleDeviceSelection(contact.rawContactId)
                                    else actionsFor = contact
                                },
                                onLongClick = { vm.toggleDeviceSelection(contact.rawContactId) }
                            )
                        }
                    }
                }
            }
        }
    }

    actionsFor?.let { contact ->
        DeviceActionsSheet(
            contact = contact,
            onDismiss = { actionsFor = null },
            onCall = { onCall(contact.phone) },
            onWhatsapp = { IntentHelper.whatsapp(context, contact.phone) },
            onSms = { IntentHelper.sms(context, contact.phone) },
            defaultLabel = state.effectiveDefaultStorage().label,
            onSaveDefault = { actionsFor = null; onSaveDefault(contact) },
            onSaveTSpace = {
                actionsFor = null
                if (state.tSpaces.size > 1) {
                    saveTSpaceFor = contact
                } else {
                    vm.saveDeviceToTSpace(listOf(contact))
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
            onCategories = { actionsFor = null; categoriesFor = contact },
            onOpen = {
                IntentHelper.openInContacts(context, contact.contactId, contact.lookupKey)
            },
            onEdit = {
                IntentHelper.editInContacts(context, contact.contactId, contact.lookupKey)
            },
            onShare = { IntentHelper.share(context, "${contact.name}\n${contact.phone}") },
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
            onChoose = { space -> vm.saveDeviceToTSpace(listOf(contact), space.id) },
            onDismiss = { saveTSpaceFor = null }
        )
    }

    confirmDelete?.let { contact ->
        ConfirmDialog(
            title = "Delete to Trash?",
            message = "Only this ${contact.storage.label} copy of ${contact.name} moves to Labs > Trash. Auto-delete after 30 days.",
            confirmLabel = "Move to Trash",
            onConfirm = { vm.deleteDeviceContact(contact) },
            onDismiss = { confirmDelete = null }
        )
    }

    pendingMerge?.let { (group, keepId) ->
        val keep = group.firstOrNull { it.rawContactId == keepId }
        ConfirmDialog(
            title = "Merge duplicates?",
            message = "Keep ${keep?.name ?: "one copy"} (${keep?.storage?.label ?: ""}). " +
                "Other copies move to Labs > Trash for 30 days.",
            confirmLabel = "Merge",
            confirmTint = p.accent,
            onConfirm = { vm.mergeDeviceGroup(group, keepId) },
            onDismiss = { pendingMerge = null }
        )
    }

    categoriesFor?.let { contact ->
        // Use the freshest copy from state so reopening shows saved categories.
        val current = state.device.firstOrNull {
            it.rawContactId == contact.rawContactId
        } ?: contact
        CategoryAssignmentDialog(
            contactName = current.name,
            allCategories = state.tags,
            initialSelected = current.categories,
            onCreateCategory = { vm.addTag(it) },
            onSave = { vm.setDeviceCategories(current, it) },
            onDismiss = { categoriesFor = null }
        )
    }

    if (showManageCategories) {
        ManageTagsDialog(
            tags = state.tags,
            counts = tagCounts(state),
            onAdd = { vm.addTag(it) },
            onDelete = { vm.deleteTag(it) },
            onRename = { old, new -> vm.renameTag(old, new) },
            onDismiss = { showManageCategories = false }
        )
    }

    if (showStores) {
        StoresSheet(
            storages = state.storages,
            hiddenKeys = state.hiddenStorageKeys,
            hiddenKinds = state.hiddenKinds,
            activeKey = state.storageKeyFilter,
            onSelect = { vm.setStorageKeyFilter(it) },
            onToggleStorage = { vm.toggleHiddenStorage(it) },
            onDismiss = { showStores = false }
        )
    }
}
