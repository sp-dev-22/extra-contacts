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
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.ContactIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Labs > T-Space: a staging area for contact copies. Originals are never
 * changed by staging, staged items are never auto-deleted, and Copy/Move
 * out touches only the staged item plus the chosen destination.
 */
@Composable
fun TSpaceSection(vm: AppViewModel, state: UiState) {
    val p = LocalPalette.current
    val visible = tSpaceVisibleList(state)
    val selectedItems = state.tSpace.filter { it.id in state.tSpaceSelection }
    // Actions work on the selection when there is one, otherwise on all
    // staged items. The count is always shown on the button/confirm.
    val actionItems = if (selectedItems.isNotEmpty()) selectedItems else state.tSpace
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

    val duplicateGroups = remember(state.tSpace, mergeByName) {
        TSpaceLogic.duplicateGroups(state.tSpace, mergeByName)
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
                    "Staging copies for sorting and merging. Saving here never " +
                        "changes the original contact, and nothing here is " +
                        "auto-deleted. Copy out keeps the staged item; Move out " +
                        "removes only the staged item after a verified save.",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                SearchField(
                    value = state.tSpaceQuery,
                    hint = "Search T-Space",
                    onValueChange = { vm.setTSpaceQuery(it) }
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "${state.tSpace.size} staged · ${selectedItems.size} selected" +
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
                        onClick = if (state.tSpace.isEmpty()) null else {
                            { clearConfirm = true }
                        }
                    )
                }
                if (actionItems.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Copy/Move will use $actionScopeLabel ${actionItems.size} item(s).",
                        color = p.textDim,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (state.tSpace.size >= 2) {
            item {
                LabsCard {
                    Text(
                        "Duplicates in T-Space",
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
                    if (state.tSpace.isEmpty()) "T-Space empty" else "No matches",
                    if (state.tSpace.isEmpty()) {
                        "Save contacts here from Extra/Phonebook actions, " +
                            "batch selection, or import a file."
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
                    onRemove = { vm.removeTSpaceItems(listOf(item.id)) }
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

    if (removeConfirm) {
        ConfirmDialog(
            title = "Remove from T-Space?",
            message = "${selectedItems.size} staged item(s) will be removed. " +
                "Original contacts are not touched.",
            confirmLabel = "Remove",
            onConfirm = { vm.removeTSpaceItems(selectedItems.map { it.id }) },
            onDismiss = { removeConfirm = false }
        )
    }
    if (clearConfirm) {
        ConfirmDialog(
            title = "Clear T-Space?",
            message = "All ${state.tSpace.size} staged item(s) will be removed. " +
                "Original contacts are not touched. There is no undo.",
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
                "T-Space by " +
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
    onRemove: () -> Unit
) {
    val p = LocalPalette.current
    val snapshot = item.snapshot
    Column(Modifier.fillMaxWidth().clickable { onToggle() }) {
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
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Staged ${LifeLimitMath.dateLabel(item.stagedAt)} · no auto-delete",
                    color = p.textDim,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Pill("Remove", leading = AppIcons.Delete, tint = p.red, onClick = onRemove)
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
    var pendingExport by remember { mutableStateOf<Pair<ExportFormat, Boolean>?>(null) }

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
                    vm.showMessage("Exported T-Space backup")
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
                            if (keepCategories) parsed.second else emptyList()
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
                "${state.tSpace.size} staged · ${state.tSpaceSelection.size} selected",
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
                            pendingExport = format to selectedOnly
                            exportLauncher.launch("t-space-contacts.${format.ext}")
                        }
                    })
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Import into T-Space", color = p.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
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
                "vCard, CSV or JSON. Imported contacts are staged only — " +
                    "nothing is added to Extra/Phonebook until you Copy/Move out. " +
                    "Turn Skip duplicates off to stage duplicates for merging.",
                color = p.textDim, fontSize = 11.sp
            )
        }
    }
}
