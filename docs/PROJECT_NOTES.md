# Project notes — Extra Contacts (Android)

Everything a future session needs to keep working on this app. Read this first.

## Identity

| | |
| --- | --- |
| Repository | `sp-dev-22/extra-contacts` (public) |
| Package / applicationId | `com.spdev22.extracontacts` |
| App name | Extra Contacts |
| Version | **0.2.2** (versionCode **6**) — Batch 2 implemented locally 2026-12-16, awaiting CI/phone test |
| Database | DB_VERSION **4** |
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

## Product shape (v0.2.2)

Exactly three bottom NavigationBar tabs:

1. **Extra Contacts** — private isolated SQLite list.
2. **Phonebook Contacts** — actual raw contacts/accounts from Android provider.
3. **Labs** — T-Space, Trash, LifeLimit, Advanced Storage, Settings.

Compact UI rule: short labels (Recent, Phone, Gmail, All Categories, Search), fixed
44dp filter blocks, label `weight(1f)` + one-line ellipsis, fixed badge/arrow,
28dp one-line pills. Selecting a long filter must not resize its block.

Import/export is separate: Extra tab only Extra; Phonebook tab only Phonebook
(export All or one storage; import destination + skip duplicates). No global
mixed import/export. Formats: vCard/CSV/JSON, including LifeLimit round-trip.

Batch 1 (v0.2.1): one shared category list for Extra + Phonebook. Add/edit
flows use a Category Picker with **Already have** searchable multi-select and
**Create new** duplicate-safe create-and-select. Extra categories stay in the
existing tags column; Phonebook categories are app-local by rawContactId (not
Android system groups), visible/searchable/filterable, assignable from the
Phonebook action sheet, and carried through Copy/Move/Merge/Trash/Restore and
Phonebook import/export. Birthday input auto-formats digits (`0512` → `05/12`),
accepts `/`/`-`/`.` and optional year, stores only `MM-dd`, and shows inline
errors without losing dialog data.

Batch 2 (v0.2.2): Labs **T-Space (Temporary Space)** staging area. Save to
T-Space from Extra/Phonebook action sheets and batch selection, or import a
vCard/CSV/JSON file directly into T-Space. Staging is copy semantics: the
original contact and its LifeLimit are never changed, staged items are
never auto-deleted, and an exact content duplicate already staged is
skipped/reported (same name/number with any different kept field is kept).
T-Space has search, selection, remove/clear-all with confirm, export
selected/all (vCard/CSV/JSON), duplicate preview by number/similar name
with per-group and merge-all into one staged keeper (union of
phones/emails/categories/notes, earliest LifeLimit), and Copy/Move out to a
writable storage reusing the verified-insert path: Copy keeps the staged
item, Move removes it only after verified destination success, duplicate
primary numbers in the destination are skipped with the item kept,
WhatsApp/Telegram are never destinations, SIM field-loss Move keeps a Trash
backup, categories are assigned to the new raw id, and a future LifeLimit
starts for the new copy on Move out only (not staging/import/Copy).

