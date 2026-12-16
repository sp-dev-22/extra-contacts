package com.spdev22.extracontacts.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.spdev22.extracontacts.data.ContactStorage
import com.spdev22.extracontacts.data.DeviceContact
import com.spdev22.extracontacts.data.ExtraContact
import com.spdev22.extracontacts.ui.theme.ExtraContactsTheme
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.IntentHelper

@Composable
fun AppRoot(vm: AppViewModel, requestedTab: Int? = null, requestedSection: String? = null) {
    val state by vm.state.collectAsState()
    ExtraContactsTheme(mode = state.themeMode) {
        AppScaffold(state, vm, requestedTab, requestedSection)
    }
}

private data class TransferRequest(
    val mode: TransferMode,
    val count: Int,
    val sourceKey: String?,
    val onChoose: (ContactStorage) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScaffold(
    state: UiState,
    vm: AppViewModel,
    requestedTab: Int?,
    requestedSection: String?
) {
    val p = LocalPalette.current
    val view = LocalView.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddExtra by remember { mutableStateOf(false) }
    var showAddPhonebook by remember { mutableStateOf(false) }
    var addPhonebookStorage by remember { mutableStateOf<ContactStorage?>(null) }
    var showExtraImportExport by remember { mutableStateOf(false) }
    var showPhonebookImportExport by remember { mutableStateOf(false) }
    var transferRequest by remember { mutableStateOf<TransferRequest?>(null) }
    var showSaveTSpaceChooser by remember { mutableStateOf(false) }
    var lifeExtra by remember { mutableStateOf<ExtraContact?>(null) }
    var lifeDevice by remember { mutableStateOf<DeviceContact?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    var pendingCallNumber by remember { mutableStateOf<String?>(null) }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val number = pendingCallNumber
        pendingCallNumber = null
        if (number == null) return@rememberLauncherForActivityResult
        if (granted) IntentHelper.call(view.context, number)
        else {
            vm.showMessage("Call permission denied — opened the dialer instead")
            IntentHelper.dial(view.context, number)
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) vm.showMessage("Notifications off — LifeLimit/Trash alerts won't show")
    }
    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun handleCall(number: String) {
        if (IntentHelper.call(view.context, number)) return
        if (vm.hasCallPermission()) IntentHelper.dial(view.context, number)
        else {
            pendingCallNumber = number
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !state.dark
            controller.isAppearanceLightNavigationBars = !state.dark
        }
    }
    LaunchedEffect(requestedTab, requestedSection) {
        if (requestedTab != null) {
            vm.selectTab(requestedTab)
            vm.clearSelection()
        }
        if (!requestedSection.isNullOrBlank()) vm.setLabsSection(requestedSection)
    }
    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            val result = if (state.pendingUndoTrashIds.isNotEmpty()) {
                snackbarHostState.showSnackbar(
                    message = msg, actionLabel = "Undo",
                    duration = SnackbarDuration.Long
                )
            } else snackbarHostState.showSnackbar(msg)
            if (result == SnackbarResult.ActionPerformed) vm.undoDelete()
            vm.clearMessage()
        }
    }
    LaunchedEffect(state.hasPermission, state.deviceLoaded) {
        if (state.hasPermission && !state.deviceLoaded && !state.loadingDevice) {
            vm.loadDeviceContacts()
        }
    }

    val selectionCount = when (state.tab) {
        0 -> state.extraSelection.size
        1 -> state.deviceSelection.size
        else -> 0
    }
    val title = when (state.tab) {
        0 -> "Extra Contacts"
        1 -> "Phonebook Contacts"
        else -> "Labs"
    }
    val count = when (state.tab) {
        0 -> state.extra.size
        1 -> state.device.size
        else -> state.tSpace.size + state.trash.size + state.lifeLimits.size
    }

    fun openAdd() {
        when (state.tab) {
            0 -> showAddExtra = true
            1 -> if (state.hasPermission) {
                val default = state.effectiveDefaultStorage()
                addPhonebookStorage = if (default.isExtra) ContactStorage.PHONE else default
                showAddPhonebook = true
            } else vm.showMessage("Allow Contacts permission first")
            else -> {
                val default = state.effectiveDefaultStorage()
                if (default.isExtra) showAddExtra = true
                else if (state.hasPermission) {
                    addPhonebookStorage = default
                    showAddPhonebook = true
                } else {
                    vm.selectTab(1)
                    vm.showMessage("Allow Contacts permission first")
                }
            }
        }
    }

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title, color = p.onSurface, fontWeight = FontWeight.Bold,
                            fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        CountBadge(count)
                    }
                },
                actions = {
                    if (state.tab == 0) {
                        IconButton(onClick = { showExtraImportExport = true }) {
                            Icon(AppIcons.ImportExport, "Extra import/export", tint = p.accentSoft)
                        }
                    } else if (state.tab == 1) {
                        IconButton(onClick = { showPhonebookImportExport = true }) {
                            Icon(AppIcons.ImportExport, "Phonebook import/export", tint = p.accentSoft)
                        }
                    }
                    IconButton(onClick = { vm.cycleTheme() }) {
                        Icon(
                            if (state.dark) AppIcons.Sun else AppIcons.Moon,
                            contentDescription = "Theme: ${state.themeMode.label}",
                            tint = p.accent
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.bg)
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { openAdd() }, containerColor = p.accent) {
                Icon(AppIcons.Add, contentDescription = "Add", tint = Color.White)
            }
        },
        bottomBar = {
            Column {
                if (selectionCount > 0 && state.tab < 2) {
                    Surface(color = p.surfaceHi) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "$selectionCount selected", color = p.onSurface,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { vm.selectAllVisible() }) {
                                    Icon(AppIcons.SelectAll, null, tint = p.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("All", color = p.accent)
                                }
                                TextButton(onClick = { vm.clearSelection() }) {
                                    Text("Clear", color = p.textDim)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (state.tSpaces.size > 1) {
                                        showSaveTSpaceChooser = true
                                    } else {
                                        vm.saveSelectedToTSpace()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(AppIcons.Labs, null, tint = p.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (state.tSpaces.size > 1) {
                                        "Save to T-Space… (originals stay)"
                                    } else {
                                        "Save to \"" +
                                            (selectedTSpace(state)?.name ?: "Main") +
                                            "\" (originals stay)"
                                    },
                                    color = p.accent
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        transferRequest = TransferRequest(
                                            TransferMode.COPY, selectionCount,
                                            if (state.tab == 0) ContactStorage.EXTRA.key else null
                                        ) { destination ->
                                            if (state.tab == 0) {
                                                vm.transferExtra(
                                                    state.extra.filter { it.id in state.extraSelection },
                                                    destination, TransferMode.COPY
                                                )
                                            } else {
                                                vm.transferDevice(
                                                    state.device.filter { it.rawContactId in state.deviceSelection },
                                                    destination, TransferMode.COPY
                                                )
                                            }
                                            vm.clearSelection()
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(AppIcons.Copy, null, tint = p.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy to…", color = p.accent)
                                }
                                Button(
                                    onClick = {
                                        transferRequest = TransferRequest(
                                            TransferMode.MOVE, selectionCount,
                                            if (state.tab == 0) ContactStorage.EXTRA.key else null
                                        ) { destination ->
                                            if (state.tab == 0) {
                                                vm.transferExtra(
                                                    state.extra.filter { it.id in state.extraSelection },
                                                    destination, TransferMode.MOVE
                                                )
                                            } else {
                                                vm.transferDevice(
                                                    state.device.filter { it.rawContactId in state.deviceSelection },
                                                    destination, TransferMode.MOVE
                                                )
                                            }
                                            vm.clearSelection()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                                ) {
                                    Icon(AppIcons.Move, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Move to…", color = Color.White)
                                }
                                Button(
                                    onClick = { confirmBatchDelete = true },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = p.red)
                                ) { Text("Delete", color = Color.White) }
                            }
                        }
                    }
                }
                NavigationBar(containerColor = p.surfaceHi) {
                    NavigationBarItem(
                        selected = state.tab == 0,
                        onClick = { vm.selectTab(0); vm.clearSelection() },
                        icon = { Icon(AppIcons.Shield, contentDescription = null) },
                        label = { Text("Extra Contacts", fontSize = 10.sp, maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = state.tab == 1,
                        onClick = { vm.selectTab(1); vm.clearSelection() },
                        icon = { Icon(AppIcons.Contacts, contentDescription = null) },
                        label = { Text("Phonebook Contacts", fontSize = 10.sp, maxLines = 1) }
                    )
                    NavigationBarItem(
                        selected = state.tab == 2,
                        onClick = { vm.selectTab(2); vm.clearSelection() },
                        icon = { Icon(AppIcons.Labs, contentDescription = null) },
                        label = { Text("Labs", fontSize = 10.sp, maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (state.tab) {
                0 -> ExtraContactsTab(
                    state = state, vm = vm,
                    onAddRequested = { showAddExtra = true },
                    onCall = ::handleCall,
                    onSaveDefault = { vm.saveExtraToDefault(it) },
                    onCopyTo = { contact ->
                        transferRequest = TransferRequest(
                            TransferMode.COPY, 1, ContactStorage.EXTRA.key
                        ) { vm.transferExtra(listOf(contact), it, TransferMode.COPY) }
                    },
                    onMoveTo = { contact ->
                        transferRequest = TransferRequest(
                            TransferMode.MOVE, 1, ContactStorage.EXTRA.key
                        ) { vm.transferExtra(listOf(contact), it, TransferMode.MOVE) }
                    },
                    onLifeLimit = { lifeExtra = it },
                    onRequestNotifications = { requestNotifications() }
                )
                1 -> DeviceContactsTab(
                    state = state, vm = vm,
                    onAddRequested = { openAdd() },
                    onCall = ::handleCall,
                    onSaveDefault = { vm.saveDeviceToDefault(it) },
                    onCopyTo = { contact ->
                        transferRequest = TransferRequest(
                            TransferMode.COPY, 1, contact.storage.key
                        ) { vm.transferDevice(listOf(contact), it, TransferMode.COPY) }
                    },
                    onMoveTo = { contact ->
                        transferRequest = TransferRequest(
                            TransferMode.MOVE, 1, contact.storage.key
                        ) { vm.transferDevice(listOf(contact), it, TransferMode.MOVE) }
                    },
                    onLifeLimit = { lifeDevice = it }
                )
                else -> LabsTab(
                    vm = vm, state = state,
                    onRequestNotifications = { requestNotifications() }
                )
            }
        }
    }

    if (showAddExtra) {
        ExtraContactDialog(
            initial = null, allTags = state.tags,
            onAddTag = { vm.addTag(it) },
            onDismiss = { showAddExtra = false },
            onSave = { name, phone, tags, notes, email, birthday, lifeLimitAt ->
                vm.addExtra(name, phone, tags, notes, email, birthday, lifeLimitAt)
                if (lifeLimitAt > 0L) requestNotifications()
            }
        )
    }
    if (showAddPhonebook) {
        val phonebookStorages = state.storages.filter { !it.isExtra }
        val defaultStorage = addPhonebookStorage?.takeIf { !it.isExtra && it.canWrite }
            ?: state.effectiveDefaultStorage().takeIf { !it.isExtra }
            ?: ContactStorage.PHONE
        PhonebookContactDialog(
            storages = phonebookStorages,
            defaultStorage = defaultStorage,
            allCategories = state.tags,
            onAddCategory = { vm.addTag(it) },
            onDismiss = { showAddPhonebook = false },
            onSave = { name, number, email, storage, categories, birthday, lifeLimitAt ->
                vm.addPhonebookContact(
                    name, number, email, storage, categories, birthday, lifeLimitAt
                )
                if (lifeLimitAt > 0L) requestNotifications()
            }
        )
    }
    if (showExtraImportExport) {
        ImportExportSheet(
            title = "Extra import/export",
            totalContacts = state.extra.size,
            filePrefix = "extra-contacts",
            exportScopes = listOf(
                ImportExportScope(ContactStorage.EXTRA.key, "Extra", state.extra.size)
            ),
            exportText = { format, _ -> vm.exportExtraText(format) },
            importDestinations = listOf(
                state.storageByKey(ContactStorage.EXTRA.key) ?: ContactStorage.EXTRA
            ),
            initialDestinationKey = ContactStorage.EXTRA.key,
            onImport = { list, skip, asCategories, _ ->
                val contacts = if (asCategories) list
                else list.map { it.copy(tags = emptyList()) }
                vm.importExtraContacts(contacts, skip)
                showExtraImportExport = false
            },
            onExported = { vm.markBackupDone() },
            onMessage = { vm.showMessage(it) },
            onDismiss = { showExtraImportExport = false }
        )
    }
    if (showPhonebookImportExport) {
        val phonebookStorages = state.storages.filter { !it.isExtra }
        val default = state.effectiveDefaultStorage()
        ImportExportSheet(
            title = "Phonebook import/export",
            totalContacts = state.device.size,
            filePrefix = "phonebook-contacts",
            exportScopes = listOf(
                ImportExportScope(null, "All", state.device.size)
            ) + phonebookStorages.map { ImportExportScope(it.key, it.label, it.count) },
            exportText = { format, scopeKey -> vm.exportPhonebookText(format, scopeKey) },
            importDestinations = phonebookStorages.filter { it.canWrite },
            initialDestinationKey = if (default.isExtra) ContactStorage.PHONE.key else default.key,
            onImport = { list, skip, asCategories, destinationKey ->
                val destination = state.storageByKey(destinationKey)
                if (destination == null) vm.showMessage("Choose a Phonebook storage first")
                else {
                    val contacts = if (asCategories) list
                    else list.map { it.copy(tags = emptyList()) }
                    vm.importPhonebookContacts(contacts, skip, destination)
                    showPhonebookImportExport = false
                }
            },
            onExported = { vm.markBackupDone() },
            onMessage = { vm.showMessage(it) },
            onDismiss = { showPhonebookImportExport = false }
        )
    }

    if (showSaveTSpaceChooser) {
        TSpaceChooserSheet(
            title = "Save $selectionCount to T-Space",
            subtitle = "Staging copies, originals stay. Exact duplicates " +
                "in the chosen space are skipped.",
            spaces = state.tSpaces,
            selectedSpaceId = state.selectedTSpaceId,
            onChoose = { space -> vm.saveSelectedToTSpace(space.id) },
            onDismiss = { showSaveTSpaceChooser = false }
        )
    }

    val request = transferRequest
    if (request != null) {
        DestinationChooserSheet(
            mode = request.mode, count = request.count,
            storages = state.storages, sourceKey = request.sourceKey,
            onChoose = { request.onChoose(it) },
            onDismiss = { transferRequest = null }
        )
    }
    val extraForLife = lifeExtra
    if (extraForLife != null) {
        LifeLimitDialog(
            contactName = extraForLife.name,
            initialDueAt = extraForLife.lifeLimitAt,
            onSave = { dueAt ->
                vm.setExtraLifeLimit(extraForLife, dueAt)
                if (dueAt > 0L) requestNotifications()
            },
            onDismiss = { lifeExtra = null }
        )
    }
    val deviceForLife = lifeDevice
    if (deviceForLife != null) {
        LifeLimitDialog(
            contactName = deviceForLife.name,
            initialDueAt = deviceForLife.lifeLimitAt,
            onSave = { dueAt ->
                vm.setDeviceLifeLimit(deviceForLife, dueAt)
                if (dueAt > 0L) requestNotifications()
            },
            onDismiss = { lifeDevice = null }
        )
    }
    if (confirmBatchDelete) {
        ConfirmDialog(
            title = "Delete to Trash?",
            message = "$selectionCount contact(s) move to Labs > Trash. " +
                "Auto-delete after 30 days, with alerts 3, 2 and 1 day before.",
            confirmLabel = "Move to Trash",
            onConfirm = {
                if (state.tab == 0) vm.deleteExtraBatch() else vm.deleteDeviceBatch()
            },
            onDismiss = { confirmBatchDelete = false }
        )
    }
}
