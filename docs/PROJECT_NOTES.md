# Project notes — Extra Contacts (Android)

Everything a future session needs to keep working on this app. Read this first.

---

## Identity

| | |
| --- | --- |
| Repository | `sp-dev-22/extra-contacts` (public) |
| Package / applicationId | `com.spdev22.extracontacts` |
| App name | Extra Contacts |
| Tagline | Private, offline — kept out of your phonebook |
| Version | **0.1.2** (versionCode **3**) |
| SDK | minSdk **26** (Android 8) · targetSdk **35** · compileSdk **35** |
| Owner | Somdatt Prajapat (`sp-dev-22`) |
| License | PolyForm Noncommercial 1.0.0 (see `LICENSE`) |

This is a fresh start: versioning begins at 0.1.0, the database schema is
complete from DB_VERSION 1, and there is no legacy version history in the code.

---

## Build & release

- CI is GitHub Actions: `.github/workflows/build.yml`. It runs on push to
  `main`, on `v*` tags, on PRs to `main`, and on manual dispatch. **Unit tests
  (`testDebugUnitTest`) and Android Lint (`lintDebug`) run first, before the
  build steps.**
- Each run builds a **release** APK and a **debug** APK and uploads both as
  artifacts (`extra-contacts-release-apk`, `extra-contacts-debug-apk`).
- Pushing a tag such as `v0.1.0` also attaches both APKs to a GitHub Release.
- Stack: Kotlin 2.0.21 · AGP 8.7.2 · Gradle 8.9 · Compose BOM 2024.10.01 · JDK 17.

### Signing

Release signing is optional in CI. If the Actions secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` are set, the release APK
is signed with that fixed keystore; otherwise the release APK is unsigned and
the debug APK is the installable test build. Secret values are never committed
to this repository.

**Before the app is used for real data, set up one fixed release keystore and
never replace it** — changing the signing key means users must uninstall
(losing app-private data) before installing a build signed with the new key.

### Shipping a new version

1. Edit the code.
2. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`.
3. Commit / push to `main` — Actions builds automatically.
4. Optionally push a tag (e.g. `v0.2.0`) to attach the APKs to a Release.

---

## Architecture

All code lives in `app/src/main/java/com/spdev22/extracontacts/`.

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Single activity, edge-to-edge, hosts `AppRoot`. |
| `data/ExtraContact.kt` | Private contact model + `Tags` helper (comma-separated storage) + `Birthday` helpers (stored "MM-dd"). Fields: name, phone, extraPhones, email, categories (tags), notes, pinned, birthday, createdAt. **The UI calls tags "Categories".** |
| `data/DeviceContact.kt` | Device contact model + `ContactSource` enum (PHONE/SIM/GMAIL/WHATSAPP/TELEGRAM/OTHER). |
| `data/ContactDb.kt` | Plain `SQLiteOpenHelper` store (table `extra_contacts` + `tags` table), DB_VERSION **1** with the complete schema. No Room. Tag names are case-insensitive; `renameTag()` renames everywhere. Future upgrades: in-place `ALTER TABLE` only, never drop data. |
| `data/Prefs.kt` | SharedPreferences: `themeMode` (System/Dark/Light), `hiddenStores`, `lastBackupAt` (7-day backup reminder), `birthdayReminderEnabled`. |
| `util/PhoneUtils.kt` | Smart `+91` normalisation, country-code-aware `matchKey`, pretty display. |
| `util/ContactIO.kt` | vCard / CSV / JSON import & export: UID on export, one TEL line per number, EMAIL + BDAY, JSON object backup `{version, contacts, categories}` keeping `createdAt` and orphan categories. Plain-array JSON backups also import. |
| `util/DeviceContactsReader.kt` | Reads + edits the device contacts provider (background thread, no row cap) — delete, batch delete, add (keeps email and extra phone rows). |
| `util/DuplicateDetector.kt` | Duplicate grouping by name (similarity-based, e.g. "Rahul" vs "Rahul Kumar") or by phone. |
| `util/IntentHelper.kt` | Call / WhatsApp / SMS / share / open-in-contacts intents. `call()` fires a single ACTION_CALL and returns false when CALL_PHONE is not granted (caller requests it); the dialer is the fallback. |
| `ui/theme/Theme.kt` | `Palette` + `LocalPalette`; `LightPalette` (Bright White) and `DarkPalette` (Dark Black). |
| `ui/AppViewModel.kt` | All state + logic + pure filter helpers (`extraVisibleList`, `deviceVisibleList`, `mergeGroups`, counts). Owns delete-Undo, ContentObserver auto-refresh of Device Contacts, the WRITE_CONTACTS guard, and once-per-launch birthday / backup notices. |
| `ui/AppRoot.kt` | Scaffold: top bar (theme toggle cycles System → Dark → Light), tab row, FAB, batch-selection bar, dialogs. Owns the CALL_PHONE runtime-permission launcher and the Undo Snackbar. |
| `ui/Common.kt` | Avatar, pill, search field, filter dropdown, empty state. |
| `ui/AppIcons.kt` | Hand-rolled vector icons (keeps the APK small). |
| `ui/ContactCard.kt` | Extra contact card, device contact card, generic duplicate-group card. |
| `ui/Dialogs.kt` | Add / edit dialogs + confirm dialog. |
| `ui/Sheets.kt` | Action sheets, Stores sheet (storage filter + hide), import/export sheet. |
| `ui/ExtraContactsTab.kt`, `ui/DeviceContactsTab.kt` | The two tabs. |

