package com.spdev22.extracontacts.ui

import android.app.Application
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spdev22.extracontacts.data.Birthday
import com.spdev22.extracontacts.data.ContactDb
import com.spdev22.extracontacts.data.ContactSource
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.Prefs
import com.spdev22.extracontacts.data.ThemeMode
import com.spdev22.extracontacts.util.ContactIO
import com.spdev22.extracontacts.util.DeviceContactsReader
import com.spdev22.extracontacts.util.DuplicateDetector
import com.spdev22.extracontacts.util.IntentHelper
import com.spdev22.extracontacts.util.PhoneUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Filters
// ---------------------------------------------------------------------------

/** First block on the Extra Contacts tab: the merge / pin filter. */
enum class ExtraFilter(val label: String) {
    ALL("All Extra"),
    DUPLICATE_NUMBERS("Dup Numbers"),
    DUPLICATE_NAMES("Dup Names"),
    PINNED_ONLY("Pinned")
}

/**
 * Second block on the Device Contacts tab: the merge filter. It only ever
 * looks at contacts that survived the storage filter and the hidden stores, so
 * duplicates can be merged inside a single store (SIM only, WhatsApp only...).
 */
enum class MergeFilter(val label: String) {
    ALL("All Device"),
    DUPLICATE_NUMBERS("Dup Numbers"),
    DUPLICATE_NAMES("Dup Names")
}

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    VCF("vCard (.vcf)", "vcf", "text/x-vcard"),
    CSV("Spreadsheet (.csv)", "csv", "text/comma-separated-values"),
    JSON("JSON backup (.json)", "json", "application/json")
}

/** Sort order for the Extra Contacts list. */
enum class ExtraSort(val label: String) {
    NAME("Name"),
    RECENT("Recently added")
}

// ---------------------------------------------------------------------------
// State
// ---------------------------------------------------------------------------

data class UiState(
    val dark: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val tab: Int = 0,
    val extra: List<ExtraContact> = emptyList(),
    val tags: List<String> = emptyList(),
    val device: List<DeviceContact> = emptyList(),
    val deviceLoaded: Boolean = false,
    val loadingDevice: Boolean = false,
    val hasPermission: Boolean = false,
    val extraQuery: String = "",
    val deviceQuery: String = "",
    val extraFilter: ExtraFilter = ExtraFilter.ALL,
    val extraSort: ExtraSort = ExtraSort.NAME,
    val tagFilter: String? = null,
    val storageFilter: ContactSource? = null,
    val hiddenStores: Set<ContactSource> = emptySet(),
    val mergeFilter: MergeFilter = MergeFilter.ALL,
    val extraSelection: Set<Long> = emptySet(),
    val deviceSelection: Set<Long> = emptySet(),
    val message: String? = null,
    /** Contacts deleted by the last delete / merge, kept for Snackbar Undo. */
    val pendingUndo: List<ExtraContact> = emptyList()
)

// ---------------------------------------------------------------------------
// Derived lists (pure functions, easy to reason about)
// ---------------------------------------------------------------------------

private fun matches(query: String, vararg fields: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    return fields.any { it.lowercase().contains(q) }
}

/** Extra contacts after search (name / number / notes / category / tags / email) and the tag filter. */
fun extraSearchBase(state: UiState): List<ExtraContact> = state.extra.filter { c ->
    matches(
        state.extraQuery,
        c.name, c.phone, c.notes, c.tags.joinToString(" "), c.email,
        c.extraPhones.joinToString(" ")
    ) && (state.tagFilter == null || state.tagFilter in c.tags)
}

fun extraVisibleList(state: UiState): List<ExtraContact> {
    val base = extraSearchBase(state)
    val filtered = when (state.extraFilter) {
        ExtraFilter.ALL -> base
        ExtraFilter.PINNED_ONLY -> base.filter { it.pinned }
        ExtraFilter.DUPLICATE_NUMBERS -> extraDuplicateGroups(base, byName = false).flatten()
        ExtraFilter.DUPLICATE_NAMES -> extraDuplicateGroups(base, byName = true).flatten()
    }
    return when (state.extraSort) {
        ExtraSort.NAME -> filtered
        ExtraSort.RECENT -> filtered.sortedWith(
            compareByDescending<ExtraContact> { it.pinned }
                .thenByDescending { it.createdAt }
        )
    }
}