## Architecture

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Edge-to-edge activity, crash capture, notification open-tab/section extras. |
| `data/Storage.kt` | `StorageKind`, actual `ContactStorage` account key/label/count, source-only WhatsApp/Telegram, keeper priority. |
| `data/TrashLifeLimit.kt` | Snapshot JSON, Trash item, LifeLimit, duration/date math, fixed Trash retention. |
| `data/TSpace.kt` | T-Space item + pure logic: content fingerprint/exact-duplicate staging, duplicate groups, keeper choice, field-union merge, search. |
| `data/ExtraContact.kt` | Extra model, tags, birthday, transient `lifeLimitAt`. |
| `data/DeviceContact.kt` | One raw Phonebook contact; computed storage/source/all phones/emails; app-local categories populated by ViewModel. |
| `data/ContactDb.kt` | SQLite v4: Extra + shared categories + Phonebook categories + Trash + LifeLimit + T-Space. Additive migration only. |
| `data/Prefs.kt` | Theme, hidden storages, backup time, birthday reminders, default storage key. |
| `util/DeviceContactsReader.kt` | Raw-contact read/write, actual storage discovery/counts, verified insert, raw-only delete, keeper field additions. |
| `util/ContactOperations.kt` | Shared Trash/restore/LifeLimit-delete operations for UI and receiver. |
| `util/Reminders.kt` | Channels, AlarmManager scheduling, LifeLimit/Trash notifications/actions, boot receiver. |
| `util/ContactIO.kt` | vCard/CSV/JSON including `X-LIFELIMIT`, CSV `LifeLimit At`, JSON `lifeLimitAt`. |
| `ui/AppViewModel.kt` | State, filters, transfer, advanced merge, T-Space staging/transfer/merge/import/export, Trash/LifeLimit actions. |
| `ui/AppRoot.kt` | Compact top bar, 3 bottom tabs, FAB by tab/default, selection bar, separate import/export, destination/LifeLimit dialogs. |
| `ui/LabsTab.kt` | Labs sections shell, Trash, LifeLimit, Advanced Storage, Settings. |
| `ui/TSpaceSection.kt` | Labs T-Space list/search/selection, import/export sheet, Copy/Move-out confirm, duplicate preview/merge UI. |
| `ui/StorageSheets.kt` | Storage selector/rows, unavailable placeholders, destination chooser/warnings. |
| `ui/Sheets.kt` | Action sheets, storages sheet, separate import/export sheet. |
| `ui/Dialogs.kt` | Extra/Phonebook add, Category Picker/assignment, smart Birthday field, LifeLimit picker/dialog, category manager, confirm. |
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

## T-Space — staging, no auto-delete

- Save to T-Space (action sheet + batch selection) and direct file import
  stage full snapshots; originals and their LifeLimits are untouched.
- Exact content fingerprint dedupe on staging (ids/source/number format
  ignored); same name/number with different fields is always kept. Import
  with Skip duplicates off stages everything for duplicate merging.
- **No auto-delete, no expiry.** Remove/clear only by user action.
- Copy out keeps the item; Move out removes it only after verified insert.
  Destination duplicate primary number = skipped, item kept. SIM field-loss
  Move writes a Trash backup before removing the item.
- LifeLimit stays in the snapshot/export; it activates for the destination
  copy on Move out only.
- Category rename/delete also rewrites staged snapshots; staged-only
  categories appear in the shared category list.
- Merged keeper snapshot clears original row ids (it is a staged copy).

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

DB v1 → v2 creates `trash` and `life_limits`; v2 → v3 creates
`phonebook_categories(raw_contact_id, category)`; v3 → v4 creates
`t_space(id, kind, name, phone, payload, fingerprint, staged_at)` plus a
fingerprint index only. Never drop/recreate
Extra contacts. Future migrations remain in-place ALTER/CREATE. Category
rename/delete updates shared list + Extra tags + Phonebook assignments.
Phonebook category carry: snapshot tags hold categories; Copy/Move/import/
restore assign to the verified new raw id; Move/Trash removes the old raw
assignment only after source deletion succeeds; merge unions categories onto
the keeper. If Android/OEM/sync changes a rawContactId outside the app, the
old assignment can become orphaned and may need reassigning.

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
- Phonebook categories are app-local, not Android system groups; other apps
  will not see them. External rawContactId changes can orphan assignments.
- T-Space export does not carry the original source storage, and only the
  first email exports (same as Extra/Phonebook export). Staging the exact
  same content from two storages keeps one staged copy by design.

## Future list

User's numbered list, 2026-12-16. Build in small batches, not all at once:
Batch 1 = items 1 + 2 (**published in v0.2.1, phone test passed
2026-12-16**); Batch 2 = item 3 alone (**implemented locally in v0.2.2,
awaiting CI/phone test**); Batch 3 = item 4 alone (parked).