---

## The two filter blocks on each tab (the core feature)

- **Extra Contacts tab:** a **Merge** block (`All Contacts` / `Duplicate Numbers` /
  `Duplicate Names` / `Pinned Only`) and a **Categories** block (`All Categories` +
  each user category). Search covers name, number, notes, category and email.
- **Device Contacts tab:** a **Storage** block and a **Merge** block.

1. **Storage block** (Device) — view one store at a time (All / Phone Storage / SIM /
   Gmail / WhatsApp / Telegram / Other), **and** a per-store **Hide** toggle in the
   Stores sheet. A hidden store disappears from the list entirely.
2. **Merge block** — All Device Contacts / Duplicate Numbers / Duplicate Names.

The two blocks compose: the merge filter only ever sees contacts that survived the
other block (and, on the device tab, the hidden stores). That is what makes "merge
only SIM" or "merge only WhatsApp" possible — by name or by number. Hidden stores
are excluded from merging too.

### Categories (stored internally as `tags`)
- The UI says **Category / Categories**; in code and SQLite the field is `tags`.
- Categories are user-created (Manage Categories dialog, or inline when
  adding/editing a contact), stored comma-separated in `extra_contacts.tags`, with
  the master list in the `tags` table so a category can exist before it is used.
- **Names cannot contain a comma** (it is the separator) — `Tags.clean()` strips it.
- Deleting a category removes it from the master list *and* from every contact.
- Import/export round-trips them as vCard `CATEGORIES`, CSV `Categories`, and a
  JSON `tags` array.

### Save vs Copy vs Move
- **Save** — single contact, from its action sheet. Adds to the other side; original stays.
- **Copy** — batch, from the selection bar. Originals stay.
- **Move** — batch. Adds to the other side and removes only the originals that were
  actually saved, reporting the real moved count.

---

## Privacy rules — do not break these

- **No INTERNET permission.** No Firebase / Play Core / GServices / analytics.
- Only `READ_CONTACTS`, `WRITE_CONTACTS`, `CALL_PHONE` are requested, and only the
  Device Contacts tab needs them. The Extra Contacts list works with zero permissions.
- Extra Contacts data lives only in app-private storage. Clearing app data or
  uninstalling removes it — export a backup (JSON) first.

---

## History

| Version | Date | Change |
| --- | --- | --- |
| 0.1.2 (3) | 2026-12-16 | Real startup crash found via the in-app crash report: registering the contacts ContentObserver without READ_CONTACTS throws SecurityException on launch. Observer now registers only after permission is granted (and is wrapped in runCatching). |
| 0.1.1 (2) | 2026-12-16 | Startup fix: optimised (R8, non-debuggable) release build signed with the debug key until a fixed release keystore is configured — the debug build ANR’d on launch on a low-end Android Go phone. In-app crash capture with a copyable report on next launch. Contacts observer registration deferred off the first frame. |
| 0.1.0 (1) | 2026-12-15 | Fresh start. Private offline contacts store (Extra + Device tabs, categories, duplicate merge with notes/categories/numbers/email preserved, vCard/CSV/JSON import-export, email + extra numbers + birthday, delete Undo, backup reminder, System/Dark/Light theme), unit tests + lint in CI, PolyForm Noncommercial license. |