fun extraGroups(state: UiState): List<List<ExtraContact>> = when (state.extraFilter) {
    ExtraFilter.DUPLICATE_NUMBERS -> extraDuplicateGroups(extraSearchBase(state), byName = false)
    ExtraFilter.DUPLICATE_NAMES -> extraDuplicateGroups(extraSearchBase(state), byName = true)
    else -> emptyList()
}

fun extraDuplicateGroups(list: List<ExtraContact>, byName: Boolean): List<List<ExtraContact>> =
    if (byName) DuplicateDetector.groupByNameSimilarity(list) { it.name }
    else DuplicateDetector.group(list) { DuplicateDetector.normalizePhone(it.phone) }

fun extraCount(state: UiState, filter: ExtraFilter): Int = when (filter) {
    ExtraFilter.ALL -> extraSearchBase(state).size
    ExtraFilter.PINNED_ONLY -> extraSearchBase(state).count { it.pinned }
    ExtraFilter.DUPLICATE_NUMBERS -> extraDuplicateGroups(extraSearchBase(state), false).sumOf { it.size }
    ExtraFilter.DUPLICATE_NAMES -> extraDuplicateGroups(extraSearchBase(state), true).sumOf { it.size }
}

/** How many (unfiltered) extra contacts carry each tag. */
fun tagCounts(state: UiState): Map<String, Int> =
    state.tags.associateWith { tag -> state.extra.count { tag in it.tags } }

/** Device contacts that survive: hidden stores -> storage filter -> search. */
fun deviceStorageVisible(state: UiState): List<DeviceContact> = state.device.filter {
    it.source !in state.hiddenStores &&
        (state.storageFilter == null || it.source == state.storageFilter) &&
        matches(state.deviceQuery, it.name, it.phone, it.typeLabel, it.source.label, it.email)
}

fun deviceVisibleList(state: UiState): List<DeviceContact> {
    val base = deviceStorageVisible(state)
    return when (state.mergeFilter) {
        MergeFilter.ALL -> base
        MergeFilter.DUPLICATE_NUMBERS -> deviceDuplicateGroups(base, byName = false).flatten()
        MergeFilter.DUPLICATE_NAMES -> deviceDuplicateGroups(base, byName = true).flatten()
    }
}

fun deviceDuplicateGroups(list: List<DeviceContact>, byName: Boolean): List<List<DeviceContact>> =
    if (byName) DuplicateDetector.groupByNameSimilarity(list) { it.name }
    else DuplicateDetector.group(list) { DuplicateDetector.normalizePhone(it.phone) }

fun mergeGroups(state: UiState): List<List<DeviceContact>> = when (state.mergeFilter) {
    MergeFilter.ALL -> emptyList()
    MergeFilter.DUPLICATE_NUMBERS -> deviceDuplicateGroups(deviceStorageVisible(state), byName = false)
    MergeFilter.DUPLICATE_NAMES -> deviceDuplicateGroups(deviceStorageVisible(state), byName = true)
}

fun mergeCount(state: UiState, filter: MergeFilter): Int {
    val base = deviceStorageVisible(state)
    return when (filter) {
        MergeFilter.ALL -> base.size
        MergeFilter.DUPLICATE_NUMBERS -> deviceDuplicateGroups(base, false).sumOf { it.size }
        MergeFilter.DUPLICATE_NAMES -> deviceDuplicateGroups(base, true).sumOf { it.size }
    }
}

fun storageCounts(state: UiState): Map<ContactSource, Int> =
    ContactSource.entries.associateWith { source -> state.device.count { it.source == source } }

