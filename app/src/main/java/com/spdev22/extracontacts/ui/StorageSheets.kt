package com.spdev22.extracontacts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.StorageKind
import com.spdev22.extracontacts.ui.theme.LocalPalette

fun storageIcon(kind: StorageKind): ImageVector = when (kind) {
    StorageKind.EXTRA -> AppIcons.Shield
    StorageKind.PHONE -> AppIcons.Person
    StorageKind.SIM -> AppIcons.Call
    StorageKind.GMAIL -> AppIcons.Sms
    StorageKind.WHATSAPP -> AppIcons.Whatsapp
    StorageKind.TELEGRAM -> AppIcons.Sms
    StorageKind.OTHER -> AppIcons.Storage
}

fun storageWarning(storage: ContactStorage, mode: TransferMode? = null): String? =
    when (storage.kind) {
        StorageKind.SIM ->
            "SIM usually keeps only name + one number. Extra numbers, email, " +
                "notes, tags and birthday may not carry" +
                if (mode == TransferMode.MOVE) {
                    "; a Trash backup is kept when fields would be lost."
                } else {
                    "."
                }
        StorageKind.GMAIL ->
            "Gmail contacts may sync to your Google account."
        StorageKind.WHATSAPP, StorageKind.TELEGRAM ->
            "${storage.kind.label} is source-only and cannot be a destination."
        StorageKind.EXTRA ->
            "Extra stays private and offline in this app."
        StorageKind.PHONE ->
            "Phone storage stays on this device."
        StorageKind.OTHER ->
            "This account's sync rules decide what fields are kept."
    }

/** Actual storages plus clear unavailable SIM/Gmail placeholders. */
fun storagesWithPlaceholders(
    storages: List<ContactStorage>,
    includeExtra: Boolean = true
): List<ContactStorage> {
    val out = storages.filter { includeExtra || !it.isExtra }.toMutableList()
    if (out.none { it.kind == StorageKind.SIM }) {
        out.add(
            ContactStorage(
                key = "unavailable-sim",
                kind = StorageKind.SIM,
                label = "SIM",
                available = false
            )
        )
    }
    if (out.none { it.kind == StorageKind.GMAIL }) {
        out.add(
            ContactStorage(
                key = "unavailable-gmail",
                kind = StorageKind.GMAIL,
                label = "Gmail",
                available = false
            )
        )
    }
    return out.sortedWith(
        compareBy<ContactStorage> { it.kind.mergePriority }
            .thenBy { it.label.lowercase() }
    )
}

@Composable
fun StorageRow(
    storage: ContactStorage,
    selected: Boolean,
    enabled: Boolean = storage.canWrite,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    val alphaText = if (enabled) p.onSurface else p.textDim
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) p.accentDim else p.surface)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            storageIcon(storage.kind),
            contentDescription = null,
            tint = if (enabled) p.accentSoft else p.textDim,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                storage.label,
                color = alphaText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = subtitle ?: storage.readOnlyReason
            if (!sub.isNullOrBlank()) {
                Text(
                    sub,
                    color = p.textDim,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        CountBadge(storage.count)
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                AppIcons.Check,
                contentDescription = "Selected",
                tint = p.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun StorageSelector(
    storages: List<ContactStorage>,
    selectedKey: String?,
    includeExtra: Boolean = true,
    onSelect: (ContactStorage) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = storagesWithPlaceholders(storages, includeExtra)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { storage ->
            StorageRow(
                storage = storage,
                selected = storage.key == selectedKey,
                enabled = storage.canWrite,
                onClick = { onSelect(storage) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DestinationChooserSheet(
    mode: TransferMode,
    count: Int,
    storages: List<ContactStorage>,
    sourceKey: String?,
    onChoose: (ContactStorage) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val options = storagesWithPlaceholders(storages, includeExtra = true)
    var selected by remember(storages, sourceKey) {
        mutableStateOf(
            options.firstOrNull { it.canWrite && it.key != sourceKey }
                ?: ContactStorage.EXTRA
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surfaceHi) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                "${mode.label} $count contact(s) to",
                color = p.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (mode == TransferMode.COPY) {
                    "Originals stay where they are."
                } else {
                    "Source is removed only after the destination save is verified."
                },
                color = p.textDim,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { storage ->
                    val sameSource = storage.key == sourceKey
                    StorageRow(
                        storage = storage,
                        selected = selected.key == storage.key,
                        enabled = storage.canWrite && !sameSource,
                        subtitle = when {
                            sameSource -> "Already here"
                            else -> storage.readOnlyReason
                        },
                        onClick = { selected = storage }
                    )
                }
            }
            val warning = storageWarning(selected, mode)
            if (!warning.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(warning, color = p.textDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    onChoose(selected)
                    onDismiss()
                },
                enabled = selected.canWrite && selected.key != sourceKey,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
            ) {
                Icon(
                    if (mode == TransferMode.COPY) AppIcons.Copy else AppIcons.Move,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("${mode.label} to ${selected.label}", color = Color.White)
            }
        }
    }
}