1. **Category Picker** (Batch 1 published in v0.2.1): clear **Create new** and **Already have** choices when
   assigning categories/tags in **both Extra and Phonebook** contacts (scope
   confirmed by user). Existing Extra add/edit already shows selectable tag
   chips plus a new-tag field, but the two paths should be explicit and easy
   to find; Phonebook add currently has no category/tag picker. Shared
   category list, searchable multi-select for existing categories,
   duplicate-safe create-new that auto-selects, Extra stored in existing tags,
   Phonebook assignments stored app-locally by rawContactId first so Phone/SIM/
   Gmail all behave the same; Android system-group sync is a separate later
   decision because group support varies by account/OEM.
2. **Birthday/DOB bug fix + auto `/` smart system** (Batch 1 published in v0.2.1) (phone test, 2026-12-16):
   numeric keyboard does not show `/`, and `-` / `.` entry can block saving.
   Auto-format four typed digits as `DD/MM`, accept `/`, `-`, `.` and optional
   year when pasted/typed, normalize to stored `MM-dd`, and add parser tests.
3. **T-Space (Temporary Space)** in Labs (Batch 2 implemented locally in v0.2.2): while editing an Extra or Phonebook
   contact, offer **Save to T-Space** (like delete goes to Trash). T-Space is a
   separate staging area where contacts can be collected, then copied/moved to
   a chosen storage or saved to the phone as a backup file. User felt its need
   while merging 8 old contact files with 600+ contacts including duplicates.
   Design before building: add single/batch/imported contacts, duplicate
   preview/merge inside T-Space, copy/move out with verification, export
   vCard/CSV/JSON, clear/remove, and no surprise auto-delete.
4. **Auto Backup** like SP Launcher (parked, not built): Daily, Weekly and Monthly schedules, each
   independently on/off; user may enable one or several, and choose the same
   or a different file format for each schedule. Design before building:
   backup scope (Extra/Phonebook/both), folder choice, retention count,
   missed-run catch-up, failure alert, and restore path.

## History

| Version | Date | Change |
| --- | --- | --- |
| 0.2.2 (6) | 2026-12-16 | Batch 2 local: Labs T-Space staging (Save to T-Space from action sheets/batch, direct vCard/CSV/JSON import, search/selection/remove/clear, export selected/all, duplicate preview + merge inside T-Space, verified Copy/Move out with duplicate-skip and SIM Trash backup, no auto-delete), DB v4 additive migration. Awaiting CI/phone test. |
| 0.2.1 (5) | 2026-12-16 | Batch 1 pre-release published: shared Category Picker (Already have/Create new) for Extra + Phonebook, app-local Phonebook categories by rawContactId with search/filter/action-sheet assignment and Copy/Move/Merge/Trash/Restore/import/export carry, smart Birthday auto-slash input with inline errors, DB v3 additive migration. Commit d7f0d22; CI #50 passed (36 tests, lint, APKs), tag workflow #51 passed; app-release.apk 1.28 MB, app-debug.apk 9.56 MB. Awaiting phone test. |
| 0.2.0 (4) | 2026-12-16 | Three bottom tabs (Extra/Phonebook/Labs), compact fixed filters, actual storage model, default storage, verified Copy/Move, advanced cross-storage merge/transfer-all, separate import/export, LifeLimit notifications, Trash with fixed 30-day auto-delete and 3/2/1-day alerts, DB v2 additive migration. |
| 0.1.2 (3) | 2026-12-16 | Observer-permission startup crash fix prepared locally. |
| 0.1.1 (2) | 2026-12-16 | R8 debug-key-signed release, crash capture, deferred observer. |
| 0.1.0 (1) | 2026-12-15 | Fresh start: private Extra + Phonebook contacts, tags, duplicate merge, import/export, theme, tests/lint, PolyForm license. |
