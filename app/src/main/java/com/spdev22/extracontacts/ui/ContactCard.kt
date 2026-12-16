package com.spdev22.extracontacts.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.PhoneUtils

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExtraContactCard(
    contact: ExtraContact,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) p.accentDim else p.surface)
            .border(BorderStroke(1.dp, if (selected) p.accent else p.outline), RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() },
                colors = CheckboxDefaults.colors(checkedColor = p.accent, uncheckedColor = p.outline)
            )
            Spacer(Modifier.width(2.dp))
        }
        InitialsAvatar(contact.name, 42)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact.name,
                    color = p.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (contact.pinned) {
                    Spacer(Modifier.width(6.dp))
                    Icon(AppIcons.Pin, contentDescription = "Pinned", tint = p.accent, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                PhoneUtils.pretty(contact.phone),
                color = p.textDim,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (contact.email.isNotBlank()) {
                Text(
                    contact.email,
                    color = p.textDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(28.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                contact.tags.take(1).forEach { tag ->
                    Pill(
                        tag,
                        leading = AppIcons.Tag,
                        tint = p.purple,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (contact.tags.size > 1) Pill("+${contact.tags.size - 1}", tint = p.textDim)
                if (contact.notes.isNotBlank()) Pill("Note", leading = AppIcons.Notes)
                if (contact.extraPhones.isNotEmpty()) {
                    Pill("+${contact.extraPhones.size}", tint = p.blue)
                }
                if (contact.lifeLimitAt > 0L) {
                    Pill(
                        LifeLimitMath.remainingLabel(contact.lifeLimitAt),
                        leading = AppIcons.Clock,
                        tint = p.red
                    )
                } else if (Birthday.isToday(contact.birthday)) {
                    Pill("🎂 Today", tint = p.accent)
                } else if (contact.birthday.isNotBlank()) {
                    Pill("🎂 ${Birthday.display(contact.birthday)}", tint = p.textDim)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceContactCard(
    contact: DeviceContact,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) p.accentDim else p.surface)
            .border(BorderStroke(1.dp, if (selected) p.accent else p.outline), RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() },
                colors = CheckboxDefaults.colors(checkedColor = p.accent, uncheckedColor = p.outline)
            )
            Spacer(Modifier.width(2.dp))
        }
        InitialsAvatar(contact.name, 42)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                contact.name,
                color = p.onSurface,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                PhoneUtils.pretty(contact.phone),
                color = p.textDim,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (contact.email.isNotBlank()) {
                Text(
                    contact.email,
                    color = p.textDim,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(28.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Pill(
                    contact.storage.label,
                    leading = AppIcons.Storage,
                    tint = p.blue,
                    modifier = Modifier.weight(1f, fill = false)
                )
                contact.categories.take(1).forEach { category ->
                    Pill(
                        category,
                        leading = AppIcons.Tag,
                        tint = p.purple,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (contact.categories.size > 1) {
                    Pill("+${contact.categories.size - 1}", tint = p.textDim)
                }
                if (contact.categories.isEmpty()) {
                    Pill(contact.typeLabel, tint = p.textDim)
                }
                if (contact.extraPhones.isNotEmpty()) {
                    Pill("+${contact.extraPhones.size}", tint = p.blue)
                }
                if (contact.lifeLimitAt > 0L) {
                    Pill(
                        LifeLimitMath.remainingLabel(contact.lifeLimitAt),
                        leading = AppIcons.Clock,
                        tint = p.red
                    )
                }
            }
        }
    }
}

/**
 * A card that groups several copies of the "same" contact and lets the user
 * keep one and merge (delete) the rest. Used by both duplicate filters.
 */
@Composable
fun <T> DuplicateGroupCard(
    title: String,
    items: List<T>,
    keyOf: (T) -> Long,
    nameOf: (T) -> String,
    numberOf: (T) -> String,
    onMerge: (Long) -> Unit,
    onCall: (T) -> Unit,
    onDelete: (T) -> Unit
) {
    val p = LocalPalette.current
    var keep by remember(items) { mutableStateOf(keyOf(items.first())) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .border(BorderStroke(1.dp, p.outline), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Filter, contentDescription = null, tint = p.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                color = p.accentSoft,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            Text("${items.size}", color = p.textDim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            ) {
                RadioButton(
                    selected = keep == keyOf(item),
                    onClick = { keep = keyOf(item) },
                    colors = RadioButtonDefaults.colors(selectedColor = p.accent, unselectedColor = p.outline)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        nameOf(item),
                        color = p.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        PhoneUtils.pretty(numberOf(item)),
                        color = p.textDim,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { onCall(item) }) {
                    Icon(AppIcons.Call, contentDescription = "Call", tint = p.green, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { onDelete(item) }) {
                    Icon(AppIcons.Delete, contentDescription = "Delete", tint = p.red, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onMerge(keep) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent)
        ) {
            Text("Merge")
        }
    }
}
