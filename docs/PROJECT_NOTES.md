# Project notes — Extra Contacts (Android)

Everything a future session needs to keep working on this app. Read this first.

## Identity

| | |
| --- | --- |
| Repository | `sp-dev-22/extra-contacts` (public) |
| Package / applicationId | `com.spdev22.extracontacts` |
| App name | Extra Contacts |
| Version | **0.2.3** (versionCode **7**) — T-Space edit + multiple spaces + Delete/Replace original implemented locally 2026-12-16, awaiting CI/phone test |
| Database | DB_VERSION **6** |
| SDK | minSdk **26** · targetSdk **35** · compileSdk **35** |
| Owner | Somdatt Prajapat (`sp-dev-22`) |
| License | PolyForm Noncommercial 1.0.0 |

## Build, signing, release

- CI: `.github/workflows/build.yml`; unit tests and lint run before builds.
- Stack: Kotlin 2.0.21 · AGP 8.7.2 · Gradle 8.9 · Compose BOM 2024.10.01 · JDK 17.
- Release is R8-optimised/non-debuggable.
- **Stable signing since v0.2.3 (user-approved 2026-12-16):** one fixed
  keystore, committed AES-encrypted/base64 as `release.keystore.enc.b64`,
  decryption password in the `KEYSTORE_ENC_PASSWORD` GitHub secret, local
  backup at `~/workspace/extra-contacts-signing/`. Every APK installs over
  the previous one. **Never replace this key.** v0.2.3 needed one last
  uninstall/reinstall over v0.2.2 (ephemeral CI debug keys before that).
- Never commit/print plain keystore or passwords.

## Product shape (v0.2.3)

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

v0.2.3 (user phone-test feedback: staged copies could not be edited, so
T-Space felt not useful; multiple T-Spaces requested): **multiple named
T-Spaces** (create/rename/delete/switch with counts; names trimmed and
case-insensitively unique; deleting a non-empty space confirms and deletes
only its staged copies; at least one space always kept; existing items land
in "Main") and **in-T-Space editing** (tap/Edit opens name, primary + extra
numbers, emails, shared Category Picker, notes, smart Birthday,
organization, website, pinned, LifeLimit; validation keeps typed data;
only the staged copy changes, never the original; fingerprint recomputed;
an edit creating an exact duplicate in the same space keeps both and warns).
All T-Space operations are scoped to the selected space (list/search/
selection/remove/clear/import/export/duplicate merge/Copy-Move out);
Save to T-Space (single + batch) and file import choose the destination
space when more than one exists; exact-duplicate staging is per-space;
selected items can be copied/moved between spaces with exact-duplicate
skips reported. Selected space persists in Prefs. Also in v0.2.3 (user
request 2026-12-16): **Delete original** and **Replace original** from
T-Space. Exporting an item to a backup file or copying it out to a storage
marks it secured ("Saved" pill); only then does Delete original unlock —
one tap + confirm sends the original (Extra row / Phonebook raw contact)
to Trash, never permanent delete. Before that the button is disabled with
"Save or copy out first"; imported/merged copies show "No original";
editing a secured copy resets secured (edited data not saved out yet) and
locks it again. Replace original writes the staged (edited) fields back
over the original in place (Extra row update; Phonebook raw-contact data
rows replaced + verified, app-local categories and LifeLimit synced),
after snapshotting the current original to Trash. WhatsApp/Telegram
originals are refused honestly as read-only. Both actions work single and
on a selection (eligible counts, partial-failure report). Item state
(secured_at, original deleted/replaced) persists in DB v6.

