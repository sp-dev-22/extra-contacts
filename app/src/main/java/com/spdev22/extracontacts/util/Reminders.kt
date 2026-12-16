package com.spdev22.extracontacts.util

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.spdev22.extracontacts.MainActivity
import com.spdev22.extracontacts.data.ContactDb
import com.spdev22.extracontacts.data.LifeLimit
import com.spdev22.extracontacts.data.LifeLimitMath
import com.spdev22.extracontacts.data.TrashItem
import com.spdev22.extracontacts.data.TrashMath

/**
 * AlarmManager scheduling for LifeLimit and fixed-30-day Trash alerts.
 * No WorkManager dependency and no internet. Exact alarms are used only when
 * Android allows them; otherwise the alarm is inexact and still fires.
 */
object ReminderScheduler {
    const val ACTION_LIFE_DUE = "com.spdev22.extracontacts.action.LIFE_DUE"
    const val ACTION_LIFE_DELETE = "com.spdev22.extracontacts.action.LIFE_DELETE"
    const val ACTION_LIFE_DELAY = "com.spdev22.extracontacts.action.LIFE_DELAY"
    const val ACTION_LIFE_SKIP = "com.spdev22.extracontacts.action.LIFE_SKIP"
    const val ACTION_TRASH_WARNING = "com.spdev22.extracontacts.action.TRASH_WARNING"
    const val ACTION_TRASH_EXPIRY = "com.spdev22.extracontacts.action.TRASH_EXPIRY"
    const val ACTION_TRASH_RESTORE = "com.spdev22.extracontacts.action.TRASH_RESTORE"
    const val ACTION_TRASH_DELETE_NOW = "com.spdev22.extracontacts.action.TRASH_DELETE_NOW"
    const val ACTION_TRASH_KEEP_30 = "com.spdev22.extracontacts.action.TRASH_KEEP_30"

    const val EXTRA_LIFE_ID = "life_id"
    const val EXTRA_DAY_KEY = "day_key"
    const val EXTRA_WARNING_BIT = "warning_bit"
    const val EXTRA_OPEN_TAB = "open_tab"
    const val EXTRA_OPEN_SECTION = "open_section"