// ---------------------------------------------------------------------------
// ViewModel
// ---------------------------------------------------------------------------

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val db = ContactDb(app)
    private val reader = DeviceContactsReader(app)
    private val prefs = Prefs(app)

    private val _state = MutableStateFlow(
        UiState(
            dark = resolveDark(prefs.themeMode),
            themeMode = prefs.themeMode,
            hiddenStores = prefs.hiddenStores
                .mapNotNull { name -> runCatching { ContactSource.valueOf(name) }.getOrNull() }
                .toSet()
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var deviceObserver: ContentObserver? = null
    private var deviceReloadJob: Job? = null
    private var noticesShown = false

    init {
        refreshExtra()
        refreshTags()
        _state.update { it.copy(hasPermission = hasContactsPermission()) }
        // Registering the contacts observer is not needed for the first
        // frame; keep startup as light as possible on low-end phones.
        viewModelScope.launch {
            delay(1_500)
            registerDeviceObserver()
        }
    }

    override fun onCleared() {
        deviceObserver?.let {
            getApplication<Application>().contentResolver.unregisterContentObserver(it)
        }
        super.onCleared()
    }

    // ---- permissions -----------------------------------------------------

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(), android.Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    /** WRITE_CONTACTS is needed for every write into the phone's contacts. */
    fun hasWriteContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(), android.Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    fun hasCallPermission(): Boolean =
        IntentHelper.hasCallPermission(getApplication())

    fun onPermissionResult(granted: Boolean) {
        _state.update { it.copy(hasPermission = granted) }
        if (granted) {
            registerDeviceObserver()
            loadDeviceContacts()
        } else {
            say("Contacts permission denied")
        }
    }

    /**
     * True when device writes are allowed. When false it also tells the user
     * why the save/copy/move did not happen, instead of failing silently.
     */
    private fun requireWritePermission(): Boolean {
        if (hasWriteContactsPermission()) return true
        say("WRITE_CONTACTS permission is off — grant it from the Device tab to save to the phone")
        return false
    }

    // ---- theme / filters -------------------------------------------------

    private fun resolveDark(mode: ThemeMode): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> {
            val nightMask = getApplication<Application>().resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK
            nightMask == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode, dark = resolveDark(mode)) }
    }

    /** Cycles System -> Dark -> Light (header toggle). */
    fun cycleTheme() {
        val next = when (_state.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
        say("Theme: ${next.label}")
    }

    fun selectTab(index: Int) = _state.update { it.copy(tab = index) }
    fun setExtraQuery(q: String) = _state.update { it.copy(extraQuery = q) }
    fun setDeviceQuery(q: String) = _state.update { it.copy(deviceQuery = q) }
    fun setExtraFilter(f: ExtraFilter) = _state.update { it.copy(extraFilter = f) }
    fun setExtraSort(s: ExtraSort) = _state.update { it.copy(extraSort = s) }
    fun setTagFilter(tag: String?) = _state.update { it.copy(tagFilter = tag) }
    fun setStorageFilter(s: ContactSource?) = _state.update { it.copy(storageFilter = s) }
    fun setMergeFilter(f: MergeFilter) = _state.update { it.copy(mergeFilter = f) }

    fun toggleHiddenStore(source: ContactSource) {
        val current = _state.value.hiddenStores
        val next = if (source in current) current - source else current + source
        prefs.hiddenStores = next.map { it.name }.toSet()
        _state.update { it.copy(hiddenStores = next) }
    }

    fun clearMessage() = _state.update { it.copy(message = null, pendingUndo = emptyList()) }
    private fun say(msg: String) = _state.update { it.copy(message = msg, pendingUndo = emptyList()) }

    /** Shows a plain message (no undo) — e.g. a permission explanation. */
    fun showMessage(msg: String) = say(msg)

    /** Message with a delete-undo payload attached (Snackbar Undo button). */
    private fun sayWithUndo(msg: String, deleted: List<ExtraContact>) =
        _state.update { it.copy(message = msg, pendingUndo = deleted) }

    fun clearPendingUndo() = _state.update { it.copy(pendingUndo = emptyList()) }

    // ---- tags ------------------------------------------------------------

    fun refreshTags() = viewModelScope.launch {
        val list = withContext(Dispatchers.IO) { db.allTags() }
        _state.update { it.copy(tags = list) }
    }

    fun addTag(name: String) {
        val clean = com.spdev22.extracontacts.data.Tags.clean(name)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.addTag(clean) }
            refreshTags()
        }
    }

    fun renameTag(oldName: String, newName: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { db.renameTag(oldName, newName) }
            if (ok) {
                _state.update { if (it.tagFilter == oldName) it.copy(tagFilter = newName) else it }
                refreshTags()
                refreshExtra()
                say("Renamed \"$oldName\" to \"$newName\"")
            } else {
                say("Could not rename \"$oldName\" — check the new name")
            }
        }
    }

    fun deleteTag(name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteTag(name) }
            _state.update { if (it.tagFilter == name) it.copy(tagFilter = null) else it }
            refreshTags()
            refreshExtra()
            say("Removed tag \"$name\"")
        }
    }

    // ---- selection (batch delete / move) --------------------------------

    fun toggleExtraSelection(id: Long) = _state.update {
        it.copy(extraSelection = if (id in it.extraSelection) it.extraSelection - id else it.extraSelection + id)
    }

    fun toggleDeviceSelection(id: Long) = _state.update {
        it.copy(deviceSelection = if (id in it.deviceSelection) it.deviceSelection - id else it.deviceSelection + id)
    }

    /** Selects every contact currently visible on the active tab. */
    fun selectAllVisible() {
        val s = _state.value
        if (s.tab == 0) {
            val ids = extraVisibleList(s).map { it.id }.toSet()
            _state.update { it.copy(extraSelection = ids) }
        } else {
            val ids = deviceVisibleList(s).map { it.contactId }.toSet()
            _state.update { it.copy(deviceSelection = ids) }
        }
    }

    fun clearSelection() = _state.update { it.copy(extraSelection = emptySet(), deviceSelection = emptySet()) }

    // ---- extra contacts --------------------------------------------------

    fun refreshExtra() = viewModelScope.launch {
        val list = withContext(Dispatchers.IO) { db.all() }
        _state.update { it.copy(extra = list) }
        checkNotices()
    }

    /**
     * Once per launch: today's birthdays (if the reminder is on), otherwise
     * the "backup nahi hua 7 din se" reminder. Both are offline, in-app only.
     */
    private fun checkNotices() {
        if (noticesShown) return
        noticesShown = true
        val s = _state.value
        if (prefs.birthdayReminderEnabled) {
            val today = s.extra.filter { Birthday.isToday(it.birthday) }.map { it.name }
            if (today.isNotEmpty()) {
                say("🎂 Birthday today: ${today.joinToString(", ")}")
                return
            }
        }
        val last = prefs.lastBackupAt
        if (last == 0L || System.currentTimeMillis() - last > 7L * 24 * 60 * 60 * 1000) {
            say("No backup in 7 days — export a backup from Import & Export")
        }
    }

    fun setBirthdayReminderEnabled(enabled: Boolean) {
        prefs.birthdayReminderEnabled = enabled
    }

    fun isBirthdayReminderEnabled(): Boolean = prefs.birthdayReminderEnabled

    /** Called after any successful export — any format counts as a backup. */
    fun markBackupDone() {
        prefs.lastBackupAt = System.currentTimeMillis()
    }

    fun addExtra(
        name: String, phone: String, tags: List<String>, notes: String,
        email: String = "", birthday: String = ""
    ) {
        if (name.isBlank() && phone.isBlank()) { say("Enter a name or number"); return }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.insert(
                    ExtraContact(
                        name = name.trim().ifBlank { phone.trim() },
                        phone = PhoneUtils.normalize(phone),
                        tags = tags,
                        notes = notes.trim(),
                        email = email.trim(),
                        birthday = birthday
                    )
                )
                tags.forEach { db.addTag(it) }
            }
            refreshExtra()
            refreshTags()
            say("Saved to Extra Contacts")
        }
    }

    fun updateExtra(contact: ExtraContact) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.update(
                    contact.copy(
                        name = contact.name.trim(),
                        phone = PhoneUtils.normalize(contact.phone),
                        email = contact.email.trim()
                    )
                )
                contact.tags.forEach { db.addTag(it) }
            }
            refreshExtra()
            refreshTags()
            say("Contact updated")
        }
    }

    fun deleteExtra(contact: ExtraContact) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.delete(contact.id) }
            _state.update { it.copy(extraSelection = it.extraSelection - contact.id) }
            refreshExtra()
            sayWithUndo("Deleted ${contact.name}", listOf(contact))
        }
    }

    fun deleteExtraBatch() {
        val selected = _state.value.extra.filter { it.id in _state.value.extraSelection }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteBatch(selected.map { it.id }) }
            _state.update { it.copy(extraSelection = emptySet()) }
            refreshExtra()
            sayWithUndo("Deleted ${selected.size} contact(s)", selected)
        }
    }

    /** Restores the contacts from the last delete / merge (Snackbar Undo). */
    fun undoDelete() {
        val deleted = _state.value.pendingUndo
        if (deleted.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.restoreAll(deleted) }
            _state.update { it.copy(pendingUndo = emptyList()) }
            refreshExtra()
            say("Restored ${deleted.size} contact(s)")
        }
    }

    fun togglePin(contact: ExtraContact) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.setPinned(contact.id, !contact.pinned) }
            refreshExtra()
        }
    }

    /**
     * One device contact may appear as several rows (one per number). Group
     * them: the first row is the main number, the rest become extra numbers,
     * and the device email is kept.
     */
    private fun deviceRowsToExtra(rows: List<DeviceContact>): ExtraContact {
        val first = rows.first()
        val primary = PhoneUtils.normalize(first.phone)
        val extraPhones = rows.drop(1).map { PhoneUtils.normalize(it.phone) }
            .filter { it.isNotEmpty() && it != primary }.distinct()
        return ExtraContact(
            name = first.name,
            phone = primary,
            email = rows.firstOrNull { it.email.isNotBlank() }?.email.orEmpty(),
            extraPhones = extraPhones
        )
    }

    fun saveDeviceContact(dc: DeviceContact) {
        viewModelScope.launch {
            val rows = _state.value.device.filter { it.contactId == dc.contactId }
            val toSave = deviceRowsToExtra(if (rows.isEmpty()) listOf(dc) else rows)
            val exists = withContext(Dispatchers.IO) {
                db.all().any {
                    PhoneUtils.matchKey(it.phone) == PhoneUtils.matchKey(toSave.phone)
                }
            }
            if (exists) { say("Already in Extra Contacts"); return@launch }
            withContext(Dispatchers.IO) { db.insert(toSave) }
            refreshExtra()
            say("Saved ${dc.name} to Extra Contacts")
        }
    }

    /** SAVE (single contact): adds to the phone book, keeps the Extra contact. */
    fun saveExtraToDevice(contact: ExtraContact) {
        if (!requireWritePermission()) return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                reader.addContact(
                    contact.name, contact.phone,
                    contact.email.ifBlank { null }, contact.extraPhones
                )
            }
            loadDeviceContacts()
            say(
                if (ok) "Saved ${contact.name} to Device Contacts"
                else "Could not save to device"
            )
        }
    }

    /** COPY (batch): selected Extra contacts -> Device. Originals stay put. */
    fun copyExtraToDeviceBatch() {
        if (!requireWritePermission()) return
        val s = _state.value
        val selected = s.extra.filter { it.id in s.extraSelection }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                var n = 0
                for (c in selected) {
                    if (reader.addContact(c.name, c.phone, c.email.ifBlank { null }, c.extraPhones)) n++
                }
                n
            }
            _state.update { it.copy(extraSelection = emptySet()) }
            loadDeviceContacts()
            say(
                if (copied == 0) "Could not copy to device"
                else if (copied < selected.size) "Copied $copied of ${selected.size} to Device Contacts"
                else "Copied $copied to Device Contacts"
            )
        }
    }

    /** COPY (batch): selected Device contacts -> Extra. Originals stay on the phone. */
    fun copyDeviceToExtraBatch() {
        val s = _state.value
        val selected = s.device.filter { it.contactId in s.deviceSelection }
            .distinctBy { it.contactId }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                val grouped = s.device.filter { it.contactId in s.deviceSelection }
                    .groupBy { it.contactId }
                var n = 0
                for ((_, rows) in grouped) {
                    if (db.insert(deviceRowsToExtra(rows)) != -1L) n++
                }
                n
            }
            _state.update { it.copy(deviceSelection = emptySet()) }
            refreshExtra()
            say("Copied $copied to Extra Contacts")
        }
    }

    /**
     * Import. "Skip duplicates" now skips ONLY on a number match (full
     * normalised number, country-code aware) — two different people who
     * share a name are no longer skipped. Categories from a JSON backup
     * (including orphans) are restored as well.
     */
    fun importContacts(
        contacts: List<ExtraContact>,
        skipDuplicates: Boolean,
        extraCategories: List<String> = emptyList()
    ) {
        if (contacts.isEmpty()) { say("Nothing to import"); return }
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                val existingNumbers = db.all()
                    .map { PhoneUtils.matchKey(it.phone) }.toSet()
                val seenInFile = HashSet<String>()
                val toAdd = if (!skipDuplicates) contacts else contacts.filter { c ->
                    val key = PhoneUtils.matchKey(c.phone)
                    val dup = key.isNotEmpty() &&
                        (key in existingNumbers || !seenInFile.add(key))
                    !dup
                }
                toAdd.flatMap { it.tags }.distinct().forEach { db.addTag(it) }
                extraCategories.forEach { db.addTag(it) }
                db.insertAll(toAdd)
            }
            refreshExtra()
            refreshTags()
            say("Imported $added contact(s)")
        }
    }

    /**
     * Merges a duplicate group into the kept contact. Nothing from the other
     * copies is dropped: their notes are appended, their categories are
     * unioned, their numbers become extra numbers, and the first email /
     * birthday found is kept. The removed copies stay available for Undo.
     */
    fun mergeExtraGroup(group: List<ExtraContact>, keepId: Long) {
        val keep = group.firstOrNull { it.id == keepId } ?: return
        val others = group.filter { it.id != keepId }
        if (others.isEmpty()) return
        viewModelScope.launch {
            val merged = keep.copy(
                tags = (keep.tags + others.flatMap { it.tags }).distinctBy { it.lowercase() },
                notes = (listOf(keep.notes) + others.map { it.notes })
                    .map { it.trim() }.filter { it.isNotEmpty() }
                    .distinct().joinToString("\n"),
                email = keep.email.ifBlank {
                    others.firstOrNull { it.email.isNotBlank() }?.email.orEmpty()
                },
                extraPhones = (
                    keep.extraPhones + others.map { it.phone } +
                        others.flatMap { it.extraPhones }
                    ).map { PhoneUtils.normalize(it) }
                    .filter { it.isNotEmpty() && it != PhoneUtils.normalize(keep.phone) }
                    .distinct(),
                birthday = keep.birthday.ifBlank {
                    others.firstOrNull { it.birthday.isNotBlank() }?.birthday.orEmpty()
                },
                pinned = keep.pinned || others.any { it.pinned }
            )
            withContext(Dispatchers.IO) {
                db.update(merged)
                db.deleteBatch(others.map { it.id })
            }
            refreshExtra()
            sayWithUndo("Merged ${others.size} duplicate(s)", others)
        }
    }

    // ---- device contacts -------------------------------------------------

    fun loadDeviceContacts() {
        if (!hasContactsPermission()) {
            _state.update { it.copy(hasPermission = false) }
            return
        }
        _state.update { it.copy(loadingDevice = true, hasPermission = true) }
        viewModelScope.launch {
            // Heavy provider query off the main thread — this is what used to
            // crash the old build on a large address book.
            val list = withContext(Dispatchers.IO) { reader.load() }
            _state.update { it.copy(device = list, deviceLoaded = true, loadingDevice = false) }
        }
    }

    /**
     * Auto-refresh: when the phonebook changes outside the app (another app,
     * a sync, the system contacts app), the Device tab reloads itself after
     * a short debounce — no manual Reload needed any more.
     */
    private fun registerDeviceObserver() {
        if (deviceObserver != null) return
        // Registering an observer on the contacts provider itself requires
        // READ_CONTACTS / WRITE_CONTACTS — without permission it throws
        // SecurityException and crashes the app on launch. Only register
        // once permission is granted (see onPermissionResult).
        if (!hasContactsPermission()) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (!hasContactsPermission()) return
                deviceReloadJob?.cancel()
                deviceReloadJob = viewModelScope.launch {
                    delay(600)
                    loadDeviceContacts()
                }
            }
        }
        runCatching {
            getApplication<Application>().contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI, true, observer
            )
        }.onSuccess { deviceObserver = observer }
    }

    fun deleteDeviceContact(dc: DeviceContact) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { reader.deleteContact(dc.contactId) }
            loadDeviceContacts()
            say("Removed ${dc.name} from device")
        }
    }

    fun deleteDeviceBatch() {
        val ids = _state.value.deviceSelection.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { reader.deleteBatch(ids) }
            _state.update { it.copy(deviceSelection = emptySet()) }
            loadDeviceContacts()
            say("Removed $removed contact(s) from device")
        }
    }

    /** Keeps [keepContactId] on the device and deletes the other copies. */
    fun mergeDeviceGroup(group: List<DeviceContact>, keepContactId: Long) {
        val ids = group.map { it.contactId }.filter { it != keepContactId }.toSet()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { reader.deleteBatch(ids) }
            loadDeviceContacts()
            say(if (removed == 0) "Nothing merged" else "Merged $removed duplicate(s)")
        }
    }

    fun addDeviceContact(name: String, number: String, email: String) {
        if (!requireWritePermission()) return
        if (name.isBlank() || number.isBlank()) { say("Enter a name and number"); return }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                reader.addContact(name, number, email.ifBlank { null })
            }
            loadDeviceContacts()
            say(if (ok) "Added to device contacts" else "Could not add to device")
        }
    }

    // ---- move between tabs ----------------------------------------------

    /** Extra -> Device: writes to the phone book, then removes from Extra. */
    fun moveExtraToDevice() {
        if (!requireWritePermission()) return
        val s = _state.value
        val selected = s.extra.filter { it.id in s.extraSelection }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val moved = withContext(Dispatchers.IO) {
                val okIds = ArrayList<Long>()
                for (c in selected) {
                    if (reader.addContact(c.name, c.phone, c.email.ifBlank { null }, c.extraPhones)) {
                        okIds.add(c.id)
                    }
                }
                if (okIds.isNotEmpty()) db.deleteBatch(okIds)
                okIds.size
            }
            _state.update { it.copy(extraSelection = emptySet()) }
            refreshExtra()
            loadDeviceContacts()
            say(
                when {
                    moved == 0 -> "Could not move to device"
                    moved < selected.size -> "Moved $moved of ${selected.size} — the rest could not be saved"
                    else -> "Moved $moved to Device Contacts"
                }
            )
        }
    }

    /**
     * Device -> Extra: saves into the private list, then removes from the
     * phone. Only contacts that were actually inserted are deleted from the
     * device — an insert failure never deletes the source — and the message
     * reports the real moved count.
     */
    fun moveDeviceToExtra() {
        val s = _state.value
        val grouped = s.device.filter { it.contactId in s.deviceSelection }
            .groupBy { it.contactId }
        if (grouped.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                var moved = 0
                var failedInsert = 0
                var failedDelete = 0
                for ((contactId, rows) in grouped) {
                    val extra = deviceRowsToExtra(rows)
                    if (db.insert(extra) == -1L) {
                        failedInsert++
                        continue
                    }
                    if (reader.deleteContact(contactId)) moved++ else failedDelete++
                }
                Triple(moved, failedInsert, failedDelete)
            }
            val (moved, failedInsert, failedDelete) = result
            _state.update { it.copy(deviceSelection = emptySet()) }
            refreshExtra()
            loadDeviceContacts()
            say(
                when {
                    moved == 0 && failedInsert > 0 -> "Could not move — nothing was saved"
                    failedDelete > 0 -> "Moved $moved to Extra Contacts, but $failedDelete could not be removed from the device"
                    failedInsert > 0 -> "Moved $moved to Extra Contacts ($failedInsert could not be saved)"
                    else -> "Moved $moved to Extra Contacts"
                }
            )
        }
    }

    // ---- export ----------------------------------------------------------

    fun exportText(format: ExportFormat): String {
        val list = _state.value.extra
        return when (format) {
            ExportFormat.VCF -> ContactIO.toVCard(list)
            ExportFormat.CSV -> ContactIO.toCsv(list)
            ExportFormat.JSON -> ContactIO.toJson(list, _state.value.tags)
        }
    }
}