## Architecture

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Edge-to-edge activity, crash capture, notification open-tab/section extras. |
| `data/Storage.kt` | `StorageKind`, actual `ContactStorage` account key/label/count, source-only WhatsApp/Telegram, keeper priority. |
| `data/TrashLifeLimit.kt` | Snapshot JSON, Trash item, LifeLimit, duration/date math, fixed Trash retention. |
| `data/TSpace.kt` | T-Space space + item (secured_at + original deleted/replaced state) + pure logic: space-name validation, content fingerprint/per-space exact-duplicate staging, duplicate groups, keeper choice, field-union merge, edited-snapshot builder, between-space transfer partition, Delete/Replace-original gating, search. |
| `data/ExtraContact.kt` | Extra model, tags, birthday, transient `lifeLimitAt`. |
| `data/DeviceContact.kt` | One raw Phonebook contact; computed storage/source/all phones/emails; app-local categories populated by ViewModel. |
| `data/ContactDb.kt` | SQLite v6: Extra + shared categories + Phonebook categories + Trash + LifeLimit + named T-Spaces/items with secured/original state. Additive migration only. |
| `data/Prefs.kt` | Theme, hidden storages, backup time, birthday reminders, default storage key, selected T-Space id. |
| `util/DeviceContactsReader.kt` | Raw-contact read/write, actual storage discovery/counts, verified insert, raw-only delete, keeper field additions, in-place raw field replace with verification (Replace original). |
| `util/ContactOperations.kt` | Shared Trash/restore/LifeLimit-delete operations for UI and receiver. |
| `util/Reminders.kt` | Channels, AlarmManager scheduling, LifeLimit/Trash notifications/actions, boot receiver. |
| `util/ContactIO.kt` | vCard/CSV/JSON including `X-LIFELIMIT`, CSV `LifeLimit At`, JSON `lifeLimitAt`. |
| `ui/AppViewModel.kt` | State, filters, transfer, advanced merge, named T-Spaces (select/create/rename/delete, scoped staging/edit/between-space transfer/merge/import/export, secured marking, Delete/Replace original single + batch), Trash/LifeLimit actions. |
| `ui/AppRoot.kt` | Compact top bar, 3 bottom tabs, FAB by tab/default, selection bar, separate import/export, destination/LifeLimit dialogs. |
| `ui/LabsTab.kt` | Labs sections shell, Trash, LifeLimit, Advanced Storage, Settings. |
| `ui/TSpaceSection.kt` | Labs named T-Spaces switcher/manage, scoped list/search/selection, tap-to-edit, Saved/original-state pills, Delete/Replace original buttons with gating reasons + single/batch confirms, between-space copy/move, import/export sheet with destination space, Copy/Move-out confirm, duplicate preview/merge UI, space chooser sheet. |
| `ui/StorageSheets.kt` | Storage selector/rows, unavailable placeholders, destination chooser/warnings. |
| `ui/Sheets.kt` | Action sheets, storages sheet, separate import/export sheet. |
| `ui/Dialogs.kt` | Extra/Phonebook add, Category Picker/assignment, smart Birthday field, LifeLimit picker/dialog, category manager, staged-copy editor, T-Space name dialog, confirm. |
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

## T-Space — named spaces, staging, editing, no auto-delete

- Multiple named spaces (`t_spaces` + `t_space.space_id`). Create/rename/
  delete/switch with counts; names trimmed, max 40 chars, case-insensitively
  unique. Delete confirms with staged-copy count and deletes only those
  copies; the last space cannot be deleted. Selected space persists.
- Save to T-Space (action sheet + batch selection, destination-space chooser
  when >1 space) and direct file import (destination space in the sheet)
  stage full snapshots; originals and their LifeLimits are untouched.
- Exact content fingerprint dedupe is **per-space**: same contact may live
  in different spaces. Same name/number with different fields is kept.
  Import with Skip duplicates off stages everything for duplicate merging.
- Tap/Edit edits the staged copy only (name/phones/emails/categories/notes/
  birthday/organization/website/pinned/LifeLimit). Fingerprint recomputed;
  exact-duplicate result keeps both + warns, never silently deletes.
- Copy/move selected items between spaces; exact duplicates already in the
  destination are skipped/reported (Move keeps them in the source space).
- **No auto-delete, no expiry.** Remove/clear/delete-space only by user
  action with confirm where copies are lost.
- Copy out keeps the item; Move out removes it only after verified insert.
  Destination duplicate primary number = skipped, item kept. SIM field-loss
  Move writes a Trash backup before removing the item.
- LifeLimit stays in the snapshot/export; editing it does not activate it.
  It activates for the destination copy on Move out only.
- Category rename/delete also rewrites staged snapshots in every space;
  staged-only categories appear in the shared category list.
- Merged keeper snapshot clears original row ids (it is a staged copy);
  edited copies keep source provenance. Staging/editing alone never writes
  back to originals — only the explicit Delete/Replace original actions do.
- **Secured gating:** export-to-file (exactly the exported items) and
  Copy out mark `secured_at`; Move out removes the item instead (a
  copied-but-kept Move also marks secured). Editing or merging resets
  secured. Between-space Copy inherits secured/state; Move keeps the row.