    private const val CHANNEL_LIFE = "life_limit"
    private const val CHANNEL_TRASH = "trash_alerts"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_LIFE,
                "LifeLimit reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Delete reminders for contacts with a LifeLimit"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TRASH,
                "Trash auto-delete alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts 3, 2 and 1 day before Trash is permanently deleted"
            }
        )
    }

    fun notificationsEnabled(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun notifySafely(context: Context, id: Int, notification: Notification) {
        // Explicit permission check in the same method as notify() so Android
        // Lint can verify POST_NOTIFICATIONS handling on Android 13+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:" + context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun scheduleAll(context: Context) {
        val appContext = context.applicationContext
        ensureChannels(appContext)
        val db = ContactDb(appContext)
        for (limit in db.lifeLimits()) scheduleLifeLimit(appContext, limit)
        scheduleTrash(appContext, db)
    }

    fun scheduleLifeLimit(context: Context, limit: LifeLimit) {
        ensureChannels(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_LIFE_DUE
            data = Uri.parse("extracontacts://life/" + limit.id)
            putExtra(EXTRA_LIFE_ID, limit.id)
        }
        scheduleAlarm(context, limit.dueAt, intent, requestCode("life-" + limit.id))
    }

    fun cancelLifeLimit(context: Context, lifeId: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_LIFE_DUE
            data = Uri.parse("extracontacts://life/" + lifeId)
        }
        cancelAlarm(context, intent, requestCode("life-" + lifeId))
        NotificationManagerCompat.from(context).cancel(lifeNotificationId(lifeId))
    }

    fun scheduleTrash(context: Context, db: ContactDb = ContactDb(context)) {
        ensureChannels(context)
        val now = System.currentTimeMillis()
        val items = db.trashItems().map { item ->
            if (item.autoDeleteAt > 0L) item else {
                val fixed = TrashMath.autoDeleteAt(item.deletedAt)
                db.updateTrashSchedule(item.id, item.deletedAt, fixed, item.warningMask)
                item.copy(autoDeleteAt = fixed)
            }
        }
        val groups = items.groupBy { TrashMath.dayKey(it.autoDeleteAt) }

        for ((dayKey, group) in groups) {
            // Expiry at the earliest exact time in the same-day group. The
            // receiver deletes only due snapshots and reschedules the rest.
            val expiry = group.minOf { it.autoDeleteAt }
            val expiryIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_TRASH_EXPIRY
                data = Uri.parse("extracontacts://trash-expiry/" + dayKey)
                putExtra(EXTRA_DAY_KEY, dayKey)
            }
            scheduleAlarm(
                context, expiry, expiryIntent,
                requestCode("trash-expiry-" + dayKey)
            )

            for ((bit, _) in TrashMath.warningTimes(group.first().autoDeleteAt)) {
                val missing = group.filter { it.warningMask and bit == 0 }
                val intent = Intent(context, ReminderReceiver::class.java).apply {
                    action = ACTION_TRASH_WARNING
                    data = Uri.parse("extracontacts://trash-warning/" + dayKey + "/" + bit)
                    putExtra(EXTRA_DAY_KEY, dayKey)
                    putExtra(EXTRA_WARNING_BIT, bit)
                }
                val code = requestCode("trash-warning-" + dayKey + "-" + bit)
                if (missing.isEmpty()) {
                    cancelAlarm(context, intent, code)
                } else {
                    val daysBefore = TrashMath.daysBeforeForBit(bit)
                    val trigger = missing.minOf {
                        it.autoDeleteAt - daysBefore.toLong() * LifeLimitMath.DAY_MILLIS
                    }
                    // If a warning time has passed but the alert has not been
                    // marked shown (new item, boot, clock change), fire soon
                    // rather than silently skipping that final-days alert.
                    scheduleAlarm(
                        context,
                        if (trigger <= now) now + 5_000L else trigger,
                        intent,
                        code
                    )
                }
            }
        }
    }

    private fun scheduleAlarm(
        context: Context,
        triggerAt: Long,
        intent: Intent,
        requestCode: Int
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val whenMillis = maxOf(triggerAt, System.currentTimeMillis() + 1_000L)
        try {
            // Explicit exact-alarm check in the same method as the exact
            // alarm call so Android Lint can verify SCHEDULE_EXACT_ALARM
            // handling; otherwise fall back to an inexact alarm.
            val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent
                )
            }
        } catch (_: SecurityException) {
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, whenMillis, pendingIntent
                )
            }
        }
    }

    private fun cancelAlarm(context: Context, intent: Intent, requestCode: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun requestCode(key: String): Int = key.hashCode()

    fun lifeNotificationId(lifeId: Long): Int =
        100_000 + (lifeId % 100_000L).toInt()

    fun trashNotificationId(dayKey: String): Int =
        300_000 + (dayKey.hashCode() and 0x3FFFF)

    private fun openLabsIntent(context: Context, section: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, 2)
            putExtra(EXTRA_OPEN_SECTION, section)
        }
        return PendingIntent.getActivity(
            context,
            requestCode("open-labs-" + section),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(
        context: Context,
        action: String,
        data: String,
        extras: Map<String, Any>
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
            this.data = Uri.parse(data)
            for ((key, value) in extras) {
                when (value) {
                    is Long -> putExtra(key, value)
                    is Int -> putExtra(key, value)
                    is String -> putExtra(key, value)
                }
            }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(data + action),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showLifeLimitNotification(context: Context, limit: LifeLimit) {
        ensureChannels(context)
        if (!notificationsEnabled(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_LIFE)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Delete reminder: " + limit.name)
            .setContentText(
                "LifeLimit reached for ${limit.name} (${limit.phone}). " +
                    "Delete moves it to Trash."
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "LifeLimit reached for ${limit.name} (${limit.phone}) in " +
                        "${limit.storageLabel}. Delete moves it to Trash for 30 days."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setContentIntent(openLabsIntent(context, "lifelimit"))
            .addAction(
                android.R.drawable.ic_menu_delete,
                "Delete",
                actionIntent(
                    context, ACTION_LIFE_DELETE,
                    "extracontacts://life-action/delete/" + limit.id,
                    mapOf(EXTRA_LIFE_ID to limit.id)
                )
            )
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                "Delay (1H)",
                actionIntent(
                    context, ACTION_LIFE_DELAY,
                    "extracontacts://life-action/delay/" + limit.id,
                    mapOf(EXTRA_LIFE_ID to limit.id)
                )
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Skip (Not Delete)",
                actionIntent(
                    context, ACTION_LIFE_SKIP,
                    "extracontacts://life-action/skip/" + limit.id,
                    mapOf(EXTRA_LIFE_ID to limit.id)
                )
            )
            .build()
        notifySafely(context, lifeNotificationId(limit.id), notification)
    }

    fun showTrashWarningNotification(
        context: Context,
        items: List<TrashItem>,
        daysBefore: Int
    ) {
        ensureChannels(context)
        if (!notificationsEnabled(context) || items.isEmpty()) return
        val dayKey = TrashMath.dayKey(items.first().autoDeleteAt)
        val earliest = items.minOf { it.autoDeleteAt }
        val latest = items.maxOf { it.autoDeleteAt }
        val whenText = if (TrashMath.dayKey(earliest) == TrashMath.dayKey(latest)) {
            LifeLimitMath.dateLabel(earliest)
        } else {
            LifeLimitMath.dateLabel(earliest) + "–" + LifeLimitMath.dateLabel(latest)
        }
        val countText = if (items.size == 1) "1 Trash contact" else "${items.size} Trash contacts"
        val dayText = if (daysBefore == 1) "1 day" else "$daysBefore days"
        val notification = NotificationCompat.Builder(context, CHANNEL_TRASH)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Trash auto-delete in $dayText")
            .setContentText(
                "$countText will be permanently deleted on $whenText."
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$countText will be permanently deleted on $whenText. " +
                        "Restore them, delete now, or keep them for 30 more days."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setContentIntent(openLabsIntent(context, "trash"))
            .addAction(
                android.R.drawable.ic_menu_revert,
                "Restore",
                actionIntent(
                    context, ACTION_TRASH_RESTORE,
                    "extracontacts://trash-action/restore/" + dayKey,
                    mapOf(EXTRA_DAY_KEY to dayKey)
                )
            )
            .addAction(
                android.R.drawable.ic_menu_delete,
                "Delete Now",
                actionIntent(
                    context, ACTION_TRASH_DELETE_NOW,
                    "extracontacts://trash-action/delete/" + dayKey,
                    mapOf(EXTRA_DAY_KEY to dayKey)
                )
            )
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                "Keep 30 Days",
                actionIntent(
                    context, ACTION_TRASH_KEEP_30,
                    "extracontacts://trash-action/keep/" + dayKey,
                    mapOf(EXTRA_DAY_KEY to dayKey)
                )
            )
            .build()
        notifySafely(context, trashNotificationId(dayKey), notification)
    }

    fun showInfoNotification(context: Context, title: String, text: String, id: Int) {
        ensureChannels(context)
        if (!notificationsEnabled(context)) return
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL_TRASH)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openLabsIntent(context, "trash"))
            .build()
        notifySafely(context, id, notification)
    }
}

