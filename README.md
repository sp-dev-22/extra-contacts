# Extra Contacts

A private, offline contact manager for Android, built with Kotlin and Jetpack Compose.

**Extra Contacts** keeps contacts you do not want in your main phonebook in a
separate on-device database. It can also manage real Phonebook storages (Phone,
SIM, Gmail and other accounts exposed by Android) without an INTERNET permission.

Package: `com.spdev22.extracontacts` · Version 0.2.3 (7) · minSdk 26 · targetSdk 35

## Three bottom tabs

| Tab | What it is | Permissions |
| --- | --- | --- |
| **Extra Contacts** | Private isolated SQLite list | Zero for the list itself |
| **Phonebook Contacts** | Real raw contacts from Phone/SIM/Gmail/WhatsApp/Telegram/other | Contacts |
| **Labs** | T-Space, Trash, LifeLimit, Advanced Storage, Settings | Notifications/alarm for reminders |

## Extra Contacts

- Add/edit/pin/search/call/WhatsApp/message/share; email, birthday, notes,
  extra numbers and shared categories
- Category Picker in add/edit: **Already have** searchable multi-select or
  **Create new** duplicate-safe create-and-select
- Birthday smart input: type `0512` and `/` appears automatically (`05/12`);
  `-`, `.` and an optional year are accepted when typed/pasted
- Compact fixed-size filters: All / Dup No. / Dup Name / Pinned,
  All Categories, Search, Name / Recent
- Duplicate merge preserves useful fields; removed copies go to Trash
- Batch Copy to…, Move to…, Save to T-Space, Delete to Trash
- Separate **Extra import/export** only (vCard/CSV/JSON)

## Phonebook Contacts

- Actual storages/accounts and counts from Android's contacts provider. SIM or
  Gmail shows unavailable if the provider does not expose it; accounts are not
  invented.
- Each row is one raw contact. Copy/Move/Delete/Merge touch only that storage
  copy, never the whole aggregated person.
- Add dialog storage selector defaults to Labs default save storage, with the
  same shared Category Picker and optional smart Birthday input as Extra.
- Existing Phonebook copies can be assigned categories from their action
  sheet. Categories are app-local by raw contact (not Android system groups),
  visible/searchable/filterable, and carry through Copy/Move/Merge/Trash/
  Restore and Phonebook import/export.
- Separate **Phonebook import/export**: export All or one storage/account;
  import to a chosen writable storage with skip-duplicates.
- WhatsApp/Telegram are source-only and cannot be destinations.

## Copy, Move, default storage

Destination chooser supports Extra/Phone/SIM/Gmail/other writable accounts
(e.g. Extra → SIM, Phone → SIM, SIM → Phone, Phone → Gmail). Destination
inserts are verified before success. Move deletes source only after verified
success. Duplicate primary numbers in destination are skipped and reported.

SIM usually keeps only name + one number; extra fields may not carry, and Move
keeps a Trash backup when fields would be lost. Gmail may sync to your Google
account through Android sync, even though this app has no INTERNET permission.
Quick Save uses the default save storage.

## Labs

### T-Space (Temporary Space)

Named staging spaces for contact copies, made for sorting/editing/merging
old contact files. Create multiple spaces (e.g. "Main", "Old files",
"To check"), rename or delete them, and switch between them with counts;
deleting a space asks first and deletes only its staged copies. Existing
staged contacts land in "Main" automatically.

**Save to T-Space** from an Extra/Phonebook action sheet or batch selection
(choose the destination space when more than one exists), or import a
vCard/CSV/JSON file directly into a chosen space. Staging never changes the
original contact or its LifeLimit, staged items are never auto-deleted, and
staging an exact duplicate copy again in the same space is skipped and
reported (the same contact may live in different spaces; contacts that only
share a name/number but differ in other fields are kept).

Tap a staged contact to **edit its copy** — name, numbers, emails,
categories, notes, birthday, organization, website, pinned and LifeLimit.
Editing changes only the staged copy, never the original. If an edit makes
it an exact duplicate of another item in the same space, both are kept and
you are told; duplicate merge can combine them.

