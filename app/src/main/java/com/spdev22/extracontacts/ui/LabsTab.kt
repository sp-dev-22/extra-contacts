package com.spdev22.extracontacts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.LifeLimit
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.data.ThemeMode
import com.spdev22.extracontacts.data.TrashItem
import com.spdev22.extracontacts.data.TrashMath
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.ReminderScheduler

enum class LabsSection(val key: String, val label: String) {
    TSPACE("tspace", "T-Space"),
    TRASH("trash", "Trash"),
    LIFE_LIMIT("lifelimit", "LifeLimit"),
    STORAGE("storage", "Storage"),
    SETTINGS("settings", "Settings")
}

@Composable
fun LabsTab(
    vm: AppViewModel,
    state: UiState,
    onRequestNotifications: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var trashFilter by remember { mutableStateOf<ContactKind?>(null) }
    var emptyTrashConfirm by remember { mutableStateOf(false) }
    var deleteTrashItem by remember { mutableStateOf<TrashItem?>(null) }
    var editingLifeLimit by remember { mutableStateOf<LifeLimit?>(null) }
    var birthdayOn by remember { mutableStateOf(vm.isBirthdayReminderEnabled()) }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LabsSection.entries.forEach { section ->
                val count = when (section) {
                    LabsSection.TSPACE -> state.tSpace.size
                    LabsSection.TRASH -> state.trash.size
                    LabsSection.LIFE_LIMIT -> state.lifeLimits.size
                    LabsSection.STORAGE -> state.storages.size
                    LabsSection.SETTINGS -> 0
                }
                Pill(
                    if (count > 0) "${section.label} $count" else section.label,
                    leading = when (section) {
                        LabsSection.TSPACE -> AppIcons.Labs
                        LabsSection.TRASH -> AppIcons.Delete
                        LabsSection.LIFE_LIMIT -> AppIcons.Clock
                        LabsSection.STORAGE -> AppIcons.Storage
                        LabsSection.SETTINGS -> AppIcons.Settings
                    },
                    selected = state.labsSection == section.key,
                    onClick = { vm.setLabsSection(section.key) }
                )
            }
        }

        when (LabsSection.entries.firstOrNull { it.key == state.labsSection } ?: LabsSection.TRASH) {
            LabsSection.TSPACE -> {
                TSpaceSection(vm, state)
            }

            LabsSection.TRASH -> {
                val items = state.trash.filter {
                    trashFilter == null || it.snapshot.kind == trashFilter
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        LabsCard {
                            Text(
                                "Auto-delete after 30 days",
                                color = p.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                "Alerts 3, 2 and 1 day before permanent deletion. " +
                                    "Restore, Delete Now or Keep 30 Days from the alert.",
                                color = p.textDim,
                                fontSize = 12.sp
                            )
                            if (!ReminderScheduler.notificationsEnabled(context)) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Notifications are off — countdown below still applies.",
                                    color = p.red,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(onClick = onRequestNotifications) {
                                    Text("Allow notifications", color = p.accent)
                                }
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(
                                "All ${state.trash.size}",
                                selected = trashFilter == null,
                                onClick = { trashFilter = null }
                            )
                            Pill(
                                "Extra ${state.trash.count { it.snapshot.kind == ContactKind.EXTRA }}",
                                selected = trashFilter == ContactKind.EXTRA,
                                onClick = { trashFilter = ContactKind.EXTRA }
                            )
                            Pill(
                                "Phonebook ${state.trash.count { it.snapshot.kind == ContactKind.PHONEBOOK }}",
                                selected = trashFilter == ContactKind.PHONEBOOK,
                                onClick = { trashFilter = ContactKind.PHONEBOOK }
                            )
                            Spacer(Modifier.weight(1f))
                            if (state.trash.isNotEmpty()) {
                                Pill("Empty", leading = AppIcons.Delete, tint = p.red, onClick = {
                                    emptyTrashConfirm = true
                                })
                            }
                        }
                    }
                    if (items.isEmpty()) {
                        item {
                            EmptyState(
                                AppIcons.Delete,
                                "Trash empty",
                                "Deleted contacts stay here for 30 days."
                            )
                        }
                    } else {
                        items(items, key = { it.id }) { item ->
                            TrashCard(
                                item = item,
                                onRestore = { vm.restoreTrash(item) },
                                onKeep = { vm.keepTrash30Days(item) },
                                onDeleteForever = { deleteTrashItem = item }
                            )
                        }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }

            LabsSection.LIFE_LIMIT -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        LabsCard {
                            Text(
                                "Delete reminders",
                                color = p.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                "At due time: Delete, Delay (1H), Skip (Not Delete). " +
                                    "Delete moves the contact to Trash.",
                                color = p.textDim,
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            ReminderStatusRows(vm, onRequestNotifications)
                        }
                    }
                    if (state.lifeLimits.isEmpty()) {
                        item {
                            EmptyState(
                                AppIcons.Clock,
                                "No LifeLimit",
                                "Set it while adding, editing, or from a contact's actions."
                            )
                        }
                    } else {
                        items(state.lifeLimits, key = { it.id }) { limit ->
                            LabsCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(AppIcons.Clock, null, tint = p.red, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            limit.name,
                                            color = p.onSurface,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${limit.phone} · ${limit.storageLabel}",
                                            color = p.textDim,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${LifeLimitMath.remainingLabel(limit.dueAt)} · " +
                                                LifeLimitMath.dateTimeLabel(limit.dueAt),
                                            color = p.red,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Pill(if (limit.kind == ContactKind.EXTRA) "Extra" else "Phonebook", tint = p.blue)
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Pill("Change", leading = AppIcons.Edit, onClick = {
                                        editingLifeLimit = limit
                                    })
                                    Pill("Remove", leading = AppIcons.Close, tint = p.red, onClick = {
                                        vm.changeLifeLimit(limit, 0L)
                                    })
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }

            LabsSection.STORAGE -> {
                AdvancedStorageSection(vm, state)
            }

            LabsSection.SETTINGS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        LabsCard {
                            Text("Theme", color = p.onSurface, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ThemeMode.entries.forEach { mode ->
                                    Pill(
                                        mode.label,
                                        selected = state.themeMode == mode,
                                        onClick = { vm.setThemeMode(mode) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Birthday reminders", color = p.onSurface, fontSize = 14.sp)
                                    Text("Extra contacts only", color = p.textDim, fontSize = 12.sp)
                                }
                                Switch(
                                    checked = birthdayOn,
                                    onCheckedChange = { birthdayOn = it; vm.setBirthdayReminderEnabled(it) }
                                )
                            }
                        }
                    }
                    item {
                        LabsCard {
                            Text("Notifications", color = p.onSurface, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            ReminderStatusRows(vm, onRequestNotifications)
                        }
                    }
                    item {
                        LabsCard {
                            Text("Backup", color = p.onSurface, fontWeight = FontWeight.Bold)
                            Text(
                                "Use Extra import/export for Extra and Phonebook " +
                                    "import/export for Phonebook. They are separate on purpose. " +
                                    "T-Space can also export its staged contacts as a backup file.",
                                color = p.textDim,
                                fontSize = 12.sp
                            )
                        }
                    }
                    item { Spacer(Modifier.height(84.dp)) }
                }
            }
        }
    }

    if (emptyTrashConfirm) {
        ConfirmDialog(
            title = "Empty Trash?",
            message = "All ${state.trash.size} Trash contact(s) will be permanently deleted now. Active contacts are not touched.",
            confirmLabel = "Empty Trash",
            onConfirm = { vm.emptyTrash() },
            onDismiss = { emptyTrashConfirm = false }
        )
    }
    val trashToDelete = deleteTrashItem
    if (trashToDelete != null) {
        ConfirmDialog(
            title = "Delete forever?",
            message = "${trashToDelete.snapshot.name} will be permanently deleted from Trash.",
            confirmLabel = "Delete forever",
            onConfirm = { vm.deleteTrashForever(trashToDelete) },
            onDismiss = { deleteTrashItem = null }
        )
    }
    val lifeToEdit = editingLifeLimit
    if (lifeToEdit != null) {
        LifeLimitDialog(
            contactName = lifeToEdit.name,
            initialDueAt = lifeToEdit.dueAt,
            onSave = { dueAt ->
                vm.changeLifeLimit(lifeToEdit, dueAt)
                onRequestNotifications()
            },
            onDismiss = { editingLifeLimit = null }
        )
    }
}

@Composable
fun LabsCard(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(p.surface).padding(14.dp)
    ) { content() }
}