/** Handles alarms and notification actions even when the app process is dead. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val action = intent.action.orEmpty()
        val lifeId = intent.getLongExtra(ReminderScheduler.EXTRA_LIFE_ID, 0L)
        val dayKey = intent.getStringExtra(ReminderScheduler.EXTRA_DAY_KEY).orEmpty()
        val warningBit = intent.getIntExtra(ReminderScheduler.EXTRA_WARNING_BIT, 0)

        Thread {
            try {
                handle(appContext, action, lifeId, dayKey, warningBit)
            } catch (_: Throwable) {
                // A reminder failure must never crash the phone process. The
                // next app launch/boot reschedules from durable DB state.
                runCatching { ReminderScheduler.scheduleAll(appContext) }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    private fun handle(
        context: Context,
        action: String,
        lifeId: Long,
        dayKey: String,
        warningBit: Int
    ) {
        val db = ContactDb(context)
        val reader = DeviceContactsReader(context)
        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_LIFE_DUE -> {
                val limit = db.lifeLimit(lifeId) ?: return
                if (limit.dueAt > System.currentTimeMillis() + 60_000L) {
                    ReminderScheduler.scheduleLifeLimit(context, limit)
                } else {
                    ReminderScheduler.showLifeLimitNotification(context, limit)
                }
            }

            ReminderScheduler.ACTION_LIFE_DELETE -> {
                val limit = db.lifeLimit(lifeId) ?: return
                val result = ContactOperations.deleteLifeLimitContact(
                    context, db, reader, limit
                )
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.lifeNotificationId(lifeId))
                if (!result.success) {
                    ReminderScheduler.showInfoNotification(
                        context, "LifeLimit delete failed", result.message,
                        ReminderScheduler.lifeNotificationId(lifeId)
                    )
                }
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_LIFE_DELAY -> {
                val limit = db.lifeLimit(lifeId) ?: return
                val due = LifeLimitMath.delayedDueAt(
                    System.currentTimeMillis(), limit.dueAt
                )
                db.updateLifeLimitDue(limit.id, due)
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.lifeNotificationId(lifeId))
                ReminderScheduler.scheduleLifeLimit(context, limit.copy(dueAt = due))
            }

            ReminderScheduler.ACTION_LIFE_SKIP -> {
                db.deleteLifeLimit(lifeId)
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.lifeNotificationId(lifeId))
            }

            ReminderScheduler.ACTION_TRASH_WARNING -> {
                val group = db.trashItems().filter {
                    TrashMath.dayKey(it.autoDeleteAt) == dayKey &&
                        it.warningMask and warningBit == 0 &&
                        it.autoDeleteAt > System.currentTimeMillis()
                }
                if (group.isNotEmpty()) {
                    ReminderScheduler.showTrashWarningNotification(
                        context, group, TrashMath.daysBeforeForBit(warningBit)
                    )
                    // Mark even if notifications are disabled: Labs Trash
                    // shows the countdown, and this prevents duplicate alerts.
                    for (item in group) db.markTrashWarning(item.id, warningBit)
                }
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_TRASH_EXPIRY -> {
                val now = System.currentTimeMillis()
                val due = db.trashItems().filter {
                    it.autoDeleteAt in 1..now
                }
                val deleted = db.deleteTrashBatch(due.map { it.id })
                if (deleted > 0) {
                    ReminderScheduler.showInfoNotification(
                        context,
                        "Trash permanently deleted",
                        if (deleted == 1) {
                            "1 Trash contact was permanently deleted after 30 days."
                        } else {
                            "$deleted Trash contacts were permanently deleted after 30 days."
                        },
                        400_001
                    )
                }
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_TRASH_RESTORE -> {
                val group = db.trashItems().filter {
                    TrashMath.dayKey(it.autoDeleteAt) == dayKey
                }
                var restored = 0
                var failed = 0
                for (item in group) {
                    val result = ContactOperations.restoreTrashItem(
                        context, db, reader, item
                    )
                    if (result.success) restored++ else failed++
                }
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.trashNotificationId(dayKey))
                ReminderScheduler.showInfoNotification(
                    context,
                    "Trash restore",
                    "Restored $restored contact(s)" +
                        if (failed > 0) "; $failed could not be restored." else ".",
                    ReminderScheduler.trashNotificationId(dayKey)
                )
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_TRASH_DELETE_NOW -> {
                val group = db.trashItems().filter {
                    TrashMath.dayKey(it.autoDeleteAt) == dayKey
                }
                db.deleteTrashBatch(group.map { it.id })
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.trashNotificationId(dayKey))
                ReminderScheduler.scheduleAll(context)
            }

            ReminderScheduler.ACTION_TRASH_KEEP_30 -> {
                val now = System.currentTimeMillis()
                val group = db.trashItems().filter {
                    TrashMath.dayKey(it.autoDeleteAt) == dayKey
                }
                for (item in group) {
                    db.updateTrashSchedule(
                        item.id,
                        deletedAt = now,
                        autoDeleteAt = TrashMath.autoDeleteAt(now),
                        warningMask = 0
                    )
                }
                NotificationManagerCompat.from(context)
                    .cancel(ReminderScheduler.trashNotificationId(dayKey))
                ReminderScheduler.scheduleAll(context)
            }
        }
    }
}


/** Exported only for system boot/package-replaced broadcasts. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            Thread {
                try {
                    ReminderScheduler.scheduleAll(appContext)
                } catch (_: Throwable) {
                    // Next launch reschedules from durable state.
                } finally {
                    pendingResult.finish()
                }
            }.start()
        }
    }
}