In each space: search, select, remove, clear, copy/move selected items to
another space (exact duplicates already there are skipped and reported),
export selected/all as a vCard/CSV/JSON backup file, and Copy/Move out to a
chosen writable storage (Extra/Phone/SIM/Gmail/other; WhatsApp/Telegram
stay source-only). Copy keeps the staged item; Move removes it only after
the destination save is verified, and a number already in the destination
is skipped with the staged item kept. A duplicate preview (same number or
similar name) merges groups inside the space into one keeper with numbers,
emails, categories and notes combined. Categories and LifeLimit times are
preserved in staged snapshots and exports; a LifeLimit starts for the new
copy only on Move out, not on staging, import, editing or Copy.

Exporting an item to a backup file or copying it out to a storage marks it
**Saved**. Only then does **Delete original** unlock for that staged copy:
one tap (plus confirm) deletes the original Extra/Phonebook contact it came
from, straight to Trash so it stays recoverable. Before it is Saved the
button is disabled with "Save or copy out first"; imported/merged copies
show "No original". Editing a Saved copy locks Delete original again until
the edited data is exported or copied out. **Replace original** writes the
staged (edited) copy back over its original in one tap — the current
original is saved to Trash first, so the old data stays recoverable.
WhatsApp/Telegram originals are read-only here and are reported honestly
instead of being changed. Both actions also work on a selection, with
eligible counts and a partial-failure report.

### Trash

Manual/batch delete, merge removed copies and LifeLimit Delete go to Trash.
Filter All/Extra/Phonebook; restore, delete forever, empty, Keep 30 Days.
Phonebook restore uses its snapshot and original account if available,
otherwise Phone/local with an honest message.

**Auto-delete is fixed at 30 days only** — no 7/90/Never/custom setting.
System alerts at 3, 2 and 1 day before permanent deletion, grouped by due day,
with Restore / Delete Now / Keep 30 Days. Tapping opens Labs > Trash. If
notifications are off, Labs still shows countdown/auto-delete date.

### LifeLimit

Set at add/edit/action sheet/Labs, with presets and custom minutes/hours/days.
Due notification offers exactly Delete, Delay (1H), Skip (Not Delete). Delete
moves to Trash. Tap opens Labs > LifeLimit. Exact alarms when allowed,
otherwise reminders may be late; Labs shows status.

### Advanced Storage

Storage counts, default save storage, transfer-all Copy/Move with preview, and
merge across 2+ storages by number/name with preview and optional keeper.
Default keeper priority: Extra > Gmail > Phone > SIM > Other >
WhatsApp/Telegram. Removed copies go to Trash; keeper failure deletes nothing.

### Settings

Theme, birthday reminders, notification/exact-alarm status, backup guidance.

## Privacy, migration, limits

- No INTERNET, Firebase or analytics
- Contacts/call only for Phonebook; notification/alarm/boot only for reminders
- DB v1 → v2 → v3 → v4 → v5 → v6 is additive (Trash + LifeLimit, Phonebook
  categories, T-Space, named T-Spaces with existing items in "Main", then
  T-Space Saved/original-state columns); Extra data is not dropped
- T-Space export keeps categories and LifeLimit, but not the original
  source storage; only the first email is exported, as with other exports
- SIM/Gmail write behaviour depends on OEM/provider and may reject or transform
  fields
- Clearing data/uninstall removes Extra/Trash/LifeLimit/T-Space/Phonebook categories;
  export backup first

## Building

GitHub Actions runs unit tests, then builds debug + R8 release APKs. Since
v0.2.3 every APK is signed with one fixed stable key (keystore committed
AES-encrypted as `release.keystore.enc.b64`, decryption password in the
`KEYSTORE_ENC_PASSWORD` repository secret), so each APK installs as an update
over the previous one and app data survives. v0.2.3 itself needs one last
uninstall/reinstall over v0.2.2 or older (export backups first).

Local: JDK 17, Android SDK 35.

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle assembleDebug
```

## Tech

Kotlin 2.0.21, Compose Material 3, AGP 8.7.2, Gradle 8.9, SQLiteOpenHelper,
AlarmManager + BroadcastReceiver, hand-rolled icons, JUnit 4 tests.

## License

PolyForm Noncommercial License 1.0.0 — see [LICENSE](LICENSE).