@Composable
private fun TrashCard(
    item: TrashItem,
    onRestore: () -> Unit,
    onKeep: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val p = LocalPalette.current
    val snapshot = item.snapshot
    LabsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsAvatar(snapshot.name, 40)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    snapshot.name,
                    color = p.onSurface,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    snapshot.phone,
                    color = p.textDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Pill(if (snapshot.kind == ContactKind.EXTRA) "Extra" else "Phonebook", tint = p.blue)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Pill(snapshot.storageLabel, leading = AppIcons.Storage, tint = p.blue)
            snapshot.tags.forEach { category ->
                Pill(category, leading = AppIcons.Tag, tint = p.purple)
            }
            if (item.reason.isNotBlank()) Pill(item.reason, tint = p.textDim)
            Pill(
                TrashMath.countdownLabel(item.autoDeleteAt),
                leading = AppIcons.Clock,
                tint = p.red
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Deleted ${LifeLimitMath.dateLabel(item.deletedAt)} · Auto-delete " +
                LifeLimitMath.dateLabel(item.autoDeleteAt),
            color = p.textDim,
            fontSize = 11.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("Restore", leading = AppIcons.Restore, tint = p.green, onClick = onRestore)
            Pill("Keep 30d", leading = AppIcons.Clock, onClick = onKeep)
            Pill("Delete", leading = AppIcons.Delete, tint = p.red, onClick = onDeleteForever)
        }
    }
}

