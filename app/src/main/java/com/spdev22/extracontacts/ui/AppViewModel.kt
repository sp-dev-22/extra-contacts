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
import com.spdev22.extracontacts.data.ContactKind
import com.spdev22.extracontacts.data.ContactSnapshot
import com.spdev22.extracontacts.data.ContactSource
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.data.LifeLimit
import com.spdev22.extracontacts.data.Prefs
import com.spdev22.extracontacts.data.StorageKind
import com.spdev22.extracontacts.data.TSpaceItem
import com.spdev22.extracontacts.data.TSpaceLogic
import com.spdev22.extracontacts.data.TSpaceOriginalState
import com.spdev22.extracontacts.data.TSpaceSpace
import com.spdev22.extracontacts.data.Tags
import com.spdev22.extracontacts.data.ThemeMode
import com.spdev22.extracontacts.data.TrashItem
import com.spdev22.extracontacts.util.ContactIO
import com.spdev22.extracontacts.util.ContactOperations
import com.spdev22.extracontacts.util.DeviceContactsReader
import com.spdev22.extracontacts.util.DuplicateDetector
import com.spdev22.extracontacts.util.IntentHelper
import com.spdev22.extracontacts.util.PhoneUtils
import com.spdev22.extracontacts.util.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ExtraFilter(val label: String) {
    ALL("All"),
    DUPLICATE_NUMBERS("Dup No."),
    DUPLICATE_NAMES("Dup Name"),
    PINNED_ONLY("Pinned")
}

enum class MergeFilter(val label: String) {
    ALL("All"),
    DUPLICATE_NUMBERS("Dup No."),
    DUPLICATE_NAMES("Dup Name")
}

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    VCF("vCard", "vcf", "text/x-vcard"),
    CSV("CSV", "csv", "text/comma-separated-values"),
    JSON("JSON", "json", "application/json")
}

enum class ExtraSort(val label: String) {
    NAME("Name"),
    RECENT("Recent")
}

enum class TransferMode(val label: String) {
    COPY("Copy"),
    MOVE("Move")
}

data class UiState(
    val dark: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val tab: Int = 0,
    val labsSection: String = "trash",
    val extra: List<ExtraContact> = emptyList(),
    val tags: List<String> = emptyList(),
    val device: List<DeviceContact> = emptyList(),
    val storages: List<ContactStorage> = listOf(ContactStorage.EXTRA, ContactStorage.PHONE),
    val deviceLoaded: Boolean = false,
    val loadingDevice: Boolean = false,
    val hasPermission: Boolean = false,
    val extraQuery: String = "",
    val deviceQuery: String = "",
    val extraFilter: ExtraFilter = ExtraFilter.ALL,
    val extraSort: ExtraSort = ExtraSort.NAME,
    val tagFilter: String? = null,
    val deviceTagFilter: String? = null,
    val storageKeyFilter: String? = null,
    val hiddenStorageKeys: Set<String> = emptySet(),
    val hiddenKinds: Set<StorageKind> = emptySet(),
    val mergeFilter: MergeFilter = MergeFilter.ALL,
    val extraSelection: Set<Long> = emptySet(),
    /** Selected Phonebook rawContactIds (never aggregate contactIds). */
    val deviceSelection: Set<Long> = emptySet(),
    val defaultStorageKey: String = ContactStorage.EXTRA.key,
    val trash: List<TrashItem> = emptyList(),
    val lifeLimits: List<LifeLimit> = emptyList(),
    /** Staged items across ALL named T-Spaces; scope via [currentTSpaceItems]. */
    val tSpace: List<TSpaceItem> = emptyList(),
    val tSpaces: List<TSpaceSpace> = emptyList(),
    val selectedTSpaceId: Long = 0L,
    val tSpaceQuery: String = "",
    val tSpaceSelection: Set<Long> = emptySet(),
    val message: String? = null,
    val pendingUndoTrashIds: List<Long> = emptyList()
) {
    fun storageByKey(key: String?): ContactStorage? =
        storages.firstOrNull { it.key == key }

    /** Stored default if still available/writable, otherwise Extra. */
    fun effectiveDefaultStorage(): ContactStorage =
        storageByKey(defaultStorageKey)?.takeIf { it.canWrite } ?: ContactStorage.EXTRA
}

private fun matches(query: String, vararg fields: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase()
    return fields.any { it.lowercase().contains(q) }
}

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
    ExtraFilter.DUPLICATE_NUMBERS ->
        extraDuplicateGroups(extraSearchBase(state), false).sumOf { it.size }
    ExtraFilter.DUPLICATE_NAMES ->
        extraDuplicateGroups(extraSearchBase(state), true).sumOf { it.size }
}

fun tagCounts(state: UiState): Map<String, Int> =
    state.tags.associateWith { tag ->
        state.extra.count { c -> c.tags.any { Tags.same(it, tag) } } +
            state.device.count { c -> c.categories.any { Tags.same(it, tag) } }
    }

fun deviceTagCount(state: UiState, tag: String?): Int =
    if (tag == null) state.device.size
    else state.device.count { c -> c.categories.any { Tags.same(it, tag) } }

fun isStorageHidden(state: UiState, storage: ContactStorage): Boolean =
    storage.key in state.hiddenStorageKeys || storage.kind in state.hiddenKinds

fun deviceStorageVisible(state: UiState): List<DeviceContact> {
    val categoryFilter = state.deviceTagFilter
    return state.device.filter {
        !isStorageHidden(state, it.storage) &&
            (state.storageKeyFilter == null || it.storage.key == state.storageKeyFilter) &&
            (categoryFilter == null ||
                it.categories.any { category -> Tags.same(category, categoryFilter) }) &&
            matches(
                state.deviceQuery, it.name, it.phone, it.extraPhones.joinToString(" "),
                it.typeLabel, it.storage.label, it.email,
                it.categories.joinToString(" "), it.notes, it.organization
            )
    }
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
    MergeFilter.DUPLICATE_NUMBERS ->
        deviceDuplicateGroups(deviceStorageVisible(state), byName = false)
    MergeFilter.DUPLICATE_NAMES ->
        deviceDuplicateGroups(deviceStorageVisible(state), byName = true)
}

fun mergeCount(state: UiState, filter: MergeFilter): Int {
    val base = deviceStorageVisible(state)
    return when (filter) {
        MergeFilter.ALL -> base.size
        MergeFilter.DUPLICATE_NUMBERS ->
            deviceDuplicateGroups(base, false).sumOf { it.size }
        MergeFilter.DUPLICATE_NAMES ->
            deviceDuplicateGroups(base, true).sumOf { it.size }
    }
}

/** The selected named T-Space, falling back to the first space. */
fun selectedTSpace(state: UiState): TSpaceSpace? =
    state.tSpaces.firstOrNull { it.id == state.selectedTSpaceId }
        ?: state.tSpaces.firstOrNull()

/** Staged items in the selected space only. */
fun currentTSpaceItems(state: UiState): List<TSpaceItem> {
    val spaceId = selectedTSpace(state)?.id ?: return state.tSpace
    return state.tSpace.filter { it.spaceId == spaceId }
}

fun tSpaceVisibleList(state: UiState): List<TSpaceItem> =
    currentTSpaceItems(state)
        .filter { TSpaceLogic.matchesQuery(it.snapshot, state.tSpaceQuery) }

fun storageCounts(state: UiState): Map<ContactSource, Int> =
    ContactSource.entries.associateWith { source ->
        state.device.count { it.source == source }
    }

/** One contact from any storage, used by Labs transfer/merge preview. */
data class UnifiedContact(
    val snapshot: ContactSnapshot,
    val storage: ContactStorage,
    val extra: ExtraContact? = null,
    val device: DeviceContact? = null
) {
    val key: String
        get() = if (extra != null) "extra-" + extra.id else "raw-" + (device?.rawContactId ?: 0L)
    val name: String get() = snapshot.name
    val phone: String get() = snapshot.phone
}

fun unifiedContacts(state: UiState, selectedStorageKeys: Set<String>): List<UnifiedContact> {
    val out = ArrayList<UnifiedContact>()
    if (ContactStorage.EXTRA.key in selectedStorageKeys) {
        val storage = state.storageByKey(ContactStorage.EXTRA.key) ?: ContactStorage.EXTRA
        for (contact in state.extra) {
            out.add(UnifiedContact(ContactSnapshot.fromExtra(contact), storage, extra = contact))
        }
    }
    for (contact in state.device) {
        if (contact.storage.key in selectedStorageKeys) {
            val storage = state.storageByKey(contact.storage.key) ?: contact.storage
            out.add(
                UnifiedContact(
                    ContactSnapshot.fromDevice(contact), storage, device = contact
                )
            )
        }
    }
    return out
}

