package com.spdev22.extracontacts.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.StorageKind
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.ContactIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    tint: Color? = null,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(p.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = tint ?: p.accentSoft, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = tint ?: p.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = p.textDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraActionsSheet(
    contact: ExtraContact,
    defaultLabel: String,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onWhatsapp: () -> Unit,
    onSms: () -> Unit,
    onShare: () -> Unit,
    onSaveDefault: () -> Unit,
    onSaveTSpace: () -> Unit,
    tSpaceSubtitle: String = "Staging copy · original stays",
    onCopyTo: () -> Unit,
    onMoveTo: () -> Unit,
    onLifeLimit: () -> Unit,
    onEdit: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(contact.name, color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("${contact.phone} · Extra", color = p.textDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            SheetAction(AppIcons.Call, "Call") { onCall(); onDismiss() }
            SheetAction(AppIcons.Whatsapp, "WhatsApp") { onWhatsapp(); onDismiss() }
            SheetAction(AppIcons.Sms, "Message") { onSms(); onDismiss() }
            SheetAction(AppIcons.Share, "Share") { onShare(); onDismiss() }
            SheetAction(AppIcons.Bookmark, "Save to $defaultLabel") { onSaveDefault(); onDismiss() }
            SheetAction(
                AppIcons.Labs, "Save to T-Space",
                subtitle = tSpaceSubtitle
            ) { onSaveTSpace(); onDismiss() }
            SheetAction(AppIcons.Copy, "Copy to…") { onCopyTo() }
            SheetAction(AppIcons.Move, "Move to…") { onMoveTo() }
            SheetAction(AppIcons.Clock, "LifeLimit", tint = p.red) { onLifeLimit() }
            SheetAction(AppIcons.Edit, "Edit") { onEdit(); onDismiss() }
            SheetAction(if (contact.pinned) AppIcons.PinOff else AppIcons.Pin, if (contact.pinned) "Unpin" else "Pin") { onPin(); onDismiss() }
            SheetAction(AppIcons.Delete, "Delete", tint = p.red, subtitle = "Moves to Trash") { onDelete(); onDismiss() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceActionsSheet(
    contact: DeviceContact,
    defaultLabel: String,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onWhatsapp: () -> Unit,
    onSms: () -> Unit,
    onSaveDefault: () -> Unit,
    onSaveTSpace: () -> Unit,
    tSpaceSubtitle: String = "Staging copy · original stays",
    onCopyTo: () -> Unit,
    onMoveTo: () -> Unit,
    onLifeLimit: () -> Unit,
    onCategories: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(contact.name, color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("${contact.phone} · ${contact.storage.label}", color = p.textDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (contact.categories.isNotEmpty()) {
                Text(
                    contact.categories.joinToString(", "),
                    color = p.purple, fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            SheetAction(AppIcons.Call, "Call") { onCall(); onDismiss() }
            SheetAction(AppIcons.Whatsapp, "WhatsApp") { onWhatsapp(); onDismiss() }
            SheetAction(AppIcons.Sms, "Message") { onSms(); onDismiss() }
            SheetAction(AppIcons.Bookmark, "Save to $defaultLabel") { onSaveDefault(); onDismiss() }
            SheetAction(
                AppIcons.Labs, "Save to T-Space",
                subtitle = tSpaceSubtitle
            ) { onSaveTSpace(); onDismiss() }
            SheetAction(AppIcons.Copy, "Copy to…") { onCopyTo() }
            SheetAction(AppIcons.Move, "Move to…") { onMoveTo() }
            SheetAction(AppIcons.Clock, "LifeLimit", tint = p.red) { onLifeLimit() }
            SheetAction(
                AppIcons.Tag,
                "Categories",
                subtitle = if (contact.categories.isEmpty()) {
                    "Create new or choose existing"
                } else {
                    contact.categories.joinToString(", ")
                }
            ) { onCategories() }
            SheetAction(AppIcons.Open, "Open") { onOpen(); onDismiss() }
            SheetAction(AppIcons.Edit, "Edit") { onEdit(); onDismiss() }
            SheetAction(AppIcons.Share, "Share") { onShare(); onDismiss() }
            SheetAction(AppIcons.Delete, "Delete", tint = p.red, subtitle = "This copy moves to Trash") { onDelete(); onDismiss() }
        }
    }
}

/** Actual Phonebook storages, counts, visibility and filter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoresSheet(
    storages: List<ContactStorage>,
    hiddenKeys: Set<String>,
    hiddenKinds: Set<StorageKind>,
    activeKey: String?,
    onSelect: (String?) -> Unit,
    onToggleStorage: (ContactStorage) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val phonebook = storages.filter { !it.isExtra }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp)
        ) {
            Text("Storages", color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap a storage to filter. Eye hides it; nothing is deleted.",
                color = p.textDim, fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (activeKey == null) p.accentDim else p.surface)
                    .clickable { onSelect(null); onDismiss() }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(AppIcons.Storage, null, tint = p.accentSoft, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("All", color = p.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                CountBadge(phonebook.sumOf { it.count })
                if (activeKey == null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(AppIcons.Check, null, tint = p.accent, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            storagesWithPlaceholders(phonebook, includeExtra = false).forEach { storage ->
                val hidden = storage.key in hiddenKeys || storage.kind in hiddenKinds
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (activeKey == storage.key) p.accentDim else p.surface)
                        .then(
                            if (storage.available) {
                                Modifier.clickable { onSelect(storage.key); onDismiss() }
                            } else Modifier
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        storageIcon(storage.kind), null,
                        tint = if (storage.available) p.accentSoft else p.textDim,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            storage.label,
                            color = if (hidden || !storage.available) p.textDim else p.onSurface,
                            fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val sub = storage.readOnlyReason
                        if (!sub.isNullOrBlank()) {
                            Text(sub, color = p.textDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    CountBadge(storage.count)
                    if (storage.available) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape)
                                .clickable { onToggleStorage(storage) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (hidden) AppIcons.VisibilityOff else AppIcons.Visibility,
                                contentDescription = if (hidden) "Show" else "Hide",
                                tint = if (hidden) p.red else p.accentSoft,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

data class ImportExportScope(val key: String?, val label: String, val count: Int)

/** Separate import/export for one side only: Extra or Phonebook. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportExportSheet(
    title: String,
    totalContacts: Int,
    filePrefix: String,
    exportScopes: List<ImportExportScope>,
    exportText: (ExportFormat, String?) -> String,
    importDestinations: List<ContactStorage>,
    initialDestinationKey: String?,
    onImport: (
        contacts: List<ExtraContact>,
        skipDuplicates: Boolean,
        asCategories: Boolean,
        destinationKey: String?
    ) -> Unit,
    onExported: () -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var skipDuplicates by remember { mutableStateOf(true) }
    var asCategories by remember { mutableStateOf(true) }
    var exportScopeKey by remember(exportScopes) { mutableStateOf(exportScopes.firstOrNull()?.key) }
    var destinationKey by remember(importDestinations, initialDestinationKey) {
        mutableStateOf(
            importDestinations.firstOrNull { it.key == initialDestinationKey }?.key
                ?: importDestinations.firstOrNull { it.canWrite }?.key
        )
    }
    var pendingExport by remember { mutableStateOf<ExportFormat?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val format = pendingExport
        pendingExport = null
        if (uri != null && format != null) {
            working = true
            val chosenScope = exportScopeKey
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = exportText(format, chosenScope)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(text.toByteArray(Charsets.UTF_8))
                        } ?: error("Could not open file")
                    }.isSuccess
                }
                working = false
                if (ok) onExported() else onMessage("Export failed — try another location")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            working = true
            val destination = destinationKey
            scope.launch {
                val parsed = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("Could not read file")
                        val name = uri.lastPathSegment.orEmpty().lowercase()
                        when {
                            name.endsWith(".csv") -> ContactIO.parseCsv(text)
                            name.endsWith(".json") -> ContactIO.parseJson(text)
                            else -> ContactIO.parseVCard(text)
                        }
                    }.getOrNull()
                }
                working = false
                when {
                    parsed == null -> onMessage("Could not read that file")
                    parsed.isEmpty() -> onMessage("No contacts found in that file")
                    else -> onImport(parsed, skipDuplicates, asCategories, destination)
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
            Text(title, color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("$totalContacts contacts", color = p.textDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            Text("Export", color = p.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (exportScopes.size > 1) {
                val activeScope = exportScopes.firstOrNull { it.key == exportScopeKey }
                    ?: exportScopes.first()
                FilterDropdown(
                    icon = AppIcons.Storage,
                    current = exportScopeKey ?: "all",
                    options = exportScopes.map { it.key ?: "all" },
                    labelOf = { key ->
                        exportScopes.firstOrNull { (it.key ?: "all") == key }?.label ?: "All"
                    },
                    countOf = { key ->
                        exportScopes.firstOrNull { (it.key ?: "all") == key }?.count ?: 0
                    },
                    onSelect = { key ->
                        exportScopeKey = exportScopes.firstOrNull {
                            (it.key ?: "all") == key
                        }?.key
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { format ->
                    Pill(format.label, leading = AppIcons.Download, onClick = {
                        if (!working) {
                            pendingExport = format
                            exportLauncher.launch("$filePrefix.${format.ext}")
                        }
                    })
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Import", color = p.textDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (importDestinations.isNotEmpty()) {
                Text("Save to", color = p.textDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                StorageSelector(
                    storages = importDestinations,
                    selectedKey = destinationKey,
                    includeExtra = importDestinations.any { it.isExtra },
                    onSelect = { destinationKey = it.key }
                )
                val destination = importDestinations.firstOrNull { it.key == destinationKey }
                val warning = destination?.let { storageWarning(it) }
                if (!warning.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(warning, color = p.textDim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
            Pill(
                "Skip duplicates",
                selected = skipDuplicates,
                leading = if (skipDuplicates) AppIcons.Check else null,
                onClick = { skipDuplicates = !skipDuplicates }
            )
            Spacer(Modifier.height(8.dp))
            Pill(
                "Groups as tags",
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
                enabled = !working && destinationKey != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
            ) {
                Icon(AppIcons.Upload, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (working) "Working…" else "Choose file", color = Color.White)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "vCard, CSV or JSON. Imported LifeLimit times are restored.",
                color = p.textDim, fontSize = 11.sp
            )
        }
    }
}
