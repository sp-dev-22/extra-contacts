# Project notes — Extra Contacts (Android)

Everything a future session needs to keep working on this app. Read this first.

## Identity

| | |
| --- | --- |
| Repository | `sp-dev-22/extra-contacts` (public) |
| Package / applicationId | `com.spdev22.extracontacts` |
| App name | Extra Contacts |
| Version | **0.2.0** (versionCode **4**) |
| Database | DB_VERSION **2** |
| SDK | minSdk **26** · targetSdk **35** · compileSdk **35** |
| Owner | Somdatt Prajapat (`sp-dev-22`) |
| License | PolyForm Noncommercial 1.0.0 |

## Build, signing, release

- CI: `.github/workflows/build.yml`; unit tests and lint run before builds.
- Stack: Kotlin 2.0.21 · AGP 8.7.2 · Gradle 8.9 · Compose BOM 2024.10.01 · JDK 17.
- Release is R8-optimised/non-debuggable. If CI keystore secrets exist it uses
  that fixed keystore; otherwise it is debug-key signed for testing.
- **Set up one fixed release keystore before real-data reliance and never
  replace it.** Changing keys forces uninstall/reinstall and can lose app data.
- Never commit/print keystore or passwords.

## Product shape (v0.2.0)

Exactly three bottom NavigationBar tabs:

1. **Extra Contacts** — private isolated SQLite list.
2. **Phonebook Contacts** — actual raw contacts/accounts from Android provider.
3. **Labs** — Trash, LifeLimit, Advanced Storage, Settings.

Compact UI rule: short labels (Recent, Phone, Gmail, All Tags, Search), fixed
44dp filter blocks, label `weight(1f)` + one-line ellipsis, fixed badge/arrow,
28dp one-line pills. Selecting a long filter must not resize its block.

Import/export is separate: Extra tab only Extra; Phonebook tab only Phonebook
(export All or one storage; import destination + skip duplicates). No global
mixed import/export. Formats: vCard/CSV/JSON, including LifeLimit round-trip.

## Architecture

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Edge-to-edge activity, crash capture, notification open-tab/section extras. |
| `data/Storage.kt` | `StorageKind`, actual `ContactStorage` account key/label/count, source-only WhatsApp/Telegram, keeper priority. |
| `data/TrashLifeLimit.kt` | Snapshot JSON, Trash item, LifeLimit, duration/date math, fixed Trash retention. |
| `data/ExtraContact.kt` | Extra model, tags, birthday, transient `lifeLimitAt`. |
| `data/DeviceContact.kt` | One raw Phonebook contact; computed storage/source/all phones/emails. |
| `data/ContactDb.kt` | SQLite v2: Extra + tags + Trash + LifeLimit. Additive migration only. |
| `data/Prefs.kt` | Theme, hidden storages, backup time, birthday reminders, default storage key. |
| `util/DeviceContactsReader.kt` | Raw-contact read/write, actual storage discovery/counts, verified insert, raw-only delete, keeper field additions. |
| `util/ContactOperations.kt` | Shared Trash/restore/LifeLimit-delete operations for UI and receiver. |
| `util/Reminders.kt` | Channels, AlarmManager scheduling, LifeLimit/Trash notifications/actions, boot receiver. |
| `util/ContactIO.kt` | vCard/CSV/JSON including `X-LIFELIMIT`, CSV `LifeLimit At`, JSON `lifeLimitAt`. |
| `ui/AppViewModel.kt` | State, filters, transfer, advanced merge, import/export, Trash/LifeLimit actions. |
| `ui/AppRoot.kt` | Compact top bar, 3 bottom tabs, FAB by tab/default, selection bar, separate import/export, destination/LifeLimit dialogs. |
| `ui/LabsTab.kt` | Trash, LifeLimit, Advanced Storage, Settings. |
| `ui/StorageSheets.kt` | Storage selector/rows, unavailable placeholders, destination chooser/warnings. |
| `ui/Sheets.kt` | Action sheets, storages sheet, separate import/export sheet. |
| `ui/Dialogs.kt` | Extra/Phonebook add-edit, LifeLimit picker/dialog, tags, confirm. |
| `ui/Common.kt` | Fixed-size filter/search/pill/badge/avatar/empty state. |