@Composable
private fun ReminderStatusRows(
    vm: AppViewModel,
    onRequestNotifications: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val notificationsOn = ReminderScheduler.notificationsEnabled(context)
    val exactOn = ReminderScheduler.canScheduleExactAlarms(context)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Bell, null, tint = if (notificationsOn) p.green else p.red, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            if (notificationsOn) "Notifications on" else "Notifications off",
            color = p.onSurface,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (!notificationsOn) {
            TextButton(onClick = onRequestNotifications) { Text("Allow", color = p.accent) }
            TextButton(onClick = { ReminderScheduler.openNotificationSettings(context) }) {
                Text("Settings", color = p.accent)
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Clock, null, tint = if (exactOn) p.green else p.textDim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            if (exactOn) "Exact alarms on" else "Exact alarms off — reminders may be late",
            color = p.onSurface,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (!exactOn) {
            TextButton(onClick = { ReminderScheduler.openExactAlarmSettings(context) }) {
                Text("Allow", color = p.accent)
            }
        }
    }
}

@Composable
private fun AdvancedStorageSection(vm: AppViewModel, state: UiState) {
    val p = LocalPalette.current
    val storages = state.storages
    val storageKeys = storages.map { it.key }
    var selectedMergeKeys by remember(storageKeys) {
        mutableStateOf(
            storages.filter { it.available }.take(2).map { it.key }.toSet()
        )
    }
    var mergeByName by remember { mutableStateOf(false) }
    var keeperKey by remember { mutableStateOf<String?>(null) }
    var mergeConfirm by remember { mutableStateOf(false) }

    var transferSourceKey by remember(storageKeys) {
        mutableStateOf(storages.firstOrNull { it.available }?.key)
    }
    var transferDestKey by remember(storageKeys) {
        mutableStateOf(
            storages.firstOrNull { it.canWrite && it.key != transferSourceKey }?.key
        )
    }
    var transferMode by remember { mutableStateOf(TransferMode.COPY) }
    var transferConfirm by remember { mutableStateOf(false) }

    val previewGroups = remember(selectedMergeKeys, mergeByName, state.extra, state.device) {
        if (selectedMergeKeys.size >= 2) {
            advancedDuplicateGroups(unifiedContacts(state, selectedMergeKeys), mergeByName)
        } else {
            emptyList()
        }
    }
    val transferSource = storages.firstOrNull { it.key == transferSourceKey }
    val transferDest = storages.firstOrNull { it.key == transferDestKey }
    val transferCount = transferSource?.let {
        unifiedContacts(state, setOf(it.key)).size
    } ?: 0

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            LabsCard {
                Text("Storages", color = p.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    "Actual accounts on this phone. WhatsApp/Telegram are source-only.",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    storagesWithPlaceholders(storages, includeExtra = true).forEach { storage ->
                        StorageRow(
                            storage = storage,
                            selected = false,
                            enabled = false,
                            onClick = {}
                        )
                    }
                }
            }
        }

        item {
            LabsCard {
                Text("Default save storage", color = p.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    "Used by Labs add and quick Save.",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                StorageSelector(
                    storages = storages,
                    selectedKey = state.effectiveDefaultStorage().key,
                    includeExtra = true,
                    onSelect = { vm.setDefaultStorage(it) }
                )
            }
        }

        item {
            LabsCard {
                Text("Transfer all", color = p.onSurface, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(
                        "Copy",
                        leading = AppIcons.Copy,
                        selected = transferMode == TransferMode.COPY,
                        onClick = { transferMode = TransferMode.COPY }
                    )
                    Pill(
                        "Move",
                        leading = AppIcons.Move,
                        selected = transferMode == TransferMode.MOVE,
                        onClick = { transferMode = TransferMode.MOVE }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("From", color = p.textDim, fontSize = 12.sp)
                FilterDropdown(
                    icon = AppIcons.Storage,
                    current = transferSourceKey,
                    options = storages.filter { it.available }.map { it.key },
                    labelOf = { key -> storages.firstOrNull { it.key == key }?.label ?: "Choose" },
                    countOf = { key -> storages.firstOrNull { it.key == key }?.count ?: 0 },
                    onSelect = { transferSourceKey = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("To", color = p.textDim, fontSize = 12.sp)
                FilterDropdown(
                    icon = AppIcons.Storage,
                    current = transferDestKey,
                    options = storages.filter { it.canWrite }.map { it.key },
                    labelOf = { key -> storages.firstOrNull { it.key == key }?.label ?: "Choose" },
                    countOf = { key -> storages.firstOrNull { it.key == key }?.count ?: 0 },
                    onSelect = { transferDestKey = it },
                    modifier = Modifier.fillMaxWidth()
                )
                val warning = transferDest?.let { storageWarning(it, transferMode) }
                if (!warning.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(warning, color = p.textDim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { transferConfirm = true },
                    enabled = transferSource != null && transferDest != null &&
                        transferSource.key != transferDest.key && transferCount > 0,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Text(
                        "${transferMode.label} $transferCount to ${transferDest?.label ?: ""}",
                        color = Color.White
                    )
                }
            }
        }

        item {
            LabsCard {
                Text("Merge duplicates", color = p.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    "Select 2+ storages. Removed copies go to Trash.",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    storagesWithPlaceholders(storages, includeExtra = true).forEach { storage ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.surfaceHi)
                                .then(
                                    if (storage.available) {
                                        Modifier.clickable {
                                            selectedMergeKeys =
                                                if (storage.key in selectedMergeKeys) {
                                                    selectedMergeKeys - storage.key
                                                } else {
                                                    selectedMergeKeys + storage.key
                                                }
                                        }
                                    } else Modifier
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = storage.key in selectedMergeKeys,
                                onCheckedChange = if (storage.available) {
                                    { checked ->
                                        selectedMergeKeys = if (checked) {
                                            selectedMergeKeys + storage.key
                                        } else {
                                            selectedMergeKeys - storage.key
                                        }
                                    }
                                } else null
                            )
                            Icon(
                                storageIcon(storage.kind), null,
                                tint = if (storage.available) p.accentSoft else p.textDim,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                storage.label,
                                color = if (storage.available) p.onSurface else p.textDim,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            CountBadge(storage.count)
                        }
                        val reason = storage.readOnlyReason
                        if (!reason.isNullOrBlank()) {
                            Text(reason, color = p.textDim, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(
                        "Same number",
                        selected = !mergeByName,
                        onClick = { mergeByName = false }
                    )
                    Pill(
                        "Similar name",
                        selected = mergeByName,
                        onClick = { mergeByName = true }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Keeper storage", color = p.textDim, fontSize = 12.sp)
                FilterDropdown(
                    icon = AppIcons.Bookmark,
                    current = keeperKey ?: "auto",
                    options = listOf("auto") + storages.filter { it.available }.map { it.key },
                    labelOf = { key ->
                        if (key == "auto") "Auto: Extra > Gmail > Phone > SIM"
                        else storages.firstOrNull { it.key == key }?.label ?: key
                    },
                    countOf = { key ->
                        if (key == "auto") previewGroups.size
                        else storages.firstOrNull { it.key == key }?.count ?: 0
                    },
                    onSelect = { keeperKey = if (it == "auto") null else it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (selectedMergeKeys.size < 2) {
                        "Select at least 2 storages."
                    } else {
                        "${previewGroups.size} duplicate group(s) found."
                    },
                    color = p.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                previewGroups.take(5).forEach { group ->
                    Text(
                        "• " + group.joinToString(" / ") {
                            "${it.snapshot.name} (${it.storage.label})"
                        },
                        color = p.textDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { mergeConfirm = true },
                    enabled = selectedMergeKeys.size >= 2 && previewGroups.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Text("Merge ${previewGroups.size} group(s)", color = Color.White)
                }
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }

    if (transferConfirm && transferSource != null && transferDest != null) {
        ConfirmDialog(
            title = "${transferMode.label} all?",
            message = buildString {
                append(
                    "${transferMode.label} $transferCount contact(s) from " +
                        "${transferSource.label} to ${transferDest.label}."
                )
                val warning = storageWarning(transferDest, transferMode)
                if (!warning.isNullOrBlank()) append("\n\n").append(warning)
                if (transferMode == TransferMode.MOVE) {
                    append(
                        "\n\nEach source is removed only after its destination " +
                            "save is verified. Duplicates already in destination are skipped."
                    )
                }
            },
            confirmLabel = transferMode.label,
            onConfirm = {
                vm.transferAll(transferSource, transferDest, transferMode)
            },
            onDismiss = { transferConfirm = false }
        )
    }

    if (mergeConfirm) {
        ConfirmDialog(
            title = "Merge duplicates?",
            message = "Merge ${previewGroups.size} group(s) across " +
                "${selectedMergeKeys.size} storages by " +
                (if (mergeByName) "similar name" else "same number") +
                ". Fields are preserved where the keeper storage supports them. " +
                "Removed copies go to Trash for 30 days. " +
                "If a keeper cannot be updated, its copies are not deleted.",
            confirmLabel = "Merge",
            onConfirm = {
                vm.advancedMerge(selectedMergeKeys, mergeByName, keeperKey)
            },
            onDismiss = { mergeConfirm = false }
        )
    }
}
