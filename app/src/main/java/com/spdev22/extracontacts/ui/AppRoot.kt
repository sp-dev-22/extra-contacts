package com.spdev22.extracontacts.ui

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.spdev22.extracontacts.ui.theme.ExtraContactsTheme
import com.spdev22.extracontacts.ui.theme.LocalPalette
import com.spdev22.extracontacts.util.IntentHelper

@Composable
fun AppRoot(vm: AppViewModel) {
    val state by vm.state.collectAsState()
    ExtraContactsTheme(mode = state.themeMode) {
        AppScaffold(state, vm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScaffold(state: UiState, vm: AppViewModel) {
    val p = LocalPalette.current
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddExtra by remember { mutableStateOf(false) }
    var showAddDevice by remember { mutableStateOf(false) }
    var showImportExport by remember { mutableStateOf(false) }
    var pendingBatch by remember { mutableStateOf<BatchAction?>(null) }
    var pendingCallNumber by remember { mutableStateOf<String?>(null) }

    // CALL_PHONE is requested at runtime, the first time the user taps Call.
    // If it is denied, the dialer opens instead and the user is told why.
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val number = pendingCallNumber
        pendingCallNumber = null
        if (number == null) return@rememberLauncherForActivityResult
        if (granted) {
            IntentHelper.call(view.context, number)
        } else {
            vm.showMessage("Call permission denied — opened the dialer instead")
            IntentHelper.dial(view.context, number)
        }
    }

    fun handleCall(number: String) {
        if (IntentHelper.call(view.context, number)) return
        if (vm.hasCallPermission()) {
            // Permission is granted but the call still failed — dial instead.
            IntentHelper.dial(view.context, number)
        } else {
            pendingCallNumber = number
            callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }

    // Keep the system bars in step with the in-app day / night choice.
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !state.dark
            controller.isAppearanceLightNavigationBars = !state.dark
        }
    }

    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            val undoAvailable = state.pendingUndo.isNotEmpty()
            val result = if (undoAvailable) {
                snackbarHostState.showSnackbar(
                    message = msg,
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long
                )
            } else {
                snackbarHostState.showSnackbar(msg)
            }
            if (result == SnackbarResult.ActionPerformed) vm.undoDelete()
            vm.clearMessage()
        }
    }

    LaunchedEffect(state.hasPermission, state.deviceLoaded) {
        if (state.hasPermission && !state.deviceLoaded && !state.loadingDevice) {
            vm.loadDeviceContacts()
        }
    }

    val onExtraTab = state.tab == 0
    val selectionCount = if (onExtraTab) state.extraSelection.size else state.deviceSelection.size

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                "Extra Contacts",
                                color = p.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                            Text(
                                "Private, offline — kept out of your phonebook",
                                color = p.textDim,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        // Import / Export lives in the header so both tabs have
                        // room for their two filter layers.
                        IconButton(onClick = { showImportExport = true }) {
                            Icon(
                                AppIcons.ImportExport,
                                contentDescription = "Import / Export",
                                tint = p.accentSoft
                            )
                        }
                        IconButton(onClick = { vm.cycleTheme() }) {
                            Icon(
                                if (state.dark) AppIcons.Sun else AppIcons.Moon,
                                contentDescription = "Theme: ${state.themeMode.label} — tap to change",
                                tint = p.accent
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = p.bg)
                )
                TabRow(
                    selectedTabIndex = state.tab,
                    containerColor = p.bg,
                    contentColor = p.accent
                ) {
                    Tab(
                        selected = onExtraTab,
                        onClick = { vm.selectTab(0); vm.clearSelection() },
                        text = { Text("Extra Contacts") },
                        selectedContentColor = p.accent,
                        unselectedContentColor = p.textDim
                    )
                    Tab(
                        selected = !onExtraTab,
                        onClick = { vm.selectTab(1); vm.clearSelection() },
                        text = { Text("Device Contacts") },
                        selectedContentColor = p.accent,
                        unselectedContentColor = p.textDim
                    )
                }
            }
        },
        floatingActionButton = {
            if (onExtraTab) {
                FloatingActionButton(
                    onClick = { showAddExtra = true },
                    containerColor = p.accent
                ) {
                    Icon(AppIcons.Add, contentDescription = "Add contact", tint = Color.White)
                }
            } else if (state.hasPermission) {
                FloatingActionButton(
                    onClick = { showAddDevice = true },
                    containerColor = p.accent
                ) {
                    Icon(AppIcons.Add, contentDescription = "Add phone contact", tint = Color.White)
                }
            }
        },
        bottomBar = {
            if (selectionCount > 0) {
                Surface(color = p.surfaceHi) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "$selectionCount selected",
                                color = p.onSurface,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { vm.selectAllVisible() }) {
                                Icon(
                                    AppIcons.SelectAll,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Select all", color = p.accent)
                            }
                            TextButton(onClick = { vm.clearSelection() }) {
                                Text("Clear", color = p.textDim)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { pendingBatch = BatchAction.COPY },
                                modifier = Modifier.weight(1f)
                            ) { Text("Copy", color = p.accent) }
                            Button(
                                onClick = { pendingBatch = BatchAction.MOVE },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                            ) { Text("Move", color = Color.White) }
                            Button(
                                onClick = {
                                    if (onExtraTab) vm.deleteExtraBatch() else vm.deleteDeviceBatch()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = p.red)
                            ) { Text("Delete", color = Color.White) }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (onExtraTab) {
                ExtraContactsTab(state, vm, onAddRequested = { showAddExtra = true }, onCall = ::handleCall)
            } else {
                DeviceContactsTab(state, vm, onAddRequested = { showAddDevice = true }, onCall = ::handleCall)
            }
        }
    }

    if (showAddExtra) {
        ExtraContactDialog(
            initial = null,
            allTags = state.tags,
            onAddTag = { vm.addTag(it) },
            onDismiss = { showAddExtra = false },
            onSave = { name, phone, tags, notes, email, birthday ->
                vm.addExtra(name, phone, tags, notes, email, birthday)
            }
        )
    }

    if (showAddDevice) {
        DeviceContactDialog(
            onDismiss = { showAddDevice = false },
            onSave = { name, number, email -> vm.addDeviceContact(name, number, email) }
        )
    }

    if (showImportExport) {
        ImportExportSheet(
            totalContacts = state.extra.size,
            exportText = { vm.exportText(it) },
            onImport = { list, skip, categories -> vm.importContacts(list, skip, categories) },
            onExported = { vm.markBackupDone() },
            themeMode = state.themeMode,
            onThemeMode = { vm.setThemeMode(it) },
            birthdayReminderEnabled = vm.isBirthdayReminderEnabled(),
            onBirthdayReminder = { vm.setBirthdayReminderEnabled(it) },
            onDismiss = { showImportExport = false }
        )
    }

    val action = pendingBatch
    if (action != null) {
        val destination = if (onExtraTab) "Device Contacts" else "Extra Contacts"
        val verb = if (action == BatchAction.COPY) "Copy" else "Move"
        ConfirmDialog(
            title = "$verb to $destination?",
            message = if (action == BatchAction.COPY)
                "$selectionCount contact(s) will be added to $destination. The originals stay where they are."
            else
                "$selectionCount contact(s) will be moved to $destination and removed from " +
                    (if (onExtraTab) "Extra Contacts." else "your phone contacts."),
            confirmLabel = verb,
            confirmTint = p.accent,
            onConfirm = {
                when (action) {
                    BatchAction.COPY ->
                        if (onExtraTab) vm.copyExtraToDeviceBatch() else vm.copyDeviceToExtraBatch()
                    BatchAction.MOVE ->
                        if (onExtraTab) vm.moveExtraToDevice() else vm.moveDeviceToExtra()
                }
            },
            onDismiss = { pendingBatch = null }
        )
    }
}

private enum class BatchAction { COPY, MOVE }
