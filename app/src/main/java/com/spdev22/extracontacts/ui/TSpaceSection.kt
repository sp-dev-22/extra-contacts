package com.spdev22.extracontacts.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.data.TSpaceItem
import com.spdev22.extracontacts.data.TSpaceLogic
import com.spdev22.extracontacts.data.TSpaceOriginalState
import com.spdev22.extracontacts.data.TSpaceSpace
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.ContactIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Labs > T-Space: named staging spaces for contact copies. Originals are
 * never changed by staging or by editing a staged copy, staged items are
 * never auto-deleted, and Copy/Move out touches only the staged item plus
 * the chosen destination. Every action here is scoped to the selected space.
 */
@Composable
fun TSpaceSection(vm: AppViewModel, state: UiState) {
    val p = LocalPalette.current
    val space = selectedTSpace(state)
    val spaceName = space?.name ?: "Main"
    val currentItems = currentTSpaceItems(state)
    val visible = tSpaceVisibleList(state)
    val selectedItems = currentItems.filter { it.id in state.tSpaceSelection }
    // Actions work on the selection when there is one, otherwise on all
    // staged items in this space. The count is always shown on the button.
    val actionItems = if (selectedItems.isNotEmpty()) selectedItems else currentItems
    val actionScopeLabel = if (selectedItems.isNotEmpty()) "selected" else "all"

    var mergeByName by remember { mutableStateOf(false) }
    var showFileSheet by remember { mutableStateOf(false) }
    var chooserMode by remember { mutableStateOf<TransferMode?>(null) }
    var pendingTransfer by remember {
        mutableStateOf<Pair<TransferMode, ContactStorage>?>(null)
    }
    var clearConfirm by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    var mergeAllConfirm by remember { mutableStateOf(false) }
    var mergeGroupConfirm by remember { mutableStateOf<List<TSpaceItem>?>(null) }
    var editingItem by remember { mutableStateOf<TSpaceItem?>(null) }
    var showCreateSpace by remember { mutableStateOf(false) }
    var renameSpace by remember { mutableStateOf<TSpaceSpace?>(null) }
    var deleteSpaceConfirm by remember { mutableStateOf<TSpaceSpace?>(null) }
    var spaceTransferMove by remember { mutableStateOf<Boolean?>(null) }
    var pendingSpaceTransfer by remember {
        mutableStateOf<Pair<Boolean, TSpaceSpace>?>(null)
    }
    var deleteOriginalConfirm by remember { mutableStateOf<TSpaceItem?>(null) }
    var replaceOriginalConfirm by remember { mutableStateOf<TSpaceItem?>(null) }
    var batchDeleteOriginalsConfirm by remember { mutableStateOf(false) }
    var batchReplaceOriginalsConfirm by remember { mutableStateOf(false) }

    val duplicateGroups = remember(currentItems, mergeByName) {
        TSpaceLogic.duplicateGroups(currentItems, mergeByName)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            LabsCard {
                Text(
                    "Temporary Space",
                    color = p.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    "Named staging spaces for sorting, editing and merging " +
                        "copies. Saving or editing here never changes the " +
                        "original contact, and nothing here is auto-deleted. " +
                        "Tap a staged contact to edit its copy. Export or " +
                        "Copy out marks it Saved and unlocks Delete " +
                        "original; Replace original writes the staged copy " +
                        "back over the original (old copy goes to Trash).",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.tSpaces.forEach { candidate ->
                        Pill(
                            "${candidate.name} ${candidate.itemCount}",
                            leading = AppIcons.Labs,
                            selected = candidate.id == space?.id,
                            onClick = { vm.selectTSpace(candidate.id) }
                        )
                    }
                    Pill(
                        "New space",
                        leading = AppIcons.Add,
                        tint = p.accent,
                        onClick = { showCreateSpace = true }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pill(
                        "Rename \"$spaceName\"",
                        leading = AppIcons.Edit,
                        onClick = if (space == null) null else {
                            { renameSpace = space }
                        }
                    )
                    Pill(
                        "Delete space",
                        leading = AppIcons.Delete,
                        tint = p.red,
                        onClick = if (space == null || state.tSpaces.size <= 1) {
                            null
                        } else {
                            { deleteSpaceConfirm = space }
                        }
                    )
                    if (state.tSpaces.size <= 1) {
                        Text(
                            "Create another space to organise separately.",
                            color = p.textDim,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SearchField(
                    value = state.tSpaceQuery,
                    hint = "Search \"$spaceName\"",
                    onValueChange = { vm.setTSpaceQuery(it) }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "${currentItems.size} staged in \"$spaceName\" · " +
                        "${selectedItems.size} selected" +
                        if (state.tSpaceQuery.isNotBlank()) {
                            " · ${visible.size} matching search"
                        } else {
                            ""
                        },
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Pill(
                        "Select all",
                        leading = AppIcons.SelectAll,
                        onClick = if (visible.isEmpty()) null else {
                            { vm.selectAllVisibleTSpace() }
                        }
                    )
                    Pill(
                        "Clear selection",
                        leading = AppIcons.Close,
                        onClick = if (selectedItems.isEmpty()) null else {
                            { vm.clearTSpaceSelection() }
                        }
                    )
                    Pill(
                        "Import / Export",
                        leading = AppIcons.ImportExport,
                        tint = p.accent,
                        onClick = { showFileSheet = true }
                    )
                    Pill(
                        "Copy ${actionItems.size} to…",
                        leading = AppIcons.Copy,
                        onClick = if (actionItems.isEmpty()) null else {
                            { chooserMode = TransferMode.COPY }
                        }
                    )
                    Pill(
                        "Move ${actionItems.size} to…",
                        leading = AppIcons.Move,
                        onClick = if (actionItems.isEmpty()) null else {
                            { chooserMode = TransferMode.MOVE }
                        }
                    )
                    Pill(
                        "Copy selected to space…",
                        leading = AppIcons.Copy,
                        onClick = if (selectedItems.isEmpty() ||
                            state.tSpaces.size <= 1
                        ) {
                            null
                        } else {
                            { spaceTransferMove = false }
                        }
                    )
                    Pill(
                        "Move selected to space…",
                        leading = AppIcons.Move,
                        onClick = if (selectedItems.isEmpty() ||
                            state.tSpaces.size <= 1
                        ) {
                            null
                        } else {
                            { spaceTransferMove = true }
                        }
                    )
                    Pill(
                        "Remove ${selectedItems.size}",
                        leading = AppIcons.Delete,
                        tint = p.red,
                        onClick = if (selectedItems.isEmpty()) null else {
                            { removeConfirm = true }
                        }
                    )
                    Pill(
                        "Clear all",
                        leading = AppIcons.Delete,
                        tint = p.red,
                        onClick = if (currentItems.isEmpty()) null else {
                            { clearConfirm = true }
                        }
                    )
                    val deletableOriginals = selectedItems
                        .count { TSpaceLogic.canDeleteOriginal(it) }
                    Pill(
                        "Delete originals $deletableOriginals",
                        leading = AppIcons.Delete,
                        tint = if (deletableOriginals > 0) p.red else p.textDim,
                        onClick = if (deletableOriginals == 0) null else {
                            { batchDeleteOriginalsConfirm = true }
                        }
                    )
                    val replaceableOriginals = selectedItems
                        .count { TSpaceLogic.canReplaceOriginal(it) }
                    Pill(
                        "Replace originals $replaceableOriginals",
                        leading = AppIcons.Edit,
                        tint = if (replaceableOriginals > 0) {
                            p.accent
                        } else {
                            p.textDim
                        },
                        onClick = if (replaceableOriginals == 0) null else {
                            { batchReplaceOriginalsConfirm = true }
                        }
                    )
                }
                if (actionItems.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Copy/Move out will use $actionScopeLabel " +
                            "${actionItems.size} item(s) from \"$spaceName\".",
                        color = p.textDim,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (currentItems.size >= 2) {
            item {
                LabsCard {
                    Text(
                        "Duplicates in \"$spaceName\"",
                        color = p.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        "Merging keeps one staged keeper with all numbers, " +
                            "emails, categories and notes combined. Original " +
                            "contacts are not touched.",
                        color = p.textDim,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (duplicateGroups.isEmpty()) {
                            "No duplicate groups found."
                        } else {
                            "${duplicateGroups.size} duplicate group(s), " +
                                "${duplicateGroups.sumOf { it.size }} staged copies."
                        },
                        color = p.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    duplicateGroups.take(10).forEach { group ->
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "• " + group.joinToString(" / ") {
                                    "${it.snapshot.name} (${it.sourceLabel})"
                                },
                                color = p.textDim,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            Pill("Merge", leading = AppIcons.Copy, tint = p.accent, onClick = {
                                mergeGroupConfirm = group
                            })
                        }
                    }
                    if (duplicateGroups.size > 10) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "+ ${duplicateGroups.size - 10} more group(s) — " +
                                "Merge all covers every group.",
                            color = p.textDim,
                            fontSize = 11.sp
                        )
                    }
                    if (duplicateGroups.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { mergeAllConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                        ) {
                            Text(
                                "Merge all ${duplicateGroups.size} group(s)",
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item {
                EmptyState(
                    AppIcons.Labs,
                    if (currentItems.isEmpty()) "\"$spaceName\" empty" else "No matches",
                    if (currentItems.isEmpty()) {
                        "Save contacts here from Extra/Phonebook actions, " +
                            "batch selection, or import a file. " +
                            "Then tap a staged contact to edit its copy."
                    } else {
                        "Try a different search."
                    }
                )
            }
        } else {
            items(visible, key = { it.id }) { item ->
                TSpaceCard(
                    item = item,
                    selected = item.id in state.tSpaceSelection,
                    onToggle = { vm.toggleTSpaceSelection(item.id) },
                    onEdit = { editingItem = item },
                    onRemove = { vm.removeTSpaceItems(listOf(item.id)) },
                    onDeleteOriginal = { deleteOriginalConfirm = item },
                    onReplaceOriginal = { replaceOriginalConfirm = item }
                )
            }
        }
        item { Spacer(Modifier.height(84.dp)) }
    }

    if (showFileSheet) {
        TSpaceFileSheet(
            vm = vm,
            state = state,
            onDismiss = { showFileSheet = false }
        )
    }

    editingItem?.let { item ->
        // Freshest copy from state, so reopening shows saved edits.
        val current = state.tSpace.firstOrNull { it.id == item.id } ?: item
        TSpaceEditDialog(
            item = current,
            spaceName = state.tSpaces
                .firstOrNull { it.id == current.spaceId }?.name ?: spaceName,
            allCategories = state.tags,
            onAddCategory = { vm.addTag(it) },
            onSave = { edited -> vm.editTSpaceItem(current, edited) },
            onDismiss = { editingItem = null }
        )
    }

    if (showCreateSpace) {
        TSpaceSpaceNameDialog(
            title = "New T-Space",
            initialName = "",
            existingSpaces = state.tSpaces,
            confirmLabel = "Create",
            onSave = { vm.createTSpaceSpace(it) },
            onDismiss = { showCreateSpace = false }
        )
    }

    renameSpace?.let { target ->
        TSpaceSpaceNameDialog(
            title = "Rename T-Space",
            initialName = target.name,
            existingSpaces = state.tSpaces,
            excludeSpaceId = target.id,
            confirmLabel = "Rename",
            onSave = { vm.renameTSpaceSpace(target.id, it) },
            onDismiss = { renameSpace = null }
        )
    }

    deleteSpaceConfirm?.let { target ->
        ConfirmDialog(
            title = "Delete T-Space \"${target.name}\"?",
            message = "This deletes the space and its ${target.itemCount} " +
                "staged copy/copies. Original contacts are not touched. " +
                "There is no undo.",
            confirmLabel = "Delete space",
            onConfirm = { vm.deleteTSpaceSpace(target.id) },
            onDismiss = { deleteSpaceConfirm = null }
        )
    }

    val transferMove = spaceTransferMove
    if (transferMove != null) {
        TSpaceChooserSheet(
            title = if (transferMove) {
                "Move ${selectedItems.size} to space"
            } else {
                "Copy ${selectedItems.size} to space"
            },
            subtitle = "From \"$spaceName\". Exact duplicates already in " +
                "the destination space are skipped and reported.",
            spaces = state.tSpaces.filter { it.id != space?.id },
            selectedSpaceId = null,
            onChoose = { destination ->
                pendingSpaceTransfer = transferMove to destination
            },
            onDismiss = { spaceTransferMove = null }
        )
    }

    pendingSpaceTransfer?.let { (move, destination) ->
        ConfirmDialog(
            title = if (move) "Move to \"${destination.name}\"?" else {
                "Copy to \"${destination.name}\"?"
            },
            message = buildString {
                append(
                    "${if (move) "Move" else "Copy"} ${selectedItems.size} " +
                        "staged item(s) from \"$spaceName\" to " +
                        "\"${destination.name}\"."
                )
                append(
                    "\n\nExact duplicates already in \"${destination.name}\" " +
                        "are skipped" +
                        if (move) " and stay in \"$spaceName\"." else "."
                )
                append("\n\nOriginal contacts are not touched.")
            },
            confirmLabel = if (move) "Move" else "Copy",
            confirmTint = p.accent,
            onConfirm = {
                vm.transferTSpaceToSpace(selectedItems, destination.id, move)
            },
            onDismiss = { pendingSpaceTransfer = null }
        )
    }

    val mode = chooserMode
    if (mode != null) {
        DestinationChooserSheet(
            mode = mode,
            count = actionItems.size,
            storages = state.storages,
            sourceKey = null,
            onChoose = { destination -> pendingTransfer = mode to destination },
            onDismiss = { chooserMode = null }
        )
    }

    val pending = pendingTransfer
    if (pending != null) {
        val (transferMode, destination) = pending
        val warning = storageWarning(destination, transferMode)
        val hasFutureLifeLimit = actionItems.any {
            it.snapshot.lifeLimitAt > System.currentTimeMillis()
        }
        ConfirmDialog(
            title = "${transferMode.label} from T-Space?",
            message = buildString {
                append(
                    "${transferMode.label} $actionScopeLabel ${actionItems.size} " +
                        "staged contact(s) to ${destination.label}."
                )
                append(
                    if (transferMode == TransferMode.COPY) {
                        "\n\nStaged items stay in T-Space. Original contacts are unchanged."
                    } else {
                        "\n\nEach staged item is removed only after its " +
                            "destination save is verified. Original contacts " +
                            "the copies came from are unchanged."
                    }
                )
                append(
                    "\n\nA number already in ${destination.label} is skipped " +
                        "and its staged item is kept."
                )
                if (transferMode == TransferMode.MOVE && hasFutureLifeLimit) {
                    append(
                        "\n\nLifeLimit times in these snapshots will start " +
                            "for the new ${destination.label} copies."
                    )
                }
                if (!warning.isNullOrBlank()) append("\n\n").append(warning)
            },
            confirmLabel = transferMode.label,
            confirmTint = p.accent,
            onConfirm = { vm.transferTSpace(actionItems, destination, transferMode) },
            onDismiss = { pendingTransfer = null }
        )
    }

    deleteOriginalConfirm?.let { target ->
        ConfirmDialog(
            title = "Delete original?",
            message = "Delete the original \"${target.snapshot.name}\" " +
                "(${target.sourceLabel})? It goes to Trash, so it stays " +
                "recoverable for 30 days. The staged copy in " +
                "\"$spaceName\" stays.",
            confirmLabel = "Delete original",
            onConfirm = { vm.deleteTSpaceOriginals(listOf(target)) },
            onDismiss = { deleteOriginalConfirm = null }
        )
    }
    replaceOriginalConfirm?.let { target ->
        ConfirmDialog(
            title = "Replace original?",
            message = "Write this staged copy back over the original " +
                "\"${target.snapshot.name}\" (${target.sourceLabel})? " +
                "The current original is saved to Trash first, so the " +
                "old data stays recoverable.",
            confirmLabel = "Replace original",
            confirmTint = p.accent,
            onConfirm = { vm.replaceTSpaceOriginals(listOf(target)) },
            onDismiss = { replaceOriginalConfirm = null }
        )
    }
    if (batchDeleteOriginalsConfirm) {
        val eligible = selectedItems.filter {
            TSpaceLogic.canDeleteOriginal(it)
        }
        ConfirmDialog(
            title = "Delete ${eligible.size} original(s)?",
            message = "Delete the originals of ${eligible.size} selected " +
                "Saved item(s)? They go to Trash (recoverable for " +
                "30 days). Staged copies stay in \"$spaceName\"." +
                if (eligible.size < selectedItems.size) {
                    "\n\n${selectedItems.size - eligible.size} selected " +
                        "item(s) are skipped: not Saved yet, no original, " +
                        "or original already deleted."
                } else {
                    ""
                },
            confirmLabel = "Delete originals",
            onConfirm = { vm.deleteTSpaceOriginals(eligible) },
            onDismiss = { batchDeleteOriginalsConfirm = false }
        )
    }
    if (batchReplaceOriginalsConfirm) {
        val eligible = selectedItems.filter {
            TSpaceLogic.canReplaceOriginal(it)
        }
        ConfirmDialog(
            title = "Replace ${eligible.size} original(s)?",
            message = "Write ${eligible.size} selected staged copy/copies " +
                "back over their originals? Each current original is " +
                "saved to Trash first, so old data stays recoverable." +
                if (eligible.size < selectedItems.size) {
                    "\n\n${selectedItems.size - eligible.size} selected " +
                        "item(s) are skipped: no original or original " +
                        "already deleted."
                } else {
                    ""
                },
            confirmLabel = "Replace originals",
            confirmTint = p.accent,
            onConfirm = { vm.replaceTSpaceOriginals(eligible) },
            onDismiss = { batchReplaceOriginalsConfirm = false }
        )
    }

    if (removeConfirm) {
        ConfirmDialog(
            title = "Remove from T-Space?",
            message = "${selectedItems.size} staged item(s) will be removed " +
                "from \"$spaceName\". Original contacts are not touched.",
            confirmLabel = "Remove",
            onConfirm = { vm.removeTSpaceItems(selectedItems.map { it.id }) },
            onDismiss = { removeConfirm = false }
        )
    }
    if (clearConfirm) {
        ConfirmDialog(
            title = "Clear \"$spaceName\"?",
            message = "All ${currentItems.size} staged item(s) in " +
                "\"$spaceName\" will be removed. Other spaces and original " +
                "contacts are not touched. There is no undo.",
            confirmLabel = "Clear all",
            onConfirm = { vm.clearTSpace() },
            onDismiss = { clearConfirm = false }
        )
    }
    val groupToMerge = mergeGroupConfirm
    if (groupToMerge != null) {
        ConfirmDialog(
            title = "Merge T-Space copies?",
            message = "Merge ${groupToMerge.size} staged copies (" +
                groupToMerge.joinToString(", ") { it.snapshot.name } +
                ") into one keeper with all fields combined. " +
                "Original contacts are not touched.",
            confirmLabel = "Merge",
            confirmTint = p.accent,
            onConfirm = { vm.mergeTSpaceGroup(groupToMerge) },
            onDismiss = { mergeGroupConfirm = null }
        )
    }
    if (mergeAllConfirm) {
        ConfirmDialog(
            title = "Merge all duplicates?",
            message = "Merge ${duplicateGroups.size} duplicate group(s) in " +
                "\"$spaceName\" by " +
                (if (mergeByName) "similar name" else "same number") +
                ". Each keeper keeps the combined numbers, emails, " +
                "categories and notes. Original contacts are not touched.",
            confirmLabel = "Merge all",
            confirmTint = p.accent,
            onConfirm = { vm.mergeAllTSpaceDuplicates(mergeByName) },
            onDismiss = { mergeAllConfirm = false }
        )
    }
}

@Composable
private fun TSpaceCard(
    item: TSpaceItem,
    selected: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onDeleteOriginal: () -> Unit,
    onReplaceOriginal: () -> Unit
) {
    val p = LocalPalette.current
    val snapshot = item.snapshot
    Column(Modifier.fillMaxWidth().clickable { onEdit() }) {
        LabsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() })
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
                        snapshot.phones.joinToString(", ").ifBlank { "No number" },
                        color = p.textDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (snapshot.emails.isNotEmpty()) {
                        Text(
                            snapshot.emails.joinToString(", "),
                            color = p.textDim,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Pill(
                    if (snapshot.kind == ContactKind.EXTRA) "Extra" else "Phonebook",
                    tint = p.blue
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Pill("From ${item.sourceLabel}", leading = AppIcons.Storage, tint = p.blue)
                if (item.isSecured) {
                    Pill("Saved", leading = AppIcons.Check, tint = p.accent)
                }
                when (item.originalState) {
                    TSpaceOriginalState.DELETED ->
                        Pill("Original deleted", tint = p.red)
                    TSpaceOriginalState.REPLACED ->
                        Pill("Original replaced", tint = p.accent)
                    TSpaceOriginalState.NONE -> Unit
                }
                snapshot.tags.forEach { category ->
                    Pill(category, leading = AppIcons.Tag, tint = p.purple)
                }
                if (snapshot.lifeLimitAt > 0L) {
                    Pill(
                        "LifeLimit ${LifeLimitMath.dateLabel(snapshot.lifeLimitAt)}",
                        leading = AppIcons.Clock,
                        tint = p.red
                    )
                }
                if (snapshot.birthday.isNotBlank()) {
                    Pill("Birthday ${snapshot.birthday}", tint = p.textDim)
                }
                if (snapshot.pinned) {
                    Pill("Pinned", leading = AppIcons.Pin, tint = p.accent)
                }
                if (snapshot.organization.isNotBlank()) {
                    Pill(snapshot.organization, tint = p.textDim)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Staged ${LifeLimitMath.dateLabel(item.stagedAt)} · " +
                        "tap to edit copy",
                    color = p.textDim,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Pill(
                    "Edit",
                    leading = AppIcons.Edit,
                    tint = p.accent,
                    onClick = onEdit
                )
                Spacer(Modifier.width(6.dp))
                Pill("Remove", leading = AppIcons.Delete, tint = p.red, onClick = onRemove)
            }
            Spacer(Modifier.height(6.dp))
            val deleteReason = TSpaceLogic.deleteOriginalBlockReason(item)
            val replaceReason = TSpaceLogic.replaceOriginalBlockReason(item)
            Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Pill(
                    "Delete original",
                    leading = AppIcons.Delete,
                    tint = if (deleteReason == null) p.red else p.textDim,
                    onClick = if (deleteReason == null) onDeleteOriginal else null
                )
                Pill(
                    "Replace original",
                    leading = AppIcons.Edit,
                    tint = if (replaceReason == null) p.accent else p.textDim,
                    onClick = if (replaceReason == null) {
                        onReplaceOriginal
                    } else {
                        null
                    }
                )
                val reason = deleteReason ?: replaceReason
                if (reason != null) {
                    Text(reason, color = p.textDim, fontSize = 11.sp)
                }
            }
        }
    }
}

/** Import a file into T-Space, or export staged items as a backup file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TSpaceFileSheet(
    vm: AppViewModel,
    state: UiState,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var skipDuplicates by remember { mutableStateOf(true) }
    var asCategories by remember { mutableStateOf(true) }
    var selectedOnly by remember {
        mutableStateOf(state.tSpaceSelection.isNotEmpty())
    }
    var pendingExport by remember {
        mutableStateOf<Triple<ExportFormat, Boolean, List<Long>>?>(null)
    }
    val currentSpace = selectedTSpace(state)
    val currentItems = currentTSpaceItems(state)
    var importSpaceId by remember(state.selectedTSpaceId) {
        mutableStateOf(state.selectedTSpaceId)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            working = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = vm.exportTSpaceText(pending.first, pending.second)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(text.toByteArray(Charsets.UTF_8))
                        } ?: error("Could not open file")
                    }.isSuccess
                }
                working = false
                if (ok) {
                    vm.markBackupDone()
                    // Exported = secured: unlocks Delete original for
                    // exactly the items written to this backup file.
                    vm.markTSpaceExported(pending.third)
                    vm.showMessage("Exported T-Space backup · items marked Saved")
                    onDismiss()
                } else {
                    vm.showMessage("Export failed — try another location")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            working = true
            val skip = skipDuplicates
            val keepCategories = asCategories
            val destinationSpaceId = importSpaceId
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("Could not read file")
                        val name = uri.lastPathSegment.orEmpty()
                        ContactIO.parse(name, text) to ContactIO.parseCategories(text)
                    }.getOrNull()
                }
                working = false
                when {
                    parsed == null -> vm.showMessage("Could not read that file")
                    parsed.first.isEmpty() ->
                        vm.showMessage("No contacts found in that file")
                    else -> {
                        val contacts = if (keepCategories) {
                            parsed.first
                        } else {
                            parsed.first.map { it.copy(tags = emptyList()) }
                        }
                        vm.importToTSpace(
                            contacts,
                            skip,
                            if (keepCategories) parsed.second else emptyList(),
                            destinationSpaceId
                        )
                        onDismiss()
                    }
                }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text(
                "T-Space import / export",
                color = p.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                "${currentItems.size} staged in \"${currentSpace?.name ?: "Main"}\" · " +
                    "${state.tSpaceSelection.size} selected",
                color = p.textDim,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(14.dp))
            Text("Export backup file", color = p.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(
                    "All ${vm.tSpaceExportCount(false)}",
                    selected = !selectedOnly,
                    onClick = { selectedOnly = false }
                )
                Pill(
                    "Selected ${vm.tSpaceExportCount(true)}",
                    selected = selectedOnly,
                    onClick = if (state.tSpaceSelection.isEmpty()) null else {
                        { selectedOnly = true }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { format ->
                    Pill(format.label, leading = AppIcons.Download, onClick = {
                        if (!working && vm.tSpaceExportCount(selectedOnly) > 0) {
                            val exportIds = if (selectedOnly) {
                                currentItems
                                    .filter { it.id in state.tSpaceSelection }
                                    .map { it.id }
                            } else {
                                currentItems.map { it.id }
                            }
                            pendingExport = Triple(format, selectedOnly, exportIds)
                            exportLauncher.launch("t-space-contacts.${format.ext}")
                        }
                    })
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Import into T-Space", color = p.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Destination space", color = p.textDim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.tSpaces.forEach { candidate ->
                    Pill(
                        "${candidate.name} ${candidate.itemCount}",
                        leading = AppIcons.Labs,
                        selected = candidate.id == importSpaceId,
                        onClick = { importSpaceId = candidate.id }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Pill(
                "Skip duplicates",
                selected = skipDuplicates,
                leading = if (skipDuplicates) AppIcons.Check else null,
                onClick = { skipDuplicates = !skipDuplicates }
            )
            Spacer(Modifier.height(8.dp))
            Pill(
                "Groups as categories",
                selected = asCategories,
                leading = if (asCategories) AppIcons.Check else null,
                onClick = { asCategories = !asCategories }
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (!working) {
                        importLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                    }
                },
                enabled = !working,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
            ) {
                Icon(AppIcons.Upload, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (working) "Working…" else "Choose file", color = Color.White)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "vCard, CSV or JSON. Imported contacts are staged only in " +
                    "the chosen space — nothing is added to Extra/Phonebook " +
                    "until you Copy/Move out. Turn Skip duplicates off to " +
                    "stage duplicates for merging.",
                color = p.textDim, fontSize = 11.sp
            )
        }
    }
}

/**
 * Chooses a named T-Space destination (Save to T-Space, or copy/move
 * between spaces). Counts are shown so the destination is never a guess.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TSpaceChooserSheet(
    title: String,
    subtitle: String,
    spaces: List<TSpaceSpace>,
    selectedSpaceId: Long?,
    onChoose: (TSpaceSpace) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text(
                title,
                color = p.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(subtitle, color = p.textDim, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            if (spaces.isEmpty()) {
                Text("No T-Space available.", color = p.textDim, fontSize = 13.sp)
            }
            spaces.forEach { space ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onChoose(space); onDismiss() }
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AppIcons.Labs,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            space.name,
                            color = p.onSurface,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${space.itemCount} staged",
                            color = p.textDim,
                            fontSize = 12.sp
                        )
                    }
                    if (space.id == selectedSpaceId) {
                        Icon(
                            AppIcons.Check,
                            contentDescription = "Selected",
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