## Storage model and safety rules

- Storages are actual accounts: Extra, Phone/local, SIM account(s), Gmail/Google
  account(s), Other, WhatsApp, Telegram.
- Do not invent SIM/Gmail accounts. If provider does not expose one, UI shows
  unavailable placeholder.
- WhatsApp/Telegram are source-only/read-only destinations.
- Phonebook identity is `rawContactId`, never aggregate `contactId`, for
  selection/delete/move/merge/LifeLimit.
- Destination insert must verify raw account/deleted flag/phone before success.
- Move deletes source only after verified destination success.
- Duplicate primary number already in destination is skipped/reported.
- SIM usually name + one number only; Move keeps Trash backup if fields lost.
- Gmail may sync via Google account despite no INTERNET permission.
- Default storage stores actual key; fallback Extra if unavailable/read-only.
- Keeper priority: Extra > Gmail > Phone > SIM > Other > WhatsApp/Telegram,
  unless user picks keeper storage. Keeper failure deletes nothing.
- Removed merge copies go to Trash. Partial failures are reported.

## Trash — fixed 30 days

- Manual/batch delete, merge removed copies, LifeLimit Delete → Trash.
- Snapshot stores kind/name/phones/emails/tags/notes/birthday/account/storage/
  raw IDs/organization/website/LifeLimit.
- Restore original account if available/writable, else Phone/local + message.
- **Retention fixed exactly 30 days. No 7/90/Never/custom picker.**
- Alerts 3/2/1 days before expiry, grouped by local auto-delete day.
- Alert actions: Restore, Delete Now, Keep 30 Days. Tap opens Labs > Trash.
- Expiry deletes only Trash snapshots, never active contacts.
- `autoDeleteAt` + `warningMask` are durable; reschedule on boot/restore/
  delete/keep and app mutations.
- Notifications off: Labs countdown/date still shown.

## LifeLimit

- Add/edit/action sheet/Labs; presets + custom minutes/hours/days.
- Due notification: Delete / Delay (1H) / Skip (Not Delete) exactly.
- Delete → Trash; Delay +1h; Skip cancels and keeps contact.
- Tap opens Labs > LifeLimit. Boot reschedule. Exact alarm if allowed, else
  inexact fallback; status shown in Labs.
- Receiver must work with app process dead and must not need UI/ViewModel.
- Keep v0.1.2 observer fix: register contacts observer only after
  READ_CONTACTS, wrapped in `runCatching`.

## Database migration

DB v1 → v2 creates `trash` and `life_limits` tables only. Never drop/recreate
Extra contacts. Future migrations remain in-place ALTER/CREATE.

## Privacy

- No INTERNET/Firebase/analytics.
- Contacts/call only for Phonebook.
- POST_NOTIFICATIONS / SCHEDULE_EXACT_ALARM / RECEIVE_BOOT_COMPLETED only for
  LifeLimit and Trash reminders.
- ReminderReceiver exported=false; BootReceiver exported=true only for boot /
  package replaced.

## Known limits

- SIM/Gmail provider behaviour varies by OEM; writes may be rejected,
  transformed or read-only.
- WhatsApp/Telegram sync adapters may recreate source contacts after move/delete.
- Exact alarms/notifications can be denied; reminders may be late or silent,
  but Labs countdown remains.
- Stable signing still required before real-data reliance.

## History

| Version | Date | Change |
| --- | --- | --- |
| 0.2.0 (4) | 2026-12-16 | Three bottom tabs (Extra/Phonebook/Labs), compact fixed filters, actual storage model, default storage, verified Copy/Move, advanced cross-storage merge/transfer-all, separate import/export, LifeLimit notifications, Trash with fixed 30-day auto-delete and 3/2/1-day alerts, DB v2 additive migration. |
| 0.1.2 (3) | 2026-12-16 | Observer-permission startup crash fix prepared locally. |
| 0.1.1 (2) | 2026-12-16 | R8 debug-key-signed release, crash capture, deferred observer. |
| 0.1.0 (1) | 2026-12-15 | Fresh start: private Extra + Phonebook contacts, tags, duplicate merge, import/export, theme, tests/lint, PolyForm license. |
