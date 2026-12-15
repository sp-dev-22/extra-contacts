package com.spdev22.extracontacts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spdev22.extracontacts.ui.AppRoot
import com.spdev22.extracontacts.ui.AppViewModel
import com.spdev22.extracontacts.util.ReminderScheduler
import java.io.File

class MainActivity : ComponentActivity() {
    private var requestedTab by mutableStateOf<Int?>(null)
    private var requestedSection by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        readOpenRequest(intent)
        installCrashCapture()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val crashReport = readCrashReport()
        setContent {
            val vm: AppViewModel = viewModel()
            AppRoot(vm, requestedTab, requestedSection)
            var showCrash by remember { mutableStateOf(crashReport != null) }
            if (showCrash && crashReport != null) {
                AlertDialog(
                    onDismissRequest = { showCrash = false },
                    title = { Text("Last crash report") },
                    text = {
                        Column(
                            Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(crashReport)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("Extra Contacts crash", crashReport)
                            )
                            clearCrashReport()
                            showCrash = false
                        }) { Text("Copy & close") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            clearCrashReport()
                            showCrash = false
                        }) { Text("Close") }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenRequest(intent)
    }

    private fun readOpenRequest(intent: Intent?) {
        if (intent == null) return
        if (intent.hasExtra(ReminderScheduler.EXTRA_OPEN_TAB)) {
            requestedTab = intent.getIntExtra(ReminderScheduler.EXTRA_OPEN_TAB, 2)
            requestedSection = intent.getStringExtra(ReminderScheduler.EXTRA_OPEN_SECTION)
        }
    }

    /**
     * Saves any uncaught exception to a file so the next launch can show it.
     * There is no internet permission, so nothing is ever sent anywhere —
     * the user copies the report manually if they want to share it.
     */
    private fun installCrashCapture() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(filesDir, CRASH_FILE).writeText(
                    "Extra Contacts crash\n" +
                        "Thread: ${thread.name}\n\n" +
                        error.stackTraceToString()
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun readCrashReport(): String? = runCatching {
        File(filesDir, CRASH_FILE).takeIf { it.exists() }?.readText()
    }.getOrNull()

    private fun clearCrashReport() {
        runCatching { File(filesDir, CRASH_FILE).delete() }
    }

    private companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}
