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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.data.LifeLimitUnit
import com.spdev22.extracontacts.data.TSpaceItem
import com.spdev22.extracontacts.data.TSpaceLogic
import com.spdev22.extracontacts.data.TSpaceSpace
import com.spdev22.extracontacts.data.Tags
import com.spdev22.extracontacts.ui.theme.LocalPalette

@Composable
private fun DialogField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    helper: String? = null,
    error: String? = null,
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
                .border(
                    BorderStroke(1.dp, if (error != null) p.red else p.outline),
                    RoundedCornerShape(10.dp)
                )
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
        if (error != null) {
            Spacer(Modifier.height(4.dp))
            Text(error, color = p.red, fontSize = 12.sp)
        } else if (!helper.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(helper, color = p.textDim, fontSize = 12.sp)
        }
    }
}

/**
 * Birthday field with automatic slash. The numeric keyboard only needs
 * digits (`0512` becomes `05/12`); pasted `-` / `.` / optional year also work.
 * Cursor position is mapped by digit count so editing does not jump.
 */
@Composable
private fun BirthdayField(
    value: TextFieldValue,
    error: String?,
    onValueChange: (TextFieldValue) -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Text("Birthday DD/MM", color = p.textDim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(p.surface)
                .border(
                    BorderStroke(1.dp, if (error != null) p.red else p.outline),
                    RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            if (value.text.isEmpty()) {
                Text("0512", color = p.textDim, fontSize = 15.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    val cursor = if (next.selection.start == next.selection.end) {
                        next.selection.start
                    } else {
                        next.selection.end
                    }
                    val (formatted, mappedCursor) =
                        Birthday.formatTypedInput(next.text, cursor)
                    onValueChange(
                        TextFieldValue(
                            text = formatted,
                            selection = TextRange(mappedCursor)
                        )
                    )
                },
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 15.sp),
                cursorBrush = SolidColor(p.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(4.dp))
        if (error != null) {
            Text(error, color = p.red, fontSize = 12.sp)
        } else {
            Text(
                "Type 0512 — slash is automatic. Year is optional.",
                color = p.textDim,
                fontSize = 12.sp
            )
        }
    }
}

/**
 * Shared Category Picker used by Extra and Phonebook add/edit flows.
 *
 * Two clear paths: **Already have** (searchable multi-select) and
 * **Create new** (duplicate-safe; an existing spelling is selected instead of
 * creating a twin). Selection is controlled by the caller.
 */
@Composable
fun CategoryPicker(
    allCategories: List<String>,
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
    onCreateCategory: (String) -> Unit
) {
    val p = LocalPalette.current
    var locallyCreated by remember { mutableStateOf<List<String>>(emptyList()) }
    val available = Tags.sharedList(allCategories, selected, locallyCreated)
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
    var modeOverride by remember { mutableStateOf<String?>(null) }
    val mode = modeOverride ?: if (available.isEmpty()) "create" else "existing"
    var search by remember { mutableStateOf("") }
    var newCategory by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    fun toggle(category: String) {
        message = null
        onSelectedChange(
            if (selected.any { Tags.same(it, category) }) {
                Tags.deselect(selected, category)
            } else {
                Tags.select(selected, category, available)
            }
        )
    }

    fun create() {
        val clean = Tags.clean(newCategory)
        if (clean.isEmpty()) {
            message = "Enter a category name"
            messageIsError = true
            return
        }
        val existing = available.firstOrNull { Tags.same(it, clean) }
        val canonical = existing ?: clean
        if (existing == null) {
            onCreateCategory(canonical)
            locallyCreated = Tags.sharedList(locallyCreated, listOf(canonical))
            message = "Created and selected \"$canonical\""
        } else {
            message = "\"$canonical\" already exists — selected it"
        }
        messageIsError = false
        onSelectedChange(Tags.select(selected, canonical, available + canonical))
        newCategory = ""
    }

    Column(Modifier.fillMaxWidth()) {
        Text("Categories", color = p.textDim, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Pill(
                "Already have",
                selected = mode == "existing",
                leading = AppIcons.Tag,
                modifier = Modifier.weight(1f),
                onClick = { modeOverride = "existing"; message = null }
            )
            Pill(
                "Create new",
                selected = mode == "create",
                leading = AppIcons.Add,
                modifier = Modifier.weight(1f),
                onClick = { modeOverride = "create"; message = null }
            )
        }

        if (selected.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Tags.sharedList(selected).forEach { category ->
                    Pill(
                        category,
                        selected = true,
                        leading = AppIcons.Check,
                        onClick = { toggle(category) }
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (mode == "existing") {
            if (available.isEmpty()) {
                Text(
                    "No categories yet. Use Create new.",
                    color = p.textDim,
                    fontSize = 13.sp
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    if (search.isEmpty()) {
                        Text("Search categories", color = p.textDim, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            color = p.onSurface, fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                val filtered = available.filter {
                    search.isBlank() || it.contains(search.trim(), ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    Text(
                        "No category matches \"$search\".",
                        color = p.textDim,
                        fontSize = 13.sp
                    )
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 190.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        filtered.forEach { category ->
                            val checked = selected.any { Tags.same(it, category) }
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (checked) p.accentDim else Color.Transparent)
                                    .clickable { toggle(category) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { toggle(category) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = p.accent,
                                        uncheckedColor = p.outline
                                    )
                                )
                                Icon(
                                    AppIcons.Tag,
                                    contentDescription = null,
                                    tint = p.purple,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    category,
                                    color = p.onSurface,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (checked) {
                                    Icon(
                                        AppIcons.Check,
                                        contentDescription = "Selected",
                                        tint = p.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    if (newCategory.isEmpty()) {
                        Text("New category", color = p.textDim, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = newCategory,
                        onValueChange = { newCategory = it; message = null },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            color = p.onSurface, fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { create() }) {
                    Text("Create", color = p.accent, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "If it already exists, the existing category is selected.",
                color = p.textDim,
                fontSize = 12.sp
            )
        }

        val pickerMessage = message
        if (pickerMessage != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                pickerMessage,
                color = if (messageIsError) p.red else p.accent,
                fontSize = 12.sp
            )
        }
    }
}

/** Assign/edit shared categories for an existing Phonebook raw contact. */
@Composable
fun CategoryAssignmentDialog(
    contactName: String,
    allCategories: List<String>,
    initialSelected: List<String>,
    onCreateCategory: (String) -> Unit,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var selected by remember(initialSelected) {
        mutableStateOf(Tags.sharedList(initialSelected))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = {
            Text(
                "Categories · $contactName",
                color = p.onSurface,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Saved in this app for this Phonebook copy. It does not change Android system groups.",
                    color = p.textDim,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                CategoryPicker(
                    allCategories = allCategories,
                    selected = selected,
                    onSelectedChange = { selected = it },
                    onCreateCategory = onCreateCategory
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected); onDismiss() }) {
                Text("Save", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
}


/**
 * Compact LifeLimit picker: presets plus a custom minutes/hours/days value.
 * It reports an absolute due time; 0 means no LifeLimit.
 */
@Composable
fun LifeLimitField(
    initialDueAt: Long,
    onChange: (Long) -> Unit
) {
    val p = LocalPalette.current
    var selectedLabel by remember(initialDueAt) {
        mutableStateOf(if (initialDueAt > System.currentTimeMillis()) "Keep" else "None")
    }
    var customValue by remember { mutableStateOf("") }
    var customUnit by remember { mutableStateOf(LifeLimitUnit.HOURS) }
    var customError by remember { mutableStateOf<String?>(null) }

    val presets = listOf(
        "1h" to LifeLimitMath.HOUR_MILLIS,
        "6h" to 6L * LifeLimitMath.HOUR_MILLIS,
        "1d" to LifeLimitMath.DAY_MILLIS,
        "3d" to 3L * LifeLimitMath.DAY_MILLIS,
        "7d" to 7L * LifeLimitMath.DAY_MILLIS,
        "30d" to 30L * LifeLimitMath.DAY_MILLIS
    )

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Clock, contentDescription = null, tint = p.red, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("LifeLimit", color = p.textDim, fontSize = 12.sp)
            if (initialDueAt > System.currentTimeMillis()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    LifeLimitMath.remainingLabel(initialDueAt) + " · " +
                        LifeLimitMath.dateTimeLabel(initialDueAt),
                    color = p.red,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (initialDueAt > System.currentTimeMillis()) {
                Pill("Keep", selected = selectedLabel == "Keep", onClick = {
                    selectedLabel = "Keep"
                    customError = null
                    onChange(initialDueAt)
                })
            }
            Pill("None", selected = selectedLabel == "None", onClick = {
                selectedLabel = "None"
                customError = null
                onChange(0L)
            })
            presets.forEach { (label, duration) ->
                Pill(label, selected = selectedLabel == label, onClick = {
                    selectedLabel = label
                    customError = null
                    onChange(LifeLimitMath.dueAt(System.currentTimeMillis(), duration))
                })
            }
            Pill("Custom", selected = selectedLabel == "Custom", onClick = {
                selectedLabel = "Custom"
            })
        }
        if (selectedLabel == "Custom") {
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
                    if (customValue.isEmpty()) {
                        Text("Value", color = p.textDim, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = customValue,
                        onValueChange = { customValue = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            color = p.onSurface, fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(8.dp))
                LifeLimitUnit.entries.forEach { unit ->
                    Pill(unit.label, selected = customUnit == unit, onClick = {
                        customUnit = unit
                    })
                    Spacer(Modifier.width(4.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                val value = customValue.toLongOrNull() ?: 0L
                val duration = LifeLimitMath.durationMillis(value, customUnit)
                if (duration <= 0L) {
                    customError = "Enter a positive LifeLimit"
                } else {
                    customError = null
                    onChange(LifeLimitMath.dueAt(System.currentTimeMillis(), duration))
                }
            }) {
                Text("Set custom LifeLimit", color = p.accent, fontWeight = FontWeight.Bold)
            }
            val err = customError
            if (err != null) Text(err, color = p.red, fontSize = 12.sp)
        }
    }
}

@Composable
fun LifeLimitDialog(
    contactName: String,
    initialDueAt: Long,
    onSave: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var dueAt by remember(initialDueAt) { mutableStateOf(initialDueAt) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = {
            Text("LifeLimit · $contactName", color = p.onSurface, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    "At the due time you get a notification: Delete, Delay (1H), or Skip (Not Delete). Delete moves the contact to Trash for 30 days.",
                    color = p.textDim,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                LifeLimitField(initialDueAt) { dueAt = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(dueAt); onDismiss() }) {
                Text("Save", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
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
    onSave: (name: String, phone: String, tags: List<String>, notes: String, email: String, birthday: String, lifeLimitAt: Long) -> Unit,
    onAddTag: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var email by remember { mutableStateOf(initial?.email ?: "") }
    var birthdayInput by remember {
        val text = initial?.birthday?.let { Birthday.toInput(it) } ?: ""
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    var birthdayTouched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var lifeLimitAt by remember { mutableStateOf(initial?.lifeLimitAt ?: 0L) }
    var selectedTags by remember {
        mutableStateOf(Tags.sharedList(initial?.tags ?: emptyList()))
    }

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
        val birthday = Birthday.parseInput(birthdayInput.text)
        if (birthday == null) {
            birthdayTouched = true
            error = "Fix the birthday, or clear it to save without one"
            return
        }
        error = null
        onSave(name, phone, selectedTags, notes, cleanEmail, birthday, lifeLimitAt)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = {
            Text(
                if (initial == null) "Add Extra" else "Edit Contact",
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
                DialogField("Email", email, keyboard = KeyboardType.Email) { email = it }
                Spacer(Modifier.height(10.dp))
                BirthdayField(
                    value = birthdayInput,
                    error = if (birthdayTouched) {
                        Birthday.validationError(birthdayInput.text)
                    } else {
                        null
                    }
                ) {
                    birthdayInput = it
                    birthdayTouched = true
                    if (Birthday.validationError(it.text) == null) error = null
                }
                Spacer(Modifier.height(12.dp))
                CategoryPicker(
                    allCategories = allTags,
                    selected = selectedTags,
                    onSelectedChange = { selectedTags = it },
                    onCreateCategory = onAddTag
                )
                Spacer(Modifier.height(10.dp))
                DialogField("Notes", notes, singleLine = false) { notes = it }
                Spacer(Modifier.height(12.dp))
                LifeLimitField(initial?.lifeLimitAt ?: 0L) { lifeLimitAt = it }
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

/** Create, rename and delete shared categories. Deleting strips it from Extra and Phonebook contacts. */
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
    var addMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text("Categories", color = p.onSurface, fontWeight = FontWeight.Bold) },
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
                            Text("New category", color = p.textDim, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = newTag,
                            onValueChange = { newTag = it; addMessage = null },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(color = p.onSurface, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val t = Tags.clean(newTag)
                        if (t.isNotEmpty()) {
                            val existing = tags.firstOrNull { Tags.same(it, t) }
                            if (existing != null) {
                                addMessage = "\"$existing\" already exists"
                            } else {
                                onAdd(t)
                                addMessage = "Created \"$t\""
                            }
                            newTag = ""
                        }
                    }) { Text("Add", color = p.accent, fontWeight = FontWeight.Bold) }
                }
                val createdMessage = addMessage
                if (createdMessage != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(createdMessage, color = p.accent, fontSize = 12.sp)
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
                                        } else if (tags.any {
                                                Tags.same(it, clean) && !Tags.same(it, tag)
                                            }
                                        ) {
                                            renameError = "That category already exists"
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
fun PhonebookContactDialog(
    storages: List<ContactStorage>,
    defaultStorage: ContactStorage,
    allCategories: List<String>,
    onAddCategory: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        number: String,
        email: String,
        storage: ContactStorage,
        categories: List<String>,
        birthday: String,
        lifeLimitAt: Long
    ) -> Unit
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var storage by remember(defaultStorage.key) { mutableStateOf(defaultStorage) }
    var selectedCategories by remember { mutableStateOf<List<String>>(emptyList()) }
    var birthdayInput by remember { mutableStateOf(TextFieldValue("")) }
    var birthdayTouched by remember { mutableStateOf(false) }
    var lifeLimitAt by remember { mutableStateOf(0L) }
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
        if (!storage.canWrite) {
            error = storage.readOnlyReason ?: "Choose a writable storage"
            return
        }
        val birthday = Birthday.parseInput(birthdayInput.text)
        if (birthday == null) {
            birthdayTouched = true
            error = "Fix the birthday, or clear it to save without one"
            return
        }
        error = null
        onSave(
            name, number, cleanEmail, storage, selectedCategories,
            birthday, lifeLimitAt
        )
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text("Add Phonebook", color = p.onSurface, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                DialogField("Name", name) { name = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Number", number, keyboard = KeyboardType.Phone) { number = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Email", email, keyboard = KeyboardType.Email) { email = it }
                Spacer(Modifier.height(10.dp))
                BirthdayField(
                    value = birthdayInput,
                    error = if (birthdayTouched) {
                        Birthday.validationError(birthdayInput.text)
                    } else {
                        null
                    }
                ) {
                    birthdayInput = it
                    birthdayTouched = true
                    if (Birthday.validationError(it.text) == null) error = null
                }
                Spacer(Modifier.height(12.dp))
                CategoryPicker(
                    allCategories = allCategories,
                    selected = selectedCategories,
                    onSelectedChange = { selectedCategories = it },
                    onCreateCategory = onAddCategory
                )
                Spacer(Modifier.height(12.dp))
                Text("Save to", color = p.textDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                StorageSelector(
                    storages = storages,
                    selectedKey = storage.key,
                    includeExtra = false,
                    onSelect = { storage = it }
                )
                Spacer(Modifier.height(12.dp))
                LifeLimitField(0L) { lifeLimitAt = it }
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

/**
 * Edit one staged T-Space copy. Saving changes ONLY the staged copy in its
 * space — the original Extra/Phonebook contact is never written. Validation
 * errors keep the dialog open with typed data intact.
 */
@Composable
fun TSpaceEditDialog(
    item: TSpaceItem,
    spaceName: String,
    allCategories: List<String>,
    onAddCategory: (String) -> Unit,
    onSave: (com.spdev22.extracontacts.data.ContactSnapshot) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    val snapshot = item.snapshot
    var name by remember(item.id) { mutableStateOf(snapshot.name) }
    var phone by remember(item.id) { mutableStateOf(snapshot.phone) }
    var extraPhones by remember(item.id) {
        mutableStateOf(snapshot.phones.drop(1).joinToString(", "))
    }
    var emails by remember(item.id) {
        mutableStateOf(snapshot.emails.joinToString(", "))
    }
    var notes by remember(item.id) { mutableStateOf(snapshot.notes) }
    var organization by remember(item.id) { mutableStateOf(snapshot.organization) }
    var website by remember(item.id) { mutableStateOf(snapshot.website) }
    var pinned by remember(item.id) { mutableStateOf(snapshot.pinned) }
    var birthdayInput by remember(item.id) {
        val text = Birthday.toInput(snapshot.birthday)
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    var birthdayTouched by remember(item.id) { mutableStateOf(false) }
    var lifeLimitAt by remember(item.id) { mutableStateOf(snapshot.lifeLimitAt) }
    var selectedTags by remember(item.id) {
        mutableStateOf(Tags.sharedList(snapshot.tags))
    }
    var error by remember(item.id) { mutableStateOf<String?>(null) }

    fun splitList(raw: String): List<String> =
        raw.split(',', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }

    fun trySave() {
        val phones = listOf(phone) + splitList(extraPhones)
        if (name.isBlank() && phones.all { it.isBlank() }) {
            error = "Enter a name or a number"
            return
        }
        val emailList = splitList(emails)
        val badEmail = emailList.firstOrNull {
            !(it.contains("@") && it.substringAfter("@").contains("."))
        }
        if (badEmail != null) {
            error = "\"$badEmail\" doesn't look like an email"
            return
        }
        val birthday = Birthday.parseInput(birthdayInput.text)
        if (birthday == null) {
            birthdayTouched = true
            error = "Fix the birthday, or clear it to save without one"
            return
        }
        error = null
        onSave(
            TSpaceLogic.editedSnapshot(
                original = snapshot,
                name = name,
                phones = phones,
                emails = emailList,
                tags = selectedTags,
                notes = notes,
                birthday = birthday,
                organization = organization,
                website = website,
                pinned = pinned,
                lifeLimitAt = lifeLimitAt
            )
        )
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = {
            Text(
                "Edit staged copy",
                color = p.onSurface,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "In \"$spaceName\" · from ${item.sourceLabel}. " +
                        "This changes only the staged copy — the original " +
                        "contact stays unchanged.",
                    color = p.textDim,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                DialogField("Name", name) { name = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Number", phone, keyboard = KeyboardType.Phone) { phone = it }
                Spacer(Modifier.height(10.dp))
                DialogField(
                    "Extra numbers (comma separated)",
                    extraPhones,
                    keyboard = KeyboardType.Phone
                ) { extraPhones = it }
                Spacer(Modifier.height(10.dp))
                DialogField(
                    "Emails (comma separated)",
                    emails,
                    keyboard = KeyboardType.Email
                ) { emails = it }
                Spacer(Modifier.height(10.dp))
                BirthdayField(
                    value = birthdayInput,
                    error = if (birthdayTouched) {
                        Birthday.validationError(birthdayInput.text)
                    } else {
                        null
                    }
                ) {
                    birthdayInput = it
                    birthdayTouched = true
                    if (Birthday.validationError(it.text) == null) error = null
                }
                Spacer(Modifier.height(12.dp))
                CategoryPicker(
                    allCategories = allCategories,
                    selected = selectedTags,
                    onSelectedChange = { selectedTags = it },
                    onCreateCategory = onAddCategory
                )
                Spacer(Modifier.height(10.dp))
                DialogField("Notes", notes, singleLine = false) { notes = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Organization", organization) { organization = it }
                Spacer(Modifier.height(10.dp))
                DialogField("Website", website, keyboard = KeyboardType.Uri) {
                    website = it
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = pinned,
                        onCheckedChange = { pinned = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = p.accent,
                            uncheckedColor = p.outline
                        )
                    )
                    Text("Pinned", color = p.onSurface, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                LifeLimitField(snapshot.lifeLimitAt) { lifeLimitAt = it }
                Text(
                    "LifeLimit stays in the staged copy; it starts only when " +
                        "you Move this copy out to a storage.",
                    color = p.textDim,
                    fontSize = 12.sp
                )
                val err = error
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        err,
                        color = p.red,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { trySave() }) {
                Text("Save staged copy", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.textDim) }
        }
    )
}

/** Create or rename a named T-Space, with duplicate-name validation. */
@Composable
fun TSpaceSpaceNameDialog(
    title: String,
    initialName: String,
    existingSpaces: List<TSpaceSpace>,
    excludeSpaceId: Long = 0L,
    confirmLabel: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var name by remember(initialName, excludeSpaceId) { mutableStateOf(initialName) }
    var error by remember(initialName, excludeSpaceId) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surfaceHi,
        title = { Text(title, color = p.onSurface, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                DialogField(
                    "Space name",
                    name,
                    helper = "e.g. Old files, To check, Family",
                    error = error
                ) {
                    name = it
                    error = null
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = TSpaceLogic.cleanSpaceName(name)
                val validation = TSpaceLogic.spaceNameError(
                    clean, existingSpaces, excludeSpaceId
                )
                if (validation != null) {
                    error = validation
                } else {
                    onSave(clean)
                    onDismiss()
                }
            }) {
                Text(confirmLabel, color = p.accent, fontWeight = FontWeight.Bold)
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
