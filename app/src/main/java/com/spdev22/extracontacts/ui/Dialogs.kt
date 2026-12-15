package com.spdev22.extracontacts.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.ui.theme.LocalPalette

@Composable
private fun DialogField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    onValueChange: (String) -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Text(label, color = p.textDim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.surface)
                .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 15.sp),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Horizontally scrolling row of toggleable tag chips. */
@Composable
private fun TagChips(
    all: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit
) {
    val p = LocalPalette.current
    if (all.isEmpty()) {
        Text("No categories yet — add one below.", color = p.textDim, fontSize = 12.sp)
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        all.forEach { tag ->
            Pill(
                text = tag,
                selected = tag in selected,
                leading = AppIcons.Tag,
                onClick = { onToggle(tag) }
            )
        }
    }
}

/**
 * Add / edit an Extra contact. Validation happens here, before anything is
 * saved: a failed check shows an error and the dialog STAYS OPEN with all
 * typed data intact — it never closes and throws the input away.
 */
@Composable
fun ExtraContactDialog(
    initial: ExtraContact?,
    allTags: List<String>,
    onSave: (name: String, phone: String, tags: List<String>, notes: String, email: String, birthday: String) -> Unit,
    onAddTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var email by remember { mutableStateOf(initial?.email ?: "") }
    var birthdayInput by remember {
        mutableStateOf(initial?.birthday?.let { Birthday.toInput(it) } ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    var newTag by remember { mutableStateOf("") }
    val selectedTags = remember { mutableStateListOf<String>().apply { addAll(initial?.tags ?: emptyList()) } }

    fun trySave() {
        if (name.isBlank() && phone.isBlank()) {
            error = "Enter a name or a number"
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isNotEmpty() &&
            !(cleanEmail.contains("@") && cleanEmail.substringAfter("@").contains("."))
        ) {
            error = "That email doesn't look right"
            return
        }
        val birthday = Birthday.parseInput(birthdayInput)
        if (birthday == null) {
            error = "Birthday must be DD/MM, e.g. 05/12"
            return
        }
        error = null
        onSave(name, phone, selectedTags.toList(), notes, cleanEmail, birthday)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = {
            Text(
                if (initial == null) "Add Extra Contact" else "Edit Contact",
                color = p.onSurface,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                DialogField("Name", name) { name = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Number", phone, keyboard = KeyboardType.Phone) { phone = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Email (optional)", email, keyboard = KeyboardType.Email) { email = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Birthday (optional, DD/MM)", birthdayInput, keyboard = KeyboardType.Number) {
                    birthdayInput = it
                }
                Spacer(Modifier.height(10.dp))
                Text("Categories", color = p.textDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                TagChips(all = allTags, selected = selectedTags) { tag ->
                    if (tag in selectedTags) selectedTags.remove(tag) else selectedTags.add(tag)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.surface)
                            .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        if (newTag.isEmpty()) {
                            Text("New category", color = p.textDim, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = newTag,
                            onValueChange = { newTag = it },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val t = newTag.trim().replace(",", " ")
                        if (t.isNotEmpty()) {
                            onAddTag(t)
                            if (t !in selectedTags) selectedTags.add(t)
                            newTag = ""
                        }
                    }) { Text("Add", color = p.accent, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(10.dp))
                DialogField("Notes (optional)", notes, singleLine = false) { notes = it }
                val err = error
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(err, color = p.red, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { trySave() }) { Text("Save", color = p.accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
}

/** Create, rename and delete tags. Deleting a tag also strips it from every contact. */
@Composable
fun ManageTagsDialog(
    tags: List<String>,
    counts: Map<String, Int>,
    onAdd: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var newTag by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text("Manage Categories", color = p.onSurface, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.surface)
                            .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (newTag.isEmpty()) {
                            Text("New category name", color = p.textDim, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = newTag,
                            onValueChange = { newTag = it },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val t = newTag.trim().replace(",", " ")
                        if (t.isNotEmpty()) { onAdd(t); newTag = "" }
                    }) { Text("Add", color = p.accent, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(12.dp))
                if (tags.isEmpty()) {
                    Text("No categories yet. Add one above.", color = p.textDim, fontSize = 13.sp)
                } else {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        tags.forEach { tag ->
                            if (renaming == tag) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.surface)
                                            .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                    ) {
                                        BasicTextField(
                                            value = renameText,
                                            onValueChange = { renameText = it },
                                            singleLine = true,
                                            textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 14.sp),
                                            cursorBrush = SolidColor(p.accent),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    TextButton(onClick = {
                                        val clean = renameText.trim().replace(",", " ")
                                        if (clean.isEmpty()) {
                                            renameError = "Name can't be empty"
                                        } else if (clean.equals(tag, ignoreCase = true)) {
                                            renaming = null; renameError = null
                                        } else {
                                            onRename(tag, clean)
                                            renaming = null; renameError = null
                                        }
                                    }) { Text("Save", color = p.accent, fontWeight = FontWeight.Bold) }
                                    TextButton(onClick = { renaming = null; renameError = null }) {
                                        Text("Cancel", color = p.textDim)
                                    }
                                }
                                val rErr = renameError
                                if (rErr != null) {
                                    Text(rErr, color = p.red, fontSize = 12.sp)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        AppIcons.Tag, contentDescription = null,
                                        tint = p.purple, modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(tag, color = p.onSurface, fontSize = 15.sp)
                                        Text(
                                            "${counts[tag] ?: 0} contact(s)",
                                            color = p.textDim, fontSize = 12.sp
                                        )
                                    }
                                    IconButton(onClick = {
                                        renaming = tag; renameText = tag; renameError = null
                                    }) {
                                        Icon(
                                            AppIcons.Edit, contentDescription = "Rename category",
                                            tint = p.accent, modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDelete(tag) }) {
                                        Icon(
                                            AppIcons.Delete, contentDescription = "Delete category",
                                            tint = p.red, modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = p.accent, fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
fun DeviceContactDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, number: String, email: String) -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun trySave() {
        if (name.isBlank() || number.isBlank()) {
            error = "Enter a name and a number"
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isNotEmpty() &&
            !(cleanEmail.contains("@") && cleanEmail.substringAfter("@").contains("."))
        ) {
            error = "That email doesn't look right"
            return
        }
        error = null
        onSave(name, number, cleanEmail)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text("Add Phone Contact", color = p.onSurface, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                DialogField("Name", name) { name = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Number", number, keyboard = KeyboardType.Phone) { number = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Email (optional)", email, keyboard = KeyboardType.Email) { email = it }
                val err = error
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(err, color = p.red, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { trySave() }) {
                Text("Add", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    confirmTint: Color? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text(title, color = p.onSurface, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = p.textDim, fontSize = 14.sp) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = confirmTint ?: p.red, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
}
