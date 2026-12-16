package com.spdev22.extracontacts.data

import android.content.Context

/** Day / night choice: follow the system, or force dark / light. */
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

/**
 * Tiny wrapper over SharedPreferences for the pieces of app state that must
 * survive restarts: the theme choice, the hidden stores, default save storage,
 * the last backup time and the birthday-reminder switch.
 */
class Prefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("extra_contacts_prefs", Context.MODE_PRIVATE)

    /** Theme mode. Migrates the old boolean `dark_theme` (default dark) once. */
    var themeMode: ThemeMode
        get() {
            val stored = sp.getString("theme_mode", null)
            if (stored != null) {
                return runCatching { ThemeMode.valueOf(stored) }.getOrNull() ?: ThemeMode.DARK
            }
            return if (sp.getBoolean("dark_theme", true)) ThemeMode.DARK else ThemeMode.LIGHT
        }
        set(value) = sp.edit().putString("theme_mode", value.name).apply()

    /** Kept for callers that only need the resolved dark/light flag. */
    var darkTheme: Boolean
        get() = themeMode == ThemeMode.DARK
        set(value) {
            themeMode = if (value) ThemeMode.DARK else ThemeMode.LIGHT
        }

    /** Stores the user has chosen to hide from the Phonebook Contacts tab. */
    var hiddenStores: Set<String>
        get() = sp.getStringSet("hidden_stores", emptySet()) ?: emptySet()
        set(value) = sp.edit().putStringSet("hidden_stores", value).apply()

    /** Epoch millis of the last successful export (any format). 0 = never. */
    var lastBackupAt: Long
        get() = sp.getLong("last_backup_at", 0L)
        set(value) = sp.edit().putLong("last_backup_at", value).apply()

    /** Actual storage key used for new/default saves. Extra is the safe fallback. */
    var defaultStorageKey: String
        get() = sp.getString("default_storage_key", ContactStorage.EXTRA.key)
            ?: ContactStorage.EXTRA.key
        set(value) = sp.edit().putString("default_storage_key", value).apply()

    /** Currently selected named T-Space id. 0 = default/first space. */
    var selectedTSpaceId: Long
        get() = sp.getLong("selected_t_space_id", 0L)
        set(value) = sp.edit().putLong("selected_t_space_id", value).apply()

    /** Birthday reminder on launch (offline, in-app only). Default on. */
    var birthdayReminderEnabled: Boolean
        get() = sp.getBoolean("birthday_reminder", true)
        set(value) = sp.edit().putBoolean("birthday_reminder", value).apply()
}