fun advancedDuplicateGroups(
    contacts: List<UnifiedContact>,
    byName: Boolean
): List<List<UnifiedContact>> {
    if (contacts.size < 2) return emptyList()
    val parent = IntArray(contacts.size) { it }
    fun find(x: Int): Int {
        var root = x
        while (parent[root] != root) root = parent[root]
        var current = x
        while (parent[current] != root) {
            val next = parent[current]
            parent[current] = root
            current = next
        }
        return root
    }
    fun union(a: Int, b: Int) {
        val ra = find(a)
        val rb = find(b)
        if (ra != rb) parent[rb] = ra
    }

    if (byName) {
        val buckets = contacts.indices.groupBy {
            DuplicateDetector.normalizeName(contacts[it].name)
                .split(" ").firstOrNull().orEmpty()
        }
        for ((_, indexes) in buckets) {
            for (i in indexes.indices) {
                for (j in i + 1 until indexes.size) {
                    val a = indexes[i]
                    val b = indexes[j]
                    if (DuplicateDetector.similarNames(contacts[a].name, contacts[b].name)) {
                        union(a, b)
                    }
                }
            }
        }
    } else {
        val firstByNumber = HashMap<String, Int>()
        contacts.forEachIndexed { index, contact ->
            for (phone in contact.snapshot.phones) {
                val key = PhoneUtils.matchKey(phone)
                if (key.isBlank()) continue
                val first = firstByNumber[key]
                if (first == null) firstByNumber[key] = index else union(first, index)
            }
        }
    }

    return contacts.indices
        .groupBy { find(it) }
        .values
        .filter { it.size > 1 }
        .map { indexes -> indexes.map { contacts[it] } }
        .sortedByDescending { it.size }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val db = ContactDb(app)
    private val reader = DeviceContactsReader(app)
    private val prefs = Prefs(app)

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var deviceObserver: ContentObserver? = null
    private var deviceReloadJob: Job? = null
    private var noticesShown = false

    private fun initialState(): UiState {
        val hiddenKeys = HashSet<String>()
        val hiddenKinds = HashSet<StorageKind>()
        for (value in prefs.hiddenStores) {
            val parsed = ContactStorage.parseKey(value)
            if (parsed != null) {
                hiddenKeys.add(parsed.key)
            } else {
                runCatching { ContactSource.valueOf(value) }.getOrNull()
                    ?.let { hiddenKinds.add(it.kind) }
            }
        }
        return UiState(
            dark = resolveDark(prefs.themeMode),
            themeMode = prefs.themeMode,
            hiddenStorageKeys = hiddenKeys,
            hiddenKinds = hiddenKinds,
            defaultStorageKey = prefs.defaultStorageKey
        )
    }

    init {
        _state.update { it.copy(hasPermission = hasContactsPermission()) }
        refreshAll()
        viewModelScope.launch {
            delay(700)
            withContext(Dispatchers.IO) {
                runCatching { ReminderScheduler.scheduleAll(getApplication()) }
            }
            delay(800)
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

    fun hasWriteContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            getApplication(), android.Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    fun hasCallPermission(): Boolean = IntentHelper.hasCallPermission(getApplication())

    fun onPermissionResult(granted: Boolean) {
        _state.update { it.copy(hasPermission = granted) }
        if (granted) {
            registerDeviceObserver()
            loadDeviceContacts()
        } else {
            say("Contacts permission denied")
        }
    }

    private fun requireWritePermission(): Boolean {
        if (hasWriteContactsPermission()) return true
        say("WRITE_CONTACTS is off — grant it in Phonebook Contacts")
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

    fun cycleTheme() {
        val next = when (_state.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
        say("Theme: ${next.label}")
    }

    fun selectTab(index: Int) = _state.update { it.copy(tab = index.coerceIn(0, 2)) }
    fun setLabsSection(section: String) = _state.update { it.copy(labsSection = section) }
    fun setExtraQuery(q: String) = _state.update { it.copy(extraQuery = q) }
    fun setDeviceQuery(q: String) = _state.update { it.copy(deviceQuery = q) }
    fun setExtraFilter(f: ExtraFilter) = _state.update { it.copy(extraFilter = f) }
    fun setExtraSort(s: ExtraSort) = _state.update { it.copy(extraSort = s) }
    fun setTagFilter(tag: String?) = _state.update { it.copy(tagFilter = tag) }
    fun setDeviceTagFilter(tag: String?) =
        _state.update { it.copy(deviceTagFilter = tag) }
    fun setStorageKeyFilter(key: String?) = _state.update { it.copy(storageKeyFilter = key) }
    fun setMergeFilter(f: MergeFilter) = _state.update { it.copy(mergeFilter = f) }
    fun setTSpaceQuery(q: String) = _state.update { it.copy(tSpaceQuery = q) }

    fun toggleHiddenStorage(storage: ContactStorage) {
        val current = _state.value
        val hidden = isStorageHidden(current, storage)
        val nextKeys = current.hiddenStorageKeys.toMutableSet()
        val nextKinds = current.hiddenKinds.toMutableSet()
        if (hidden) {
            nextKeys.remove(storage.key)
            nextKinds.remove(storage.kind)
        } else {
            nextKeys.add(storage.key)
        }
        prefs.hiddenStores = nextKeys
        _state.update { it.copy(hiddenStorageKeys = nextKeys, hiddenKinds = nextKinds) }
    }

    fun clearMessage() =
        _state.update { it.copy(message = null, pendingUndoTrashIds = emptyList()) }

    private fun say(msg: String) =
        _state.update { it.copy(message = msg, pendingUndoTrashIds = emptyList()) }

    fun showMessage(msg: String) = say(msg)

    private fun sayWithUndo(msg: String, trashIds: List<Long>) =
        _state.update { it.copy(message = msg, pendingUndoTrashIds = trashIds) }

    // ---- refresh ---------------------------------------------------------

    fun refreshAll() {
        refreshExtra()
        refreshTags()
        refreshTSpace()
        if (hasContactsPermission()) loadDeviceContacts()
    }

    fun refreshTSpace() = viewModelScope.launch {
        val (spaces, items) = withContext(Dispatchers.IO) {
            db.tSpaceSpaces() to db.tSpaceItems()
        }
        _state.update { state ->
            val selectedId = when {
                spaces.any { it.id == state.selectedTSpaceId } ->
                    state.selectedTSpaceId
                spaces.any { it.id == prefs.selectedTSpaceId } ->
                    prefs.selectedTSpaceId
                else -> spaces.firstOrNull()?.id ?: 0L
            }
            if (selectedId > 0L) prefs.selectedTSpaceId = selectedId
            val currentIds = items
                .filter { it.spaceId == selectedId }
                .map { it.id }.toSet()
            state.copy(
                tSpaces = spaces,
                selectedTSpaceId = selectedId,
                tSpace = items,
                tSpaceSelection = state.tSpaceSelection.intersect(currentIds)
            )
        }
    }

    /** Switches the active named T-Space; selection is per-space. */
    fun selectTSpace(spaceId: Long) {
        if (_state.value.tSpaces.none { it.id == spaceId }) return
        prefs.selectedTSpaceId = spaceId
        _state.update {
            it.copy(selectedTSpaceId = spaceId, tSpaceSelection = emptySet())
        }
    }

    fun createTSpaceSpace(name: String) {
        val clean = TSpaceLogic.cleanSpaceName(name)
        val error = TSpaceLogic.spaceNameError(clean, _state.value.tSpaces)
        if (error != null) {
            say(error)
            return
        }
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { db.createTSpaceSpace(clean) }
            if (id == -1L) {
                say("\"$clean\" already exists")
            } else {
                prefs.selectedTSpaceId = id
                _state.update {
                    it.copy(selectedTSpaceId = id, tSpaceSelection = emptySet())
                }
                refreshTSpace()
                say("Created T-Space \"$clean\"")
            }
        }
    }

    fun renameTSpaceSpace(spaceId: Long, name: String) {
        val clean = TSpaceLogic.cleanSpaceName(name)
        val error = TSpaceLogic.spaceNameError(
            clean, _state.value.tSpaces, excludeSpaceId = spaceId
        )
        if (error != null) {
            say(error)
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                db.renameTSpaceSpace(spaceId, clean)
            }
            refreshTSpace()
            say(if (ok) "Renamed T-Space to \"$clean\"" else "Could not rename T-Space")
        }
    }

    /**
     * Deletes a space and its staged copies. UI confirms first, stating the
     * staged-copy count; originals are never touched. Last space is kept.
     */
    fun deleteTSpaceSpace(spaceId: Long) {
        val space = _state.value.tSpaces.firstOrNull { it.id == spaceId } ?: return
        if (_state.value.tSpaces.size <= 1) {
            say("Keep at least one T-Space")
            return
        }
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { db.deleteTSpaceSpace(spaceId) }
            if (removed < 0) {
                say("Could not delete T-Space \"${space.name}\"")
            } else {
                _state.update { it.copy(tSpaceSelection = emptySet()) }
                refreshTSpace()
                say(
                    "Deleted T-Space \"${space.name}\" and $removed staged " +
                        "copy/copies · originals unchanged"
                )
            }
        }
    }

    fun refreshExtra() = viewModelScope.launch {
        val data = withContext(Dispatchers.IO) {
            Triple(db.all(), db.trashItems(), db.lifeLimits())
        }
        val (extra, trash, limits) = data
        val lifeByExtra = limits
            .filter { it.kind == ContactKind.EXTRA }
            .associate { it.extraId to it.dueAt }
        _state.update { state ->
            state.copy(
                extra = extra.map { it.copy(lifeLimitAt = lifeByExtra[it.id] ?: 0L) },
                trash = trash,
                lifeLimits = limits,
                storages = state.storages.map {
                    if (it.isExtra) it.withCount(extra.size) else it
                }
            )
        }
        checkNotices()
    }

    fun refreshTrashAndLife() = viewModelScope.launch {
        val data = withContext(Dispatchers.IO) { db.trashItems() to db.lifeLimits() }
        val (trash, limits) = data
        val lifeByExtra = limits
            .filter { it.kind == ContactKind.EXTRA }
            .associate { it.extraId to it.dueAt }
        val lifeByRaw = limits
            .filter { it.kind == ContactKind.PHONEBOOK }
            .associate { it.rawContactId to it.dueAt }
        _state.update { state ->
            state.copy(
                trash = trash,
                lifeLimits = limits,
                extra = state.extra.map {
                    it.copy(lifeLimitAt = lifeByExtra[it.id] ?: 0L)
                },
                device = state.device.map {
                    it.copy(lifeLimitAt = lifeByRaw[it.rawContactId] ?: 0L)
                }
            )
        }
    }

    private fun scheduleReminders() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ReminderScheduler.scheduleAll(getApplication()) }
        }
    }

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
            say("No backup in 7 days — use Extra import/export")
        }
    }

    fun setBirthdayReminderEnabled(enabled: Boolean) {
        prefs.birthdayReminderEnabled = enabled
    }

    fun isBirthdayReminderEnabled(): Boolean = prefs.birthdayReminderEnabled

    fun markBackupDone() {
        prefs.lastBackupAt = System.currentTimeMillis()
    }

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
                _state.update { state ->
                    val extraFilter = state.tagFilter
                    val deviceFilter = state.deviceTagFilter
                    state.copy(
                        tagFilter = if (extraFilter != null &&
                            Tags.same(extraFilter, oldName)
                        ) newName else extraFilter,
                        deviceTagFilter = if (deviceFilter != null &&
                            Tags.same(deviceFilter, oldName)
                        ) newName else deviceFilter
                    )
                }
                refreshTags()
                refreshExtra()
                refreshTSpace()
                if (hasContactsPermission()) loadDeviceContacts()
                say("Renamed \"$oldName\" to \"$newName\"")
            } else {
                say("Could not rename \"$oldName\"")
            }
        }
    }

    fun deleteTag(name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteTag(name) }
            _state.update { state ->
                val extraFilter = state.tagFilter
                val deviceFilter = state.deviceTagFilter
                state.copy(
                    tagFilter = if (extraFilter != null &&
                        Tags.same(extraFilter, name)
                    ) null else extraFilter,
                    deviceTagFilter = if (deviceFilter != null &&
                        Tags.same(deviceFilter, name)
                    ) null else deviceFilter
                )
            }
            refreshTags()
            refreshExtra()
            refreshTSpace()
            if (hasContactsPermission()) loadDeviceContacts()
            say("Removed category \"$name\"")
        }
    }

    // ---- selection -------------------------------------------------------

    fun toggleExtraSelection(id: Long) = _state.update {
        it.copy(
            extraSelection = if (id in it.extraSelection) {
                it.extraSelection - id
            } else {
                it.extraSelection + id
            }
        )
    }

    fun toggleDeviceSelection(rawContactId: Long) = _state.update {
        it.copy(
            deviceSelection = if (rawContactId in it.deviceSelection) {
                it.deviceSelection - rawContactId
            } else {
                it.deviceSelection + rawContactId
            }
        )
    }

    fun selectAllVisible() {
        val s = _state.value
        when (s.tab) {
            0 -> _state.update {
                it.copy(extraSelection = extraVisibleList(s).map { c -> c.id }.toSet())
            }
            1 -> _state.update {
                it.copy(
                    deviceSelection = deviceVisibleList(s).map { c -> c.rawContactId }.toSet()
                )
            }
        }
    }

    fun clearSelection() = _state.update {
        it.copy(extraSelection = emptySet(), deviceSelection = emptySet())
    }

    fun toggleTSpaceSelection(id: Long) = _state.update {
        it.copy(
            tSpaceSelection = if (id in it.tSpaceSelection) {
                it.tSpaceSelection - id
            } else {
                it.tSpaceSelection + id
            }
        )
    }

    fun selectAllVisibleTSpace() {
        val s = _state.value
        _state.update {
            it.copy(tSpaceSelection = tSpaceVisibleList(s).map { item -> item.id }.toSet())
        }
    }

    fun clearTSpaceSelection() = _state.update { it.copy(tSpaceSelection = emptySet()) }

    // ---- Extra contacts --------------------------------------------------

    fun addExtra(
        name: String,
        phone: String,
        tags: List<String>,
        notes: String,
        email: String = "",
        birthday: String = "",
        lifeLimitAt: Long = 0L
    ) {
        if (name.isBlank() && phone.isBlank()) {
            say("Enter a name or number")
            return
        }
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) {
                val inserted = db.insert(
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
                if (inserted != -1L && lifeLimitAt > System.currentTimeMillis()) {
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.EXTRA,
                            extraId = inserted,
                            name = name.trim().ifBlank { phone.trim() },
                            phone = PhoneUtils.normalize(phone),
                            storageKey = ContactStorage.EXTRA.key,
                            storageLabel = "Extra",
                            dueAt = lifeLimitAt
                        )
                    )
                }
                inserted
            }
            refreshExtra()
            refreshTags()
            scheduleReminders()
            say(if (id == -1L) "Could not save" else "Saved to Extra")
        }
    }

    fun updateExtra(contact: ExtraContact, lifeLimitAt: Long = contact.lifeLimitAt) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val clean = contact.copy(
                    name = contact.name.trim(),
                    phone = PhoneUtils.normalize(contact.phone),
                    email = contact.email.trim(),
                    lifeLimitAt = lifeLimitAt
                )
                db.update(clean)
                clean.tags.forEach { db.addTag(it) }
                if (lifeLimitAt > System.currentTimeMillis()) {
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.EXTRA,
                            extraId = clean.id,
                            name = clean.name,
                            phone = clean.phone,
                            storageKey = ContactStorage.EXTRA.key,
                            storageLabel = "Extra",
                            dueAt = lifeLimitAt
                        )
                    )
                } else {
                    db.lifeLimitForExtra(clean.id)?.let {
                        ReminderScheduler.cancelLifeLimit(getApplication(), it.id)
                    }
                    db.deleteLifeLimitForExtra(clean.id)
                }
            }
            refreshExtra()
            refreshTags()
            scheduleReminders()
            say("Updated")
        }
    }

    fun deleteExtra(contact: ExtraContact) {
        viewModelScope.launch {
            val trashId = withContext(Dispatchers.IO) {
                db.moveExtraToTrash(
                    contact,
                    ContactOperations.autoDeleteAt(),
                    "Deleted"
                )
            }
            _state.update { it.copy(extraSelection = it.extraSelection - contact.id) }
            refreshExtra()
            scheduleReminders()
            if (trashId == -1L) {
                say("Could not delete ${contact.name}")
            } else {
                sayWithUndo("Moved ${contact.name} to Trash", listOf(trashId))
            }
        }
    }

    fun deleteExtraBatch() {
        val selected = _state.value.extra.filter { it.id in _state.value.extraSelection }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val trashIds = withContext(Dispatchers.IO) {
                db.moveExtraBatchToTrash(
                    selected,
                    ContactOperations.autoDeleteAt(),
                    "Deleted"
                )
            }
            _state.update { it.copy(extraSelection = emptySet()) }
            refreshExtra()
            scheduleReminders()
            sayWithUndo(
                "Moved ${trashIds.size} contact(s) to Trash",
                trashIds
            )
        }
    }

    fun undoDelete() {
        val ids = _state.value.pendingUndoTrashIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                var count = 0
                for (id in ids) {
                    val item = db.trashItem(id) ?: continue
                    val result = ContactOperations.restoreTrashItem(
                        getApplication(), db, reader, item
                    )
                    if (result.success) count++
                }
                count
            }
            _state.update { it.copy(pendingUndoTrashIds = emptyList()) }
            refreshAll()
            scheduleReminders()
            say("Restored $restored contact(s)")
        }
    }

    fun togglePin(contact: ExtraContact) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.setPinned(contact.id, !contact.pinned) }
            refreshExtra()
        }
    }

    fun mergeExtraGroup(group: List<ExtraContact>, keepId: Long) {
        val keep = group.firstOrNull { it.id == keepId } ?: return
        val others = group.filter { it.id != keepId }
        if (others.isEmpty()) return
        viewModelScope.launch {
            val merged = mergedSnapshot(
                (listOf(keep) + others).map { ContactSnapshot.fromExtra(it) },
                ContactSnapshot.fromExtra(keep)
            ).toExtraContact(keep.id).copy(
                pinned = keep.pinned || others.any { it.pinned },
                createdAt = keep.createdAt,
                lifeLimitAt = keep.lifeLimitAt
            )
            val trashIds = withContext(Dispatchers.IO) {
                db.update(merged)
                db.moveExtraBatchToTrash(
                    others,
                    ContactOperations.autoDeleteAt(),
                    "Duplicate merge"
                )
            }
            refreshExtra()
            scheduleReminders()
            sayWithUndo("Merged ${trashIds.size} duplicate(s) to Trash", trashIds)
        }
    }

    // ---- Phonebook contacts ---------------------------------------------

    fun loadDeviceContacts() {
        if (!hasContactsPermission()) {
            _state.update { it.copy(hasPermission = false) }
            return
        }
        _state.update { it.copy(loadingDevice = true, hasPermission = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val categoriesByRaw = db.phonebookCategories()
                val list = reader.load().map { contact ->
                    contact.copy(
                        categories = categoriesByRaw[contact.rawContactId].orEmpty()
                    )
                }
                val storages = reader.loadStorages(list)
                val limits = db.lifeLimits()
                Triple(list, storages, limits)
            }
            val (list, discovered, limits) = result
            val lifeByRaw = limits
                .filter { it.kind == ContactKind.PHONEBOOK }
                .associate { it.rawContactId to it.dueAt }
            _state.update { state ->
                val storages = discovered.map {
                    if (it.isExtra) it.withCount(state.extra.size) else it
                }
                val migratedHidden = if (state.hiddenKinds.isEmpty()) {
                    state.hiddenStorageKeys
                } else {
                    state.hiddenStorageKeys + storages
                        .filter { it.kind in state.hiddenKinds }
                        .map { it.key }
                }
                if (migratedHidden != state.hiddenStorageKeys) {
                    prefs.hiddenStores = migratedHidden
                }
                state.copy(
                    device = list.map {
                        it.copy(lifeLimitAt = lifeByRaw[it.rawContactId] ?: 0L)
                    },
                    storages = storages,
                    hiddenStorageKeys = migratedHidden,
                    hiddenKinds = emptySet(),
                    deviceLoaded = true,
                    loadingDevice = false,
                    hasPermission = true,
                    lifeLimits = limits
                )
            }
            refreshTags()
        }
    }

    private fun registerDeviceObserver() {
        if (deviceObserver != null) return
        // v0.1.2 crash fix: registering without READ_CONTACTS can throw
        // SecurityException on launch. Only register after permission.
        if (!hasContactsPermission()) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (!hasContactsPermission()) return
                deviceReloadJob?.cancel()
                deviceReloadJob = viewModelScope.launch {
                    delay(600)
                    loadDeviceContacts()
                    refreshTrashAndLife()
                }
            }
        }
        runCatching {
            getApplication<Application>().contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI, true, observer
            )
        }.onSuccess { deviceObserver = observer }
    }

    fun addPhonebookContact(
        name: String,
        number: String,
        email: String,
        storage: ContactStorage,
        categories: List<String> = emptyList(),
        birthday: String = "",
        lifeLimitAt: Long = 0L
    ) {
        if (storage.isExtra) {
            addExtra(name, number, categories, "", email, birthday, lifeLimitAt)
            return
        }
        if (!requireWritePermission()) return
        if (name.isBlank() || number.isBlank()) {
            say("Enter a name and number")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val snapshot = ContactSnapshot(
                    kind = ContactKind.PHONEBOOK,
                    name = name.trim(),
                    phones = listOf(PhoneUtils.normalize(number)),
                    emails = listOf(email.trim()).filter { it.isNotBlank() },
                    tags = Tags.sharedList(categories),
                    birthday = birthday,
                    storageKey = storage.key,
                    storageLabel = storage.label,
                    lifeLimitAt = lifeLimitAt
                )
                val inserted = reader.insertSnapshot(snapshot, storage)
                if (inserted.success) {
                    db.setPhonebookCategories(inserted.rawContactId, snapshot.tags)
                }
                if (inserted.success && lifeLimitAt > System.currentTimeMillis()) {
                    val loaded = reader.loadOne(inserted.rawContactId)
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.PHONEBOOK,
                            rawContactId = inserted.rawContactId,
                            contactId = loaded?.contactId ?: 0L,
                            lookupKey = loaded?.lookupKey.orEmpty(),
                            name = name.trim(),
                            phone = PhoneUtils.normalize(number),
                            accountType = storage.accountType,
                            accountName = storage.accountName,
                            storageKey = storage.key,
                            storageLabel = storage.label,
                            dueAt = lifeLimitAt
                        )
                    )
                }
                inserted
            }
            loadDeviceContacts()
            refreshTrashAndLife()
            refreshTags()
            scheduleReminders()
            say(
                if (result.success) "Saved to ${storage.label}"
                else "Could not save: ${result.message}"
            )
        }
    }

    /** Saves shared categories for an existing Phonebook raw contact. */
    fun setDeviceCategories(contact: DeviceContact, categories: List<String>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                db.setPhonebookCategories(contact.rawContactId, categories)
            }
            loadDeviceContacts()
            refreshTags()
            say("Categories saved for ${contact.name}")
        }
    }

    fun deleteDeviceContact(contact: DeviceContact) {
        viewModelScope.launch {
            val trashId = withContext(Dispatchers.IO) {
                ContactOperations.movePhonebookToTrash(
                    db, reader, ContactSnapshot.fromDevice(contact), "Deleted"
                )
            }
            _state.update {
                it.copy(deviceSelection = it.deviceSelection - contact.rawContactId)
            }
            loadDeviceContacts()
            refreshTrashAndLife()
            scheduleReminders()
            if (trashId == -1L) {
                say("Could not delete ${contact.name} from ${contact.storage.label}")
            } else {
                sayWithUndo("Moved ${contact.name} to Trash", listOf(trashId))
            }
        }
    }

    fun deleteDeviceBatch() {
        val selected = _state.value.device
            .filter { it.rawContactId in _state.value.deviceSelection }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val trashIds = withContext(Dispatchers.IO) {
                selected.mapNotNull { contact ->
                    ContactOperations.movePhonebookToTrash(
                        db, reader, ContactSnapshot.fromDevice(contact), "Deleted"
                    ).takeIf { it != -1L }
                }
            }
            _state.update { it.copy(deviceSelection = emptySet()) }
            loadDeviceContacts()
            refreshTrashAndLife()
            scheduleReminders()
            sayWithUndo(
                "Moved ${trashIds.size} of ${selected.size} contact(s) to Trash",
                trashIds
            )
        }
    }

    fun mergeDeviceGroup(group: List<DeviceContact>, keepRawContactId: Long) {
        val unified = group.map {
            UnifiedContact(
                ContactSnapshot.fromDevice(it),
                _state.value.storageByKey(it.storage.key) ?: it.storage,
                device = it
            )
        }
        val keeper = unified.firstOrNull { it.device?.rawContactId == keepRawContactId }
            ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                mergeUnifiedGroupInternal(unified, keeper)
            }
            loadDeviceContacts()
            refreshTrashAndLife()
            scheduleReminders()
            say(result.second)
            if (result.first.isNotEmpty()) {
                sayWithUndo(result.second, result.first)
            }
        }
    }

    // ---- LifeLimit -------------------------------------------------------

    fun setExtraLifeLimit(contact: ExtraContact, dueAt: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (dueAt > System.currentTimeMillis()) {
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.EXTRA,
                            extraId = contact.id,
                            name = contact.name,
                            phone = contact.phone,
                            storageKey = ContactStorage.EXTRA.key,
                            storageLabel = "Extra",
                            dueAt = dueAt
                        )
                    )
                } else {
                    db.lifeLimitForExtra(contact.id)?.let {
                        ReminderScheduler.cancelLifeLimit(getApplication(), it.id)
                    }
                    db.deleteLifeLimitForExtra(contact.id)
                }
            }
            refreshExtra()
            scheduleReminders()
            say(if (dueAt > 0L) "LifeLimit set" else "LifeLimit removed")
        }
    }

    fun setDeviceLifeLimit(contact: DeviceContact, dueAt: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (dueAt > System.currentTimeMillis()) {
                    db.upsertLifeLimit(
                        LifeLimit(
                            kind = ContactKind.PHONEBOOK,
                            rawContactId = contact.rawContactId,
                            contactId = contact.contactId,
                            lookupKey = contact.lookupKey.orEmpty(),
                            name = contact.name,
                            phone = contact.phone,
                            accountType = contact.accountType,
                            accountName = contact.accountName,
                            storageKey = contact.storage.key,
                            storageLabel = contact.storage.label,
                            dueAt = dueAt
                        )
                    )
                } else {
                    db.lifeLimitForRaw(contact.rawContactId)?.let {
                        ReminderScheduler.cancelLifeLimit(getApplication(), it.id)
                    }
                    db.deleteLifeLimitForRaw(contact.rawContactId)
                }
            }
            loadDeviceContacts()
            refreshTrashAndLife()
            scheduleReminders()
            say(if (dueAt > 0L) "LifeLimit set" else "LifeLimit removed")
        }
    }

    fun changeLifeLimit(limit: LifeLimit, dueAt: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (dueAt > System.currentTimeMillis()) {
                    db.updateLifeLimitDue(limit.id, dueAt)
                } else {
                    ReminderScheduler.cancelLifeLimit(getApplication(), limit.id)
                    db.deleteLifeLimit(limit.id)
                }
            }
            refreshAll()
            scheduleReminders()
            say(if (dueAt > 0L) "LifeLimit updated" else "LifeLimit removed")
        }
    }

    // ---- Default storage -------------------------------------------------

    fun setDefaultStorage(storage: ContactStorage) {
        if (!storage.canWrite) {
            say(storage.readOnlyReason ?: "Storage is read-only")
            return
        }
        prefs.defaultStorageKey = storage.key
        _state.update { it.copy(defaultStorageKey = storage.key) }
        say("Default save: ${storage.label}")
    }

    // ---- Copy / Move -----------------------------------------------------

    fun transferExtra(
        contacts: List<ExtraContact>,
        destination: ContactStorage,
        mode: TransferMode
    ) {
        transferSnapshots(
            contacts.map { ContactSnapshot.fromExtra(it) },
            destination,
            mode
        )
    }

    fun transferDevice(
        contacts: List<DeviceContact>,
        destination: ContactStorage,
        mode: TransferMode
    ) {
        transferSnapshots(
            contacts.map { ContactSnapshot.fromDevice(it) },
            destination,
            mode
        )
    }

    fun saveExtraToDefault(contact: ExtraContact) {
        val destination = _state.value.effectiveDefaultStorage()
        if (destination.isExtra) {
            say("Already in Extra (default)")
            return
        }
        transferExtra(listOf(contact), destination, TransferMode.COPY)
    }

    fun saveDeviceToDefault(contact: DeviceContact) {
        val destination = _state.value.effectiveDefaultStorage()
        if (destination.key == contact.storage.key) {
            say("Already in ${destination.label} (default)")
            return
        }
        transferDevice(listOf(contact), destination, TransferMode.COPY)
    }

    fun transferAll(
        source: ContactStorage,
        destination: ContactStorage,
        mode: TransferMode
    ) {
        val contacts = unifiedContacts(_state.value, setOf(source.key))
        if (contacts.isEmpty()) {
            say("No contacts in ${source.label}")
            return
        }
        transferSnapshots(contacts.map { it.snapshot }, destination, mode)
    }

    fun transferSnapshots(
        snapshots: List<ContactSnapshot>,
        destination: ContactStorage,
        mode: TransferMode
    ) {
        if (snapshots.isEmpty()) return
        if (!destination.canWrite) {
            say(destination.readOnlyReason ?: "Destination is read-only")
            return
        }
        if (!destination.isExtra && !requireWritePermission()) return

        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                transferSnapshotsInternal(snapshots, destination, mode)
            }
            _state.update {
                it.copy(extraSelection = emptySet(), deviceSelection = emptySet())
            }
            refreshAll()
            scheduleReminders()
            say(report)
        }
    }

    private data class InsertOutcome(
        val inserted: Boolean,
        val skippedDuplicate: Boolean = false,
        val newExtraId: Long = 0L,
        val newRawId: Long = 0L
    )

    private fun destinationNumberKeys(destination: ContactStorage): MutableSet<String> =
        if (destination.isExtra) {
            db.all().flatMap { listOf(it.phone) + it.extraPhones }
                .map { PhoneUtils.matchKey(it) }.toMutableSet()
        } else {
            reader.load()
                .filter { it.storage.key == destination.key }
                .flatMap { it.allPhones }
                .map { PhoneUtils.matchKey(it) }
                .toMutableSet()
        }

    /**
     * Verified insert of one snapshot into a writable destination, shared by
     * storage Copy/Move and T-Space Copy/Move out. A primary number already
     * in the destination is skipped, never duplicated. Phonebook categories
     * are assigned to the verified new raw id.
     */
    private fun insertSnapshotToDestination(
        snapshot: ContactSnapshot,
        destination: ContactStorage,
        destinationNumberKeys: MutableSet<String>
    ): InsertOutcome {
        val primaryKey = PhoneUtils.matchKey(snapshot.phone)
        if (primaryKey.isNotBlank() && primaryKey in destinationNumberKeys) {
            return InsertOutcome(inserted = false, skippedDuplicate = true)
        }
        var newExtraId = 0L
        var newRawId = 0L
        val inserted = if (destination.isExtra) {
            val contact = snapshot.toExtraContact().copy(
                phone = PhoneUtils.normalize(snapshot.phone),
                extraPhones = snapshot.phones.drop(1)
                    .map { PhoneUtils.normalize(it) }
                    .filter { it.isNotEmpty() }
                    .distinct()
            )
            newExtraId = db.insert(contact)
            if (newExtraId != -1L) {
                contact.tags.forEach { db.addTag(it) }
                true
            } else {
                false
            }
        } else {
            val result = reader.insertSnapshot(snapshot, destination)
            newRawId = result.rawContactId
            result.success
        }
        if (!inserted) return InsertOutcome(inserted = false)
        if (!destination.isExtra && newRawId > 0L) {
            db.setPhonebookCategories(newRawId, snapshot.tags)
        }
        if (primaryKey.isNotBlank()) destinationNumberKeys.add(primaryKey)
        return InsertOutcome(
            inserted = true,
            newExtraId = newExtraId,
            newRawId = newRawId
        )
    }

    /** Starts the snapshot's LifeLimit for a newly inserted destination copy. */
    private fun activateLifeLimitForNew(
        snapshot: ContactSnapshot,
        destination: ContactStorage,
        newExtraId: Long,
        newRawId: Long
    ) {
        if (snapshot.lifeLimitAt <= System.currentTimeMillis()) return
        if (destination.isExtra && newExtraId > 0L) {
            db.upsertLifeLimit(
                LifeLimit(
                    kind = ContactKind.EXTRA,
                    extraId = newExtraId,
                    name = snapshot.name,
                    phone = snapshot.phone,
                    storageKey = ContactStorage.EXTRA.key,
                    storageLabel = "Extra",
                    dueAt = snapshot.lifeLimitAt
                )
            )
        } else if (!destination.isExtra && newRawId > 0L) {
            val loaded = reader.loadOne(newRawId)
            db.upsertLifeLimit(
                LifeLimit(
                    kind = ContactKind.PHONEBOOK,
                    rawContactId = newRawId,
                    contactId = loaded?.contactId ?: 0L,
                    lookupKey = loaded?.lookupKey.orEmpty(),
                    name = snapshot.name,
                    phone = snapshot.phone,
                    accountType = destination.accountType,
                    accountName = destination.accountName,
                    storageKey = destination.key,
                    storageLabel = destination.label,
                    dueAt = snapshot.lifeLimitAt
                )
            )
        }
    }

    private fun simLosesFields(
        snapshot: ContactSnapshot,
        destination: ContactStorage
    ): Boolean = destination.kind == StorageKind.SIM &&
        (snapshot.phones.size > 1 || snapshot.emails.isNotEmpty() ||
            snapshot.tags.isNotEmpty() || snapshot.notes.isNotBlank() ||
            snapshot.birthday.isNotBlank() || snapshot.organization.isNotBlank() ||
            snapshot.website.isNotBlank())

    private fun transferSnapshotsInternal(
        snapshots: List<ContactSnapshot>,
        destination: ContactStorage,
        mode: TransferMode
    ): String {
        var done = 0
        var skipped = 0
        var failed = 0
        var copiedButSourceKept = 0
        val numberKeys = destinationNumberKeys(destination)

        for (snapshot in snapshots) {
            if (snapshot.storageKey == destination.key) {
                skipped++
                continue
            }
            val outcome = insertSnapshotToDestination(snapshot, destination, numberKeys)
            if (outcome.skippedDuplicate) {
                skipped++
                continue
            }
            if (!outcome.inserted) {
                failed++
                continue
            }
            if (mode == TransferMode.COPY) {
                done++
                continue
            }

            // If SIM cannot carry extra fields, keep a Trash snapshot of the
            // source so a move does not silently lose numbers/email/notes.
            var backupTrashId = -1L
            if (simLosesFields(snapshot, destination)) {
                backupTrashId = db.insertTrash(
                    TrashItem(
                        snapshot = snapshot,
                        autoDeleteAt = ContactOperations.autoDeleteAt(),
                        reason = "Move backup"
                    )
                )
            }

            val sourceDeleted = when (snapshot.kind) {
                ContactKind.EXTRA -> {
                    if (snapshot.extraId > 0L) {
                        db.delete(snapshot.extraId)
                        db.deleteLifeLimitForExtra(snapshot.extraId)
                        db.get(snapshot.extraId) == null
                    } else {
                        false
                    }
                }
                ContactKind.PHONEBOOK -> {
                    val deleted = reader.deleteRawContact(snapshot.rawContactId)
                    if (deleted) {
                        db.deleteLifeLimitForRaw(snapshot.rawContactId)
                        db.deletePhonebookCategories(snapshot.rawContactId)
                    }
                    deleted
                }
            }

            if (!sourceDeleted) {
                if (backupTrashId != -1L) db.deleteTrash(backupTrashId)
                copiedButSourceKept++
                continue
            }

            // LifeLimit follows the contact on Move, not on Copy.
            activateLifeLimitForNew(
                snapshot, destination, outcome.newExtraId, outcome.newRawId
            )
            done++
        }

        val verb = if (mode == TransferMode.COPY) "Copied" else "Moved"
        val parts = ArrayList<String>()
        parts.add("$verb $done to ${destination.label}")
        if (skipped > 0) parts.add("skipped $skipped")
        if (copiedButSourceKept > 0) {
            parts.add("$copiedButSourceKept copied but source kept")
        }
        if (failed > 0) parts.add("failed $failed")
        return parts.joinToString(" · ")
    }

    // ---- T-Space ---------------------------------------------------------

    fun saveExtraToTSpace(
        contacts: List<ExtraContact>,
        spaceId: Long = _state.value.selectedTSpaceId
    ) = stageSnapshots(contacts.map { ContactSnapshot.fromExtra(it) }, spaceId)

    fun saveDeviceToTSpace(
        contacts: List<DeviceContact>,
        spaceId: Long = _state.value.selectedTSpaceId
    ) = stageSnapshots(contacts.map { ContactSnapshot.fromDevice(it) }, spaceId)

    /** Batch staging from the Extra/Phonebook selection bar. */
    fun saveSelectedToTSpace(spaceId: Long = _state.value.selectedTSpaceId) {
        val s = _state.value
        when (s.tab) {
            0 -> saveExtraToTSpace(
                s.extra.filter { it.id in s.extraSelection }, spaceId
            )
            1 -> saveDeviceToTSpace(
                s.device.filter { it.rawContactId in s.deviceSelection }, spaceId
            )
        }
    }

    /**
     * Stages copies in T-Space. The original contacts stay exactly where
     * they are and their LifeLimits are not touched; only an exact content
     * duplicate already staged is skipped (and reported).
     */
    private fun stageSnapshots(snapshots: List<ContactSnapshot>, spaceId: Long) {
        if (snapshots.isEmpty()) return
        val spaceName = _state.value.tSpaces
            .firstOrNull { it.id == spaceId }?.name
            ?: selectedTSpace(_state.value)?.name ?: "T-Space"
        viewModelScope.launch {
            val (added, skipped) = withContext(Dispatchers.IO) {
                db.insertTSpaceBatch(spaceId, snapshots, skipExactDuplicates = true)
            }
            _state.update {
                it.copy(extraSelection = emptySet(), deviceSelection = emptySet())
            }
            refreshTSpace()
            refreshTags()
            val parts = ArrayList<String>()
            parts.add("Saved $added to \"$spaceName\"")
            if (skipped > 0) parts.add("$skipped already there")
            parts.add("originals unchanged")
            say(parts.joinToString(" · "))
        }
    }

    fun removeTSpaceItems(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { db.deleteTSpaceBatch(ids) }
            refreshTSpace()
            say("Removed $removed from T-Space")
        }
    }

    /** Clears the selected space only. */
    fun clearTSpace() {
        val space = selectedTSpace(_state.value) ?: return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { db.clearTSpace(space.id) }
            _state.update { it.copy(tSpaceSelection = emptySet()) }
            refreshTSpace()
            say("Cleared \"${space.name}\" ($removed)")
        }
    }

    /**
     * Saves an edited staged copy. Only the staged copy changes; the
     * original contact is untouched. If the edit makes it an exact
     * duplicate of another item in the same space, both are kept and the
     * user is told (duplicate merge can combine them).
     */
    fun editTSpaceItem(item: TSpaceItem, edited: ContactSnapshot) {
        val duplicate = TSpaceLogic.exactDuplicateOf(
            edited,
            _state.value.tSpace.filter { it.spaceId == item.spaceId },
            excludeItemId = item.id
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                db.updateTSpaceItem(item.id, edited)
            }
            refreshTSpace()
            refreshTags()
            say(
                when {
                    !ok -> "Could not save staged edit"
                    duplicate != null ->
                        "Saved staged copy · now an exact duplicate of " +
                            "\"${duplicate.snapshot.name}\" in this space — " +
                            "both kept, merge duplicates to combine"
                    else -> "Saved staged copy · original unchanged"
                }
            )
        }
    }

    /** Copies/moves selected staged items into another named T-Space. */
    fun transferTSpaceToSpace(
        items: List<TSpaceItem>,
        destinationSpaceId: Long,
        move: Boolean
    ) {
        if (items.isEmpty()) return
        val destinationName = _state.value.tSpaces
            .firstOrNull { it.id == destinationSpaceId }?.name ?: "T-Space"
        viewModelScope.launch {
            val (done, skipped) = withContext(Dispatchers.IO) {
                db.transferTSpaceItems(
                    items.map { it.id }, destinationSpaceId, move
                )
            }
            _state.update { it.copy(tSpaceSelection = emptySet()) }
            refreshTSpace()
            val verb = if (move) "Moved" else "Copied"
            say(
                "$verb $done to \"$destinationName\"" +
                    if (skipped > 0) {
                        " · skipped $skipped exact duplicate(s) already there"
                    } else {
                        ""
                    }
            )
        }
    }

    /**
     * Copy/Move staged items out to a writable storage. Copy keeps the
     * T-Space item; Move removes it only after the destination insert is
     * verified. The original contact the copy came from is never touched.
     * A duplicate primary number already in the destination is skipped and
     * the staged item is kept. On Move, a future LifeLimit in the snapshot
     * starts for the new destination copy (Copy does not start one), and a
     * SIM move that would lose fields keeps a Trash backup first.
     */
    fun transferTSpace(
        items: List<TSpaceItem>,
        destination: ContactStorage,
        mode: TransferMode
    ) {
        if (items.isEmpty()) return
        if (!destination.canWrite) {
            say(destination.readOnlyReason ?: "Destination is read-only")
            return
        }
        if (!destination.isExtra && !requireWritePermission()) return
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                transferTSpaceInternal(items, destination, mode)
            }
            _state.update { it.copy(tSpaceSelection = emptySet()) }
            refreshAll()
            scheduleReminders()
            say(report)
        }
    }

    private fun transferTSpaceInternal(
        items: List<TSpaceItem>,
        destination: ContactStorage,
        mode: TransferMode
    ): String {
        var done = 0
        var skipped = 0
        var failed = 0
        var copiedButKept = 0
        val numberKeys = destinationNumberKeys(destination)

        for (item in items) {
            val snapshot = item.snapshot
            val outcome = insertSnapshotToDestination(snapshot, destination, numberKeys)
            if (outcome.skippedDuplicate) {
                skipped++
                continue
            }
            if (!outcome.inserted) {
                failed++
                continue
            }
            if (mode == TransferMode.COPY) {
                // Copied out = secured: Delete original unlocks for it.
                db.markTSpaceSecured(listOf(item.id))
                done++
                continue
            }

            var backupTrashId = -1L
            if (simLosesFields(snapshot, destination)) {
                backupTrashId = db.insertTrash(
                    TrashItem(
                        snapshot = snapshot,
                        autoDeleteAt = ContactOperations.autoDeleteAt(),
                        reason = "T-Space move backup"
                    )
                )
                if (backupTrashId == -1L) {
                    // Destination copy exists, staged item kept: secured.
                    db.markTSpaceSecured(listOf(item.id))
                    copiedButKept++
                    continue
                }
            }
            if (db.deleteTSpaceBatch(listOf(item.id)) != 1) {
                if (backupTrashId != -1L) db.deleteTrash(backupTrashId)
                db.markTSpaceSecured(listOf(item.id))
                copiedButKept++
                continue
            }
            activateLifeLimitForNew(
                snapshot, destination, outcome.newExtraId, outcome.newRawId
            )
            done++
        }

        val verb = if (mode == TransferMode.COPY) "Copied" else "Moved"
        val parts = ArrayList<String>()
        parts.add("$verb $done from T-Space to ${destination.label}")
        if (skipped > 0) parts.add("skipped $skipped (kept in T-Space)")
        if (copiedButKept > 0) parts.add("$copiedButKept copied but kept in T-Space")
        if (failed > 0) parts.add("failed $failed")
        return parts.joinToString(" · ")
    }

    /** Marks exported staged items secured (unlocks Delete original). */
    fun markTSpaceExported(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.markTSpaceSecured(ids) }
            refreshTSpace()
        }
    }

    /**
     * Direct "Delete original" for staged items. Gated per item by
     * [TSpaceLogic.canDeleteOriginal]: known original + secured (exported
     * or copied out first). The original goes to Trash, never permanent
     * delete. Works for one item or a selected batch with a partial report.
     */
    fun deleteTSpaceOriginals(items: List<TSpaceItem>) {
        if (items.isEmpty()) return
        if (items.any { it.snapshot.kind == ContactKind.PHONEBOOK } &&
            !requireWritePermission()
        ) {
            return
        }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                items.map { deleteTSpaceOriginalInternal(it) }
            }
            _state.update { it.copy(tSpaceSelection = emptySet()) }
            refreshAll()
            scheduleReminders()
            say(originalActionReport("Deleted original", results))
        }
    }

    /**
     * One-click "Replace original": writes each staged (edited) copy back
     * over its original contact in place. The current original is
     * snapshotted to Trash first, so the old data stays recoverable.
     */
    fun replaceTSpaceOriginals(items: List<TSpaceItem>) {
        if (items.isEmpty()) return
        if (items.any { it.snapshot.kind == ContactKind.PHONEBOOK } &&
            !requireWritePermission()
        ) {
            return
        }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                items.map { replaceTSpaceOriginalInternal(it) }
            }
            _state.update { it.copy(tSpaceSelection = emptySet()) }
            refreshAll()
            scheduleReminders()
            say(originalActionReport("Replaced original", results))
        }
    }

    private fun originalActionReport(
        verb: String,
        results: List<Pair<Boolean, String>>
    ): String {
        if (results.size == 1) return results.first().second
        val done = results.count { it.first }
        val failed = results.filter { !it.first }
        val parts = ArrayList<String>()
        parts.add("$verb for $done of ${results.size}")
        if (failed.isNotEmpty()) {
            parts.add(
                "failed ${failed.size}: " +
                    failed.take(3).joinToString("; ") { it.second }
            )
        }
        return parts.joinToString(" · ")
    }

    private fun deleteTSpaceOriginalInternal(
        item: TSpaceItem
    ): Pair<Boolean, String> {
        val name = item.snapshot.name.ifBlank { item.snapshot.phone }
        TSpaceLogic.deleteOriginalBlockReason(item)?.let { reason ->
            return false to "$name: $reason"
        }
        return when (item.snapshot.kind) {
            ContactKind.EXTRA -> {
                val contact = db.get(item.snapshot.extraId)
                if (contact == null) {
                    db.setTSpaceOriginalState(item.id, TSpaceOriginalState.DELETED)
                    false to "$name: original no longer exists"
                } else {
                    val trashId = db.moveExtraToTrash(
                        contact,
                        ContactOperations.autoDeleteAt(),
                        "Deleted from T-Space"
                    )
                    if (trashId == -1L) {
                        false to "$name: could not move original to Trash"
                    } else {
                        db.setTSpaceOriginalState(
                            item.id, TSpaceOriginalState.DELETED
                        )
                        true to "Deleted original $name to Trash"
                    }
                }
            }
            ContactKind.PHONEBOOK -> {
                val loaded = reader.loadOne(item.snapshot.rawContactId)
                when {
                    loaded == null -> {
                        db.setTSpaceOriginalState(
                            item.id, TSpaceOriginalState.DELETED
                        )
                        false to "$name: original no longer exists"
                    }
                    loaded.storage.kind == StorageKind.WHATSAPP ||
                        loaded.storage.kind == StorageKind.TELEGRAM -> {
                        false to "$name: ${loaded.storage.label} original " +
                            "is read-only here — delete it in " +
                            loaded.storage.label
                    }
                    else -> {
                        val trashId = ContactOperations.movePhonebookToTrash(
                            db, reader, item.snapshot, "Deleted from T-Space"
                        )
                        if (trashId == -1L) {
                            false to "$name: could not delete " +
                                "${loaded.storage.label} original"
                        } else {
                            db.setTSpaceOriginalState(
                                item.id, TSpaceOriginalState.DELETED
                            )
                            true to "Deleted original $name " +
                                "(${loaded.storage.label}) to Trash"
                        }
                    }
                }
            }
        }
    }

    private fun replaceTSpaceOriginalInternal(
        item: TSpaceItem
    ): Pair<Boolean, String> {
        val snapshot = item.snapshot
        val name = snapshot.name.ifBlank { snapshot.phone }
        TSpaceLogic.replaceOriginalBlockReason(item)?.let { reason ->
            return false to "$name: $reason"
        }
        return when (snapshot.kind) {
            ContactKind.EXTRA -> {
                val current = db.get(snapshot.extraId)
                if (current == null) {
                    db.setTSpaceOriginalState(item.id, TSpaceOriginalState.DELETED)
                    false to "$name: original no longer exists"
                } else {
                    val due = db.lifeLimitForExtra(current.id)?.dueAt ?: 0L
                    val backupId = db.insertTrash(
                        TrashItem(
                            snapshot = ContactSnapshot.fromExtra(
                                current.copy(lifeLimitAt = due)
                            ),
                            autoDeleteAt = ContactOperations.autoDeleteAt(),
                            reason = "Before T-Space replace"
                        )
                    )
                    if (backupId == -1L) {
                        false to "$name: could not snapshot original to " +
                            "Trash — nothing changed"
                    } else {
                        db.update(snapshot.toExtraContact(newId = current.id))
                        snapshot.tags.forEach { db.addTag(it) }
                        syncExtraLifeLimit(current.id, snapshot)
                        db.setTSpaceOriginalState(
                            item.id, TSpaceOriginalState.REPLACED
                        )
                        true to "Replaced original $name · old copy in Trash"
                    }
                }
            }
            ContactKind.PHONEBOOK -> {
                val loaded = reader.loadOne(snapshot.rawContactId)
                when {
                    loaded == null -> {
                        db.setTSpaceOriginalState(
                            item.id, TSpaceOriginalState.DELETED
                        )
                        false to "$name: original no longer exists"
                    }
                    loaded.storage.kind == StorageKind.WHATSAPP ||
                        loaded.storage.kind == StorageKind.TELEGRAM -> {
                        false to "$name: ${loaded.storage.label} original " +
                            "is read-only here — edit it in " +
                            loaded.storage.label
                    }
                    else -> {
                        val current = ContactSnapshot.fromDevice(loaded).copy(
                            tags = db.categoriesForRaw(loaded.rawContactId),
                            lifeLimitAt = db.lifeLimitForRaw(
                                loaded.rawContactId
                            )?.dueAt ?: 0L
                        )
                        val backupId = db.insertTrash(
                            TrashItem(
                                snapshot = current,
                                autoDeleteAt = ContactOperations.autoDeleteAt(),
                                reason = "Before T-Space replace"
                            )
                        )
                        if (backupId == -1L) {
                            false to "$name: could not snapshot original " +
                                "to Trash — nothing changed"
                        } else {
                            val result = reader.updateRawSnapshot(
                                loaded.rawContactId, snapshot, loaded.storage
                            )
                            if (!result.success) {
                                false to "$name: ${result.message}"
                            } else {
                                db.setPhonebookCategories(
                                    loaded.rawContactId, snapshot.tags
                                )
                                snapshot.tags.forEach { db.addTag(it) }
                                syncPhonebookLifeLimit(loaded, snapshot)
                                db.setTSpaceOriginalState(
                                    item.id, TSpaceOriginalState.REPLACED
                                )
                                true to "Replaced original $name " +
                                    "(${loaded.storage.label}) · " +
                                    "old copy in Trash"
                            }
                        }
                    }
                }
            }
        }
    }

    /** Staged LifeLimit wins on Replace original: set it, or clear it. */
    private fun syncExtraLifeLimit(extraId: Long, snapshot: ContactSnapshot) {
        if (snapshot.lifeLimitAt > System.currentTimeMillis()) {
            db.upsertLifeLimit(
                LifeLimit(
                    kind = ContactKind.EXTRA,
                    extraId = extraId,
                    name = snapshot.name,
                    phone = snapshot.phone,
                    storageKey = ContactStorage.EXTRA.key,
                    storageLabel = "Extra",
                    dueAt = snapshot.lifeLimitAt
                )
            )
        } else {
            db.deleteLifeLimitForExtra(extraId)
        }
    }

    private fun syncPhonebookLifeLimit(
        loaded: DeviceContact,
        snapshot: ContactSnapshot
    ) {
        if (snapshot.lifeLimitAt > System.currentTimeMillis()) {
            db.upsertLifeLimit(
                LifeLimit(
                    kind = ContactKind.PHONEBOOK,
                    rawContactId = loaded.rawContactId,
                    contactId = loaded.contactId,
                    lookupKey = loaded.lookupKey.orEmpty(),
                    name = snapshot.name,
                    phone = snapshot.phone,
                    accountType = loaded.accountType,
                    accountName = loaded.accountName,
                    storageKey = loaded.storage.key,
                    storageLabel = loaded.storage.label,
                    dueAt = snapshot.lifeLimitAt
                )
            )
        } else {
            db.deleteLifeLimitForRaw(loaded.rawContactId)
        }
    }

    /** Merges one duplicate group inside T-Space into its keeper item. */
    fun mergeTSpaceGroup(group: List<TSpaceItem>) {
        if (group.size < 2) return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val keeper = TSpaceLogic.chooseKeeper(group)
                db.mergeTSpaceGroup(
                    keeper,
                    TSpaceLogic.mergedSnapshot(group),
                    group.map { it.id }
                )
            }
            refreshTSpace()
            refreshTags()
            say(
                if (ok) {
                    "Merged ${group.size} T-Space copies into 1"
                } else {
                    "T-Space merge failed — nothing removed"
                }
            )
        }
    }

    /** Merges every duplicate group in the selected T-Space. */
    fun mergeAllTSpaceDuplicates(byName: Boolean) {
        val groups = TSpaceLogic.duplicateGroups(
            currentTSpaceItems(_state.value), byName
        )
        if (groups.isEmpty()) {
            say("No duplicates in T-Space")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                var mergedGroups = 0
                var removed = 0
                var failed = 0
                for (group in groups) {
                    val keeper = TSpaceLogic.chooseKeeper(group)
                    val ok = db.mergeTSpaceGroup(
                        keeper,
                        TSpaceLogic.mergedSnapshot(group),
                        group.map { it.id }
                    )
                    if (ok) {
                        mergedGroups++
                        removed += group.size - 1
                    } else {
                        failed++
                    }
                }
                Triple(mergedGroups, removed, failed)
            }
            refreshTSpace()
            refreshTags()
            val message = "Merged ${result.first} T-Space group(s); " +
                "${result.second} copy/copies removed" +
                if (result.third > 0) "; ${result.third} group(s) failed" else ""
            say(message)
        }
    }

    // ---- Advanced merge --------------------------------------------------

    fun advancedMerge(
        selectedStorageKeys: Set<String>,
        byName: Boolean,
        preferredKeeperKey: String?
    ) {
        val groups = advancedDuplicateGroups(
            unifiedContacts(_state.value, selectedStorageKeys),
            byName
        )
        if (groups.isEmpty()) {
            say("No duplicates in selected storages")
            return
        }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                var mergedGroups = 0
                var removed = 0
                var failed = 0
                val trashIds = ArrayList<Long>()
                for (group in groups) {
                    val keeper = chooseKeeper(group, preferredKeeperKey)
                    val result = mergeUnifiedGroupInternal(group, keeper)
                    trashIds.addAll(result.first)
                    if (result.first.isNotEmpty()) {
                        mergedGroups++
                        removed += result.first.size
                    }
                    if (result.third) failed++
                }
                Triple(mergedGroups, removed, failed) to trashIds
            }
            val (counts, trashIds) = report
            refreshAll()
            scheduleReminders()
            val message = "Merged ${counts.first} group(s); " +
                "${counts.second} copy/copies to Trash" +
                if (counts.third > 0) "; ${counts.third} group(s) failed" else ""
            if (trashIds.isNotEmpty()) sayWithUndo(message, trashIds) else say(message)
        }
    }

    private fun chooseKeeper(
        group: List<UnifiedContact>,
        preferredKeeperKey: String?
    ): UnifiedContact {
        val preferred = group.filter { it.storage.key == preferredKeeperKey }
        val candidates = if (preferred.isNotEmpty()) preferred else group
        return candidates.sortedWith(
            compareBy<UnifiedContact> { it.storage.kind.mergePriority }
                .thenByDescending { it.snapshot.phones.size }
                .thenByDescending { it.snapshot.emails.size }
                .thenByDescending { it.snapshot.notes.length }
        ).first()
    }

    /** Returns trash ids, message, and whether the group failed. */
    private fun mergeUnifiedGroupInternal(
        group: List<UnifiedContact>,
        keeper: UnifiedContact
    ): Triple<List<Long>, String, Boolean> {
        val others = group.filter { it.key != keeper.key }
        if (others.isEmpty()) return Triple(emptyList(), "Nothing to merge", false)
        if (!keeper.storage.canWrite) {
            return Triple(
                emptyList(),
                "Keeper ${keeper.storage.label} is read-only; nothing deleted",
                true
            )
        }

        val merged = mergedSnapshot(group.map { it.snapshot }, keeper.snapshot)

        val keeperUpdated = when {
            keeper.extra != null -> {
                val updated = merged.toExtraContact(keeper.extra.id).copy(
                    pinned = keeper.extra.pinned ||
                        group.mapNotNull { it.extra }.any { it.pinned },
                    createdAt = keeper.extra.createdAt,
                    lifeLimitAt = keeper.extra.lifeLimitAt
                )
                db.update(updated)
                updated.tags.forEach { db.addTag(it) }
                true
            }
            keeper.device != null -> {
                val updated = reader.addMissingToRaw(
                    keeper.device.rawContactId,
                    keeper.storage,
                    merged
                )
                if (updated) {
                    db.setPhonebookCategories(
                        keeper.device.rawContactId,
                        merged.tags
                    )
                }
                updated
            }
            else -> false
        }
        if (!keeperUpdated) {
            return Triple(
                emptyList(),
                "Could not update keeper in ${keeper.storage.label}; nothing deleted",
                true
            )
        }

        val trashIds = ArrayList<Long>()
        var failedDeletes = 0
        for (other in others) {
            val trashId = when {
                other.extra != null -> db.moveExtraToTrash(
                    other.extra,
                    ContactOperations.autoDeleteAt(),
                    "Duplicate merge"
                )
                other.device != null -> ContactOperations.movePhonebookToTrash(
                    db, reader, other.snapshot, "Duplicate merge"
                )
                else -> -1L
            }
            if (trashId == -1L) failedDeletes++ else trashIds.add(trashId)
        }

        val message = if (failedDeletes == 0) {
            "Merged ${trashIds.size} duplicate(s) into ${keeper.storage.label}"
        } else {
            "Merged ${trashIds.size}; $failedDeletes copy/copies could not be removed"
        }
        return Triple(trashIds, message, failedDeletes > 0)
    }

    private fun mergedSnapshot(
        snapshots: List<ContactSnapshot>,
        base: ContactSnapshot
    ): ContactSnapshot {
        val phones = snapshots
            .flatMap { it.phones }
            .map { PhoneUtils.normalize(it) }
            .filter { it.isNotEmpty() }
            .distinctBy { PhoneUtils.matchKey(it) }
        val emails = snapshots
            .flatMap { it.emails }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        val tags = Tags.sharedList(snapshots.flatMap { it.tags })
        val notes = snapshots.map { it.notes.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
        return base.copy(
            name = base.name.ifBlank {
                snapshots.firstOrNull { it.name.isNotBlank() }?.name.orEmpty()
            },
            phones = if (phones.isEmpty()) base.phones else phones,
            emails = emails,
            tags = tags,
            notes = notes,
            birthday = base.birthday.ifBlank {
                snapshots.firstOrNull { it.birthday.isNotBlank() }?.birthday.orEmpty()
            },
            organization = base.organization.ifBlank {
                snapshots.firstOrNull { it.organization.isNotBlank() }?.organization.orEmpty()
            },
            website = base.website.ifBlank {
                snapshots.firstOrNull { it.website.isNotBlank() }?.website.orEmpty()
            }
        )
    }

    // ---- Trash -----------------------------------------------------------

    fun restoreTrash(item: TrashItem) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ContactOperations.restoreTrashItem(getApplication(), db, reader, item)
            }
            refreshAll()
            scheduleReminders()
            say(result.message)
        }
    }

    fun deleteTrashForever(item: TrashItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteTrash(item.id) }
            refreshTrashAndLife()
            scheduleReminders()
            say("Permanently deleted ${item.snapshot.name}")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { db.clearTrash() }
            refreshTrashAndLife()
            scheduleReminders()
            say("Emptied Trash ($count)")
        }
    }

    fun keepTrash30Days(item: TrashItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                db.updateTrashSchedule(
                    item.id,
                    deletedAt = now,
                    autoDeleteAt = ContactOperations.autoDeleteAt(now),
                    warningMask = 0
                )
            }
            refreshTrashAndLife()
            scheduleReminders()
            say("Kept for 30 more days")
        }
    }

    // ---- Import / Export -------------------------------------------------

    fun importExtraContacts(
        contacts: List<ExtraContact>,
        skipDuplicates: Boolean,
        extraCategories: List<String> = emptyList()
    ) {
        if (contacts.isEmpty()) {
            say("Nothing to import")
            return
        }
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                val existingNumbers = db.all()
                    .flatMap { listOf(it.phone) + it.extraPhones }
                    .map { PhoneUtils.matchKey(it) }
                    .toMutableSet()
                var count = 0
                for (contact in contacts) {
                    val key = PhoneUtils.matchKey(contact.phone)
                    if (skipDuplicates && key.isNotBlank() && key in existingNumbers) {
                        continue
                    }
                    val id = db.insert(contact)
                    if (id == -1L) continue
                    contact.tags.forEach { db.addTag(it) }
                    if (contact.lifeLimitAt > System.currentTimeMillis()) {
                        db.upsertLifeLimit(
                            LifeLimit(
                                kind = ContactKind.EXTRA,
                                extraId = id,
                                name = contact.name,
                                phone = contact.phone,
                                storageKey = ContactStorage.EXTRA.key,
                                storageLabel = "Extra",
                                dueAt = contact.lifeLimitAt
                            )
                        )
                    }
                    if (key.isNotBlank()) existingNumbers.add(key)
                    count++
                }
                extraCategories.forEach { db.addTag(it) }
                count
            }
            refreshExtra()
            refreshTags()
            scheduleReminders()
            say("Imported $added to Extra")
        }
    }

    fun importPhonebookContacts(
        contacts: List<ExtraContact>,
        skipDuplicates: Boolean,
        destination: ContactStorage
    ) {
        if (contacts.isEmpty()) {
            say("Nothing to import")
            return
        }
        if (destination.isExtra) {
            importExtraContacts(contacts, skipDuplicates)
            return
        }
        if (!destination.canWrite) {
            say(destination.readOnlyReason ?: "Destination is read-only")
            return
        }
        if (!requireWritePermission()) return
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                val existing = reader.load()
                    .filter { it.storage.key == destination.key }
                    .flatMap { it.allPhones }
                    .map { PhoneUtils.matchKey(it) }
                    .toMutableSet()
                var added = 0
                var skipped = 0
                var failed = 0
                for (contact in contacts) {
                    val key = PhoneUtils.matchKey(contact.phone)
                    if (skipDuplicates && key.isNotBlank() && key in existing) {
                        skipped++
                        continue
                    }
                    val snapshot = ContactSnapshot.fromExtra(contact).copy(
                        kind = ContactKind.PHONEBOOK,
                        storageKey = destination.key,
                        storageLabel = destination.label,
                        extraId = 0L
                    )
                    val result = reader.insertSnapshot(snapshot, destination)
                    if (!result.success) {
                        failed++
                        continue
                    }
                    db.setPhonebookCategories(result.rawContactId, snapshot.tags)
                    if (contact.lifeLimitAt > System.currentTimeMillis()) {
                        val loaded = reader.loadOne(result.rawContactId)
                        db.upsertLifeLimit(
                            LifeLimit(
                                kind = ContactKind.PHONEBOOK,
                                rawContactId = result.rawContactId,
                                contactId = loaded?.contactId ?: 0L,
                                lookupKey = loaded?.lookupKey.orEmpty(),
                                name = contact.name,
                                phone = contact.phone,
                                accountType = destination.accountType,
                                accountName = destination.accountName,
                                storageKey = destination.key,
                                storageLabel = destination.label,
                                dueAt = contact.lifeLimitAt
                            )
                        )
                    }
                    if (key.isNotBlank()) existing.add(key)
                    added++
                }
                Triple(added, skipped, failed)
            }
            loadDeviceContacts()
            refreshTrashAndLife()
            refreshTags()
            scheduleReminders()
            say(
                "Imported ${report.first} to ${destination.label}" +
                    if (report.second > 0 || report.third > 0) {
                        " · skipped ${report.second} · failed ${report.third}"
                    } else {
                        ""
                    }
            )
        }
    }

    fun exportExtraText(format: ExportFormat): String {
        val list = _state.value.extra
        return when (format) {
            ExportFormat.VCF -> ContactIO.toVCard(list)
            ExportFormat.CSV -> ContactIO.toCsv(list)
            ExportFormat.JSON -> ContactIO.toJson(list, _state.value.tags)
        }
    }

    fun exportPhonebookText(format: ExportFormat, storageKey: String?): String {
        val contacts = _state.value.device
            .filter { storageKey == null || it.storage.key == storageKey }
            .map { contact ->
                val notes = listOf(
                    contact.notes,
                    if (contact.organization.isNotBlank()) {
                        "Organization: " + contact.organization
                    } else {
                        ""
                    },
                    if (contact.website.isNotBlank()) {
                        "Website: " + contact.website
                    } else {
                        ""
                    }
                ).filter { it.isNotBlank() }.joinToString("\n")
                ExtraContact(
                    id = contact.rawContactId,
                    name = contact.name,
                    phone = contact.phone,
                    tags = Tags.sharedList(
                        contact.categories,
                        listOf(contact.storage.label)
                    ),
                    notes = notes,
                    email = contact.email,
                    extraPhones = contact.extraPhones,
                    birthday = contact.birthday,
                    lifeLimitAt = contact.lifeLimitAt
                )
            }
        val categories = Tags.sharedList(contacts.flatMap { it.tags })
        return when (format) {
            ExportFormat.VCF -> ContactIO.toVCard(contacts)
            ExportFormat.CSV -> ContactIO.toCsv(contacts)
            ExportFormat.JSON -> ContactIO.toJson(contacts, categories)
        }
    }

    /**
     * Imports a parsed vCard/CSV/JSON file straight into T-Space for
     * staging/merge work. With [skipDuplicates], contacts whose primary
     * number is already staged (or repeated in the file) and exact content
     * duplicates are skipped; without it, everything is staged as-is so the
     * duplicate preview can merge it. LifeLimit times stay in the snapshot;
     * they start only on a later Move out, not on import.
     */
    fun importToTSpace(
        contacts: List<ExtraContact>,
        skipDuplicates: Boolean,
        extraCategories: List<String> = emptyList(),
        spaceId: Long = _state.value.selectedTSpaceId
    ) {
        val spaceName = _state.value.tSpaces
            .firstOrNull { it.id == spaceId }?.name
            ?: selectedTSpace(_state.value)?.name ?: "T-Space"
        if (contacts.isEmpty()) {
            say("Nothing to import")
            return
        }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                val snapshots = contacts.map { contact ->
                    ContactSnapshot.fromExtra(contact).copy(
                        storageKey = TSpaceLogic.IMPORT_STORAGE_KEY,
                        storageLabel = TSpaceLogic.IMPORT_STORAGE_LABEL,
                        extraId = 0L
                    )
                }
                var skippedByNumber = 0
                val toStage = if (skipDuplicates) {
                    val stagedKeys = db.tSpaceItems(spaceId)
                        .flatMap { it.snapshot.phones }
                        .map { PhoneUtils.matchKey(it) }
                        .filter { it.isNotBlank() }
                        .toMutableSet()
                    snapshots.filter { snapshot ->
                        val key = PhoneUtils.matchKey(snapshot.phone)
                        if (key.isNotBlank() && key in stagedKeys) {
                            skippedByNumber++
                            false
                        } else {
                            if (key.isNotBlank()) stagedKeys.add(key)
                            true
                        }
                    }
                } else {
                    snapshots
                }
                val (added, skippedExact) = db.insertTSpaceBatch(
                    spaceId,
                    toStage,
                    skipExactDuplicates = skipDuplicates
                )
                extraCategories.forEach { db.addTag(it) }
                added to (skippedByNumber + skippedExact)
            }
            refreshTSpace()
            refreshTags()
            say(
                "Imported ${report.first} to \"$spaceName\"" +
                    if (report.second > 0) " · skipped ${report.second}" else ""
            )
        }
    }

    /** Exports staged items of the selected space as a backup file text. */
    fun exportTSpaceText(format: ExportFormat, selectedOnly: Boolean): String {
        val current = currentTSpaceItems(_state.value)
        val items = if (selectedOnly) {
            current.filter { it.id in _state.value.tSpaceSelection }
        } else {
            current
        }
        val contacts = items.map { item ->
            val snapshot = item.snapshot
            val notes = listOf(
                snapshot.notes,
                if (snapshot.organization.isNotBlank()) {
                    "Organization: " + snapshot.organization
                } else {
                    ""
                },
                if (snapshot.website.isNotBlank()) {
                    "Website: " + snapshot.website
                } else {
                    ""
                }
            ).filter { it.isNotBlank() }.joinToString("\n")
            snapshot.toExtraContact(newId = item.id).copy(
                notes = notes,
                email = snapshot.email
            )
        }
        val categories = Tags.sharedList(contacts.flatMap { it.tags })
        return when (format) {
            ExportFormat.VCF -> ContactIO.toVCard(contacts)
            ExportFormat.CSV -> ContactIO.toCsv(contacts)
            ExportFormat.JSON -> ContactIO.toJson(contacts, categories)
        }
    }

    fun tSpaceExportCount(selectedOnly: Boolean): Int {
        val current = currentTSpaceItems(_state.value)
        return if (selectedOnly) {
            current.count { it.id in _state.value.tSpaceSelection }
        } else {
            current.size
        }
    }

    fun phonebookExportCount(storageKey: String?): Int =
        _state.value.device.count { storageKey == null || it.storage.key == storageKey }
}
