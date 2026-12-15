package com.spdev22.extracontacts.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.ContactSource
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.ThemeMode
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.ContactIO
import com.spdev22.extracontacts.util.PhoneUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun SheetAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = p.onSurface, fontSize = 16.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraActionsSheet(
    contact: ExtraContact,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onWhatsapp: () -> Unit,
    onSms: () -> Unit,
    onShare: () -> Unit,
    onSaveToDevice: () -> Unit,
    onEdit: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialsAvatar(contact.name, 48)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(contact.name, color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(PhoneUtils.pretty(contact.phone), color = p.textDim, fontSize = 14.sp)
                    if (contact.email.isNotBlank()) {
                        Text(contact.email, color = p.textDim, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = p.outline)
            SheetAction(AppIcons.Call, "Call", p.green) { onCall(); onDismiss() }
            SheetAction(AppIcons.Whatsapp, "WhatsApp", p.green) { onWhatsapp(); onDismiss() }
            SheetAction(AppIcons.Sms, "Message", p.blue) { onSms(); onDismiss() }
            SheetAction(AppIcons.Share, "Share", p.textDim) { onShare(); onDismiss() }
            SheetAction(AppIcons.Bookmark, "Save to Device Contacts", p.blue) { onSaveToDevice(); onDismiss() }
            SheetAction(AppIcons.Edit, "Edit", p.accent) { onEdit(); onDismiss() }
            SheetAction(
                AppIcons.Pin,
                if (contact.pinned) "Unpin from top" else "Pin to top",
                p.accent
            ) { onPin(); onDismiss() }
            SheetAction(AppIcons.Delete, "Delete", p.red) { onDelete(); onDismiss() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceActionsSheet(
    contact: DeviceContact,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onWhatsapp: () -> Unit,
    onSms: () -> Unit,
    onSaveToExtra: () -> Unit,
    onOpenInContacts: () -> Unit,
    onEditInContacts: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialsAvatar(contact.name, 48)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(contact.name, color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        PhoneUtils.pretty(contact.phone) + " · " + contact.source.label,
                        color = p.textDim,
                        fontSize = 14.sp
                    )
                    if (contact.email.isNotBlank()) {
                        Text(contact.email, color = p.textDim, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = p.outline)
            SheetAction(AppIcons.Call, "Call", p.green) { onCall(); onDismiss() }
            SheetAction(AppIcons.Whatsapp, "WhatsApp", p.green) { onWhatsapp(); onDismiss() }
            SheetAction(AppIcons.Sms, "Message", p.blue) { onSms(); onDismiss() }
            SheetAction(AppIcons.Bookmark, "Save to Extra Contacts", p.accent) { onSaveToExtra(); onDismiss() }
            SheetAction(AppIcons.Person, "Open in Phone Contacts", p.blue) { onOpenInContacts(); onDismiss() }
            SheetAction(AppIcons.Edit, "Edit in Phone Contacts", p.accent) { onEditInContacts(); onDismiss() }
            SheetAction(AppIcons.Share, "Share", p.textDim) { onShare(); onDismiss() }
            SheetAction(AppIcons.Delete, "Delete from Device", p.red) { onDelete(); onDismiss() }
        }
    }
}

/**
 * The storage filter. Two things in one place:
 *  - "Show" — view a single store at a time (All / Phone / SIM / ...)
 *  - "Hide" — remove a store's contacts from the list entirely. Hidden stores
 *    are also excluded from the duplicate / merge filter, which is what makes
 *    "merge only SIM" or "merge only WhatsApp" possible.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoresSheet(
    current: ContactSource?,
    hidden: Set<ContactSource>,
    counts: Map<ContactSource, Int>,
    onSelect: (ContactSource?) -> Unit,
    onToggleHidden: (ContactSource) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Text("Stores", color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            Text("Show contacts from one store", color = p.textDim, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill("All", selected = current == null, onClick = { onSelect(null) })
                ContactSource.entries.forEach { source ->
                    Pill(
                        "${source.label} (${counts[source] ?: 0})",
                        selected = current == source,
                        onClick = { onSelect(source) }
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Hide these stores", color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                "Hidden stores are removed from the list and from duplicate merging.",
                color = p.textDim,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(6.dp))
            ContactSource.entries.forEach { source ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(source.label, color = p.onSurface, fontSize = 15.sp)
                        Text(
                            "${counts[source] ?: 0} contacts",
                            color = p.textDim,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = source in hidden,
                        onCheckedChange = { onToggleHidden(source) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = p.accent
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportExportSheet(
    totalContacts: Int,
    exportText: (ExportFormat) -> String,
    onImport: (List<ExtraContact>, Boolean, List<String>) -> Unit,
    onExported: () -> Unit,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    birthdayReminderEnabled: Boolean,
    onBirthdayReminder: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingExportText by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<List<ExtraContact>?>(null) }
    var pendingImportCategories by remember { mutableStateOf<List<String>>(emptyList()) }
    var importName by remember { mutableStateOf("") }
    var skipDuplicates by remember { mutableStateOf(true) }
    var working by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val text = pendingExportText
        if (uri != null && text != null) {
            // The file write itself runs off the main thread too.
            scope.launch(Dispatchers.IO) {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    true
                }.getOrDefault(false)
                withContext(Dispatchers.Main) {
                    if (ok) onExported()
                    working = null
                }
            }
        } else {
            working = null
        }
        pendingExportText = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            working = "Reading file…"
            // Parsing (vCard / CSV / JSON) runs on an IO thread, so a big
            // file no longer freezes the UI.
            scope.launch(Dispatchers.IO) {
                val content = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "import"
                val parsed: List<ExtraContact>
                val categories: List<String>
                if (content.isNullOrBlank()) {
                    parsed = emptyList()
                    categories = emptyList()
                } else {
                    parsed = ContactIO.parse(name, content)
                    categories = ContactIO.parseCategories(content)
                }
                withContext(Dispatchers.Main) {
                    pendingImport = parsed
                    pendingImportCategories = categories
                    importName = if (content.isNullOrBlank()) "empty" else name
                    working = null
                }
            }
        }
    }

    fun startExport(format: ExportFormat) {
        working = "Preparing export…"
        // Building the export text runs on an IO thread.
        scope.launch(Dispatchers.IO) {
            val text = exportText(format)
            withContext(Dispatchers.Main) {
                pendingExportText = text
                exportLauncher.launch("extra_contacts.${format.ext}")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Text("Import & Export", color = p.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(4.dp))
            Text("$totalContacts contact(s) in Extra Contacts", color = p.textDim, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            Text("EXPORT", color = p.accentSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            ExportRow("vCard (.vcf)", "Standard mobile format, Google Contacts compatible") { startExport(ExportFormat.VCF) }
            ExportRow("Spreadsheet (.csv)", "Excel / Google Sheets compatible") { startExport(ExportFormat.CSV) }
            ExportRow("JSON backup (.json)", "Full digital backup format") { startExport(ExportFormat.JSON) }

            Spacer(Modifier.height(18.dp))
            Text("IMPORT", color = p.accentSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))

            val busy = working
            if (busy != null) {
                Text(busy, color = p.textDim, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
            }

            val parsed = pendingImport
            if (parsed == null) {
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy == null
                ) {
                    Icon(AppIcons.ImportExport, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Choose a .vcf / .csv / .json file", color = p.onSurface)
                }
            } else {
                Text(
                    if (parsed.isEmpty()) "No valid contacts found in file"
                    else "Found ${parsed.size} contact(s) in $importName",
                    color = p.onSurface,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = skipDuplicates,
                        onCheckedChange = { skipDuplicates = it },
                        colors = CheckboxDefaults.colors(checkedColor = p.accent, uncheckedColor = p.outline)
                    )
                    Text("Skip contacts with duplicate numbers", color = p.textDim, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onImport(parsed, skipDuplicates, pendingImportCategories)
                            onDismiss()
                        },
                        enabled = parsed.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) { Text("Import ${parsed.size}") }
                    OutlinedButton(onClick = { pendingImport = null }) { Text("Cancel", color = p.textDim) }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text("SETTINGS", color = p.accentSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text("Theme", color = p.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    Pill(
                        mode.label,
                        selected = themeMode == mode,
                        onClick = { onThemeMode(mode) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Birthday reminders", color = p.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Show whose birthday it is today when the app opens (offline)",
                        color = p.textDim, fontSize = 12.sp
                    )
                }
                Switch(
                    checked = birthdayReminderEnabled,
                    onCheckedChange = { onBirthdayReminder(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = p.accent
                    )
                )
            }
        }
    }
}

@Composable
private fun ExportRow(title: String, subtitle: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.surface)
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(AppIcons.ImportExport, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = p.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = p.textDim, fontSize = 12.sp)
        }
    }
}