- **Delete original:** enabled only when secured + known original + not
  already deleted; disabled with reason otherwise ("Save or copy out
  first" / "No original" / "Original deleted"). One tap + confirm; the
  original goes to Trash (Extra via moveExtraToTrash, Phonebook raw-only
  via movePhonebookToTrash with categories preserved). Success/gone marks
  the item original-deleted. WhatsApp/Telegram originals are refused as
  read-only with a clear message, never claimed deleted.
- **Replace original:** known live original, no secured requirement (old
  original is snapshotted to Trash first, reason "Before T-Space
  replace"). Extra: row updated in place, LifeLimit synced to the staged
  value. Phonebook: raw data rows (name/nickname/phones/emails/note/
  organization/website/birthday event only) deleted + re-inserted in one
  batch and verified by reload; SIM keeps name + first number;
  WhatsApp/Telegram refused read-only. Categories + LifeLimit synced.
  Failure reports honestly and the old copy stays in Trash.
- Both actions: single card buttons and selection batch with eligible
  counts, skipped counts in confirm, partial-failure report.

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
`t_space(id, kind, name, phone, payload, fingerprint, staged_at)`; v4 → v5
creates `t_spaces(id, name COLLATE NOCASE, created_at)` with a unique
case-insensitive name index, adds `t_space.space_id INTEGER NOT NULL
DEFAULT 1` (checked via PRAGMA, so re-runs are safe), a
`(space_id, fingerprint)` index, and guarantees the default "Main" space
(id 1) exists — existing staged items land there. v5 → v6 adds
`t_space.secured_at INTEGER NOT NULL DEFAULT 0` and
`t_space.original_state TEXT NOT NULL DEFAULT ''` (PRAGMA-checked ALTERs);
existing staged items start unsecured with untouched originals, the safe
default for Delete-original gating. Never drop/recreate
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
- Stable signing configured since v0.2.3; keep the local signing backup safe — losing the key/secret means future APKs cannot install over existing installs.
- Phonebook categories are app-local, not Android system groups; other apps
  will not see them. External rawContactId changes can orphan assignments.
- T-Space export does not carry the original source storage, and only the
  first email exports (same as Extra/Phonebook export). Staging the exact
  same content from two storages into the same space keeps one staged copy
  by design (another space can hold it). Editing a staged copy does not by
  itself update the original; Copy/Move out or Replace original is how
  edited data reaches a storage, and a Copy/Move destination number that
  already exists is skipped, not overwritten. Replace original on a
  Phonebook contact replaces only the managed data rows (name/phones/
  emails/note/organization/website/birthday); photos, groups and other
  provider rows are untouched, and SIM/Gmail providers may still transform
  fields — verification failure is reported with the old copy in Trash.

## Future list

User's numbered list, 2026-12-16. Build in small batches, not all at once:
Batch 1 = items 1 + 2 (**published in v0.2.1, phone test passed
2026-12-16**); Batch 2 = item 3 alone (**published in v0.2.2; phone-test
feedback led to v0.2.3 T-Space editing + multiple spaces, implemented
locally awaiting CI/phone test**); Batch 3 = item 4 alone (parked); item 5 is
parked after item 4 and is list-only until the user says to start it.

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
3. **T-Space (Temporary Space)** in Labs (Batch 2 published in v0.2.2; v0.2.3 editing + multiple spaces local): while editing an Extra or Phonebook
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
5. **Contact Time Machine** (parked after Auto Backup, not built; user approved
   parking Muse's suggestion on 2026-12-16): local, offline operation history
   and undo for risky contact work. Before import, merge, move or bulk delete,
   create an automatic restore point; show a timeline of operations with
   before/after differences; allow undoing one contact or a whole batch and
   recovering lost numbers, notes, categories or birthdays. Snapshots stay on
   the phone, show their storage size, and can be deleted manually. If a
   Phonebook contact changed outside the app, warn about the conflict before
   restore instead of overwriting newer data. This is separate from Trash
   (deleted contacts only) and Auto Backup (whole-list copies).

## History

| Version | Date | Change |
| --- | --- | --- |
| 0.2.3 (7) | 2026-12-16 | T-Space improvement local: multiple named T-Spaces (create/rename/delete/switch with counts, destination chooser on Save/import, per-space dedupe, copy/move between spaces), in-T-Space editing of staged copies (all fields + Category Picker + smart Birthday + LifeLimit, original untouched, exact-duplicate edit warns and keeps both), and Delete/Replace original (export/Copy-out marks Saved and unlocks Delete original to Trash; Replace original overwrites in place after Trash snapshot of old original; single + batch; WhatsApp/Telegram originals read-only), DB v5 + v6 additive migrations (existing items in "Main", unsecured). Awaiting CI/phone test. |
| 0.2.2 (6) | 2026-12-16 | Batch 2 pre-release published: Labs T-Space staging (Save to T-Space from action sheets/batch, direct vCard/CSV/JSON import, search/selection/remove/clear, export selected/all, duplicate preview + merge inside T-Space, verified Copy/Move out with duplicate-skip and SIM Trash backup, no auto-delete), DB v4 additive migration. Commit f775f96; CI and tag workflow passed; app-release.apk 1.31 MB, app-debug.apk 9.64 MB. Awaiting phone test. |
| 0.2.1 (5) | 2026-12-16 | Batch 1 pre-release published: shared Category Picker (Already have/Create new) for Extra + Phonebook, app-local Phonebook categories by rawContactId with search/filter/action-sheet assignment and Copy/Move/Merge/Trash/Restore/import/export carry, smart Birthday auto-slash input with inline errors, DB v3 additive migration. Commit d7f0d22; CI #50 passed (36 tests, lint, APKs), tag workflow #51 passed; app-release.apk 1.28 MB, app-debug.apk 9.56 MB. Awaiting phone test. |
| 0.2.0 (4) | 2026-12-16 | Three bottom tabs (Extra/Phonebook/Labs), compact fixed filters, actual storage model, default storage, verified Copy/Move, advanced cross-storage merge/transfer-all, separate import/export, LifeLimit notifications, Trash with fixed 30-day auto-delete and 3/2/1-day alerts, DB v2 additive migration. |
| 0.1.2 (3) | 2026-12-16 | Observer-permission startup crash fix prepared locally. |
| 0.1.1 (2) | 2026-12-16 | R8 debug-key-signed release, crash capture, deferred observer. |
| 0.1.0 (1) | 2026-12-15 | Fresh start: private Extra + Phonebook contacts, tags, duplicate merge, import/export, theme, tests/lint, PolyForm license. |
