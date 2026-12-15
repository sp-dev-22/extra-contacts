# Extra Contacts

A private, offline contact store for Android, built with Kotlin and Jetpack Compose.

**Extra Contacts** keeps the contacts you don't want in your main phonebook — vendors, clients,
one-time numbers, work contacts — in a completely separate, isolated local database. They never
sync, never leave the device, and never show up in WhatsApp or any other app.

> Private, offline — kept out of your phonebook.

Package: `com.spdev22.extracontacts` · Version 0.1.2 (3) · minSdk 26 (Android 8) · targetSdk 35


## Features

### Two tabs

| Tab | What it is | Permissions |
| --- | --- | --- |
| **Extra Contacts** | Your private list, stored in an isolated on-device SQLite database | **Zero** |
| **Device Contacts** | Your real phone contacts (Phone, SIM, Gmail, WhatsApp, Telegram …) | `READ_CONTACTS` |

### Extra Contacts tab
- Add / edit / delete contacts, with **Undo** after a delete (Snackbar)
- **Email** and optional **birthday (DD/MM)** fields; birthdays get an
  offline in-app reminder on the day
- **Categories** — user-defined: create your own, attach several to a contact, and search or
  filter by them. (The old fixed Office/College/Client/Family/Other list is gone.)
  Categories can be renamed, and names are case-insensitive ("Family" =
  "family").
- Smart number handling — a bare 10-digit number gets `+91` added automatically; numbers that
  already carry a country code are left exactly as typed
- Search by name / number / notes / category / email, pin to top, call, WhatsApp, message, share,
  and **Save to Device Contacts** (single contact)
- **Sort** by Name or Recently added
- **Two filter blocks:** `Merge` (`All Extra`, `Dup Numbers`, `Dup Names`, `Pinned`) and
  `Categories` (`All Categories` + each of your categories)
- Duplicate views group the copies together and offer a one-tap **merge** (keeps the one you pick,
  and keeps the others' notes, categories, numbers and email)
- Batch select — **Select all**, **Copy**, **Move** and **Delete** (multi-contact)
- Import / export: vCard (`.vcf`), Spreadsheet (`.csv`), JSON backup (`.json`), with a
  "skip duplicates" option on import (number match only; categories included in all three formats)

### Device Contacts tab
- Grant-permission screen explaining why the permission is needed
  (`READ_CONTACTS`, `WRITE_CONTACTS`, `CALL_PHONE`)
- Call, WhatsApp, message, **Save to Extra Contacts** (single contact, email kept), open / edit in the
  system contacts, share, delete
- Batch select — **Select all**, **Copy**, **Move** and **Delete** (multi-contact)
- Merging duplicates asks for confirmation first
- The list refreshes itself when the phonebook changes outside the app

### Save vs Copy vs Move
- **Save** — from a single contact's action sheet. Adds it to the other side; the original stays.
- **Copy** — from the selection bar. Adds every selected contact to the other side; originals stay.
- **Move** — from the selection bar. Adds them to the other side and removes the originals.

The destination is implied by the tab (Extra tab → Device, and vice versa) and is spelled out in
the confirmation dialog.

### Two independent filter blocks on each tab
This is what the previous version was missing:

- **Extra Contacts tab:** a `Merge` block and a `Tags` block (plus search over names, numbers,
  notes and tags).
- **Device Contacts tab:** a `Storage` block and a `Merge` block.

1. **Storage block** (Device) — `All Stores`, `Phone Storage`, `SIM`, `Gmail / Google`, `WhatsApp`,
   `Telegram`, `Other`. Every store also has a **Hide** toggle: a hidden store disappears from the
   list entirely.
2. **Merge block** — `All Device Contacts`, `Duplicate Numbers`, `Duplicate Names`.

The two blocks compose: the merge filter only ever sees contacts that survived the storage filter
and the hidden stores, so duplicates can be merged *within a single store* — merge only SIM, or
only WhatsApp, by name or by number. Hidden stores are excluded from merging too.

**Import / Export** sits in the header, so both tabs have room for their two filter layers.

### Day / night
A toggle in the top bar cycles **System → Dark → Light** (or pick one in
Import & Export → Settings). The choice is remembered. There are no separate colour presets.

---

## Privacy by design

- No Firebase, no Google Play Core, no analytics
- **No INTERNET permission at all** — the app cannot go online
- Only `READ_CONTACTS`, `WRITE_CONTACTS` and `CALL_PHONE` are requested,
  and only for the Device Contacts tab
- Small APK (~9 MB)

---


## Large address books

The old build choked once the phone had a large contact list. Here the whole provider query runs on
a background thread, rows are streamed into a plain list with **no row cap**, and the UI uses a lazy
list — so hundreds or thousands of contacts load without crashing.

---

## Building

### With GitHub Actions (no setup needed)
Every push to `main` builds a **signed release** APK plus a debug APK:

1. Open the **Actions** tab of this repository
2. Pick the latest **Build APK** run
3. Download the **extra-contacts-release-apk** artifact

The release APK is optimised (R8) and non-debuggable. If the repository's
Actions secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD`) are set, it is signed with that fixed keystore; until then it
is signed with the debug key so it stays installable for testing. Install the
release APK (`app-release.apk`) — the debug build starts very slowly on
low-end phones.

Pushing a tag such as `v0.1.0` also attaches both APKs to a GitHub Release.

### Locally
Requirements: JDK 17 and the Android SDK (platform 35, build-tools 35).

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
gradle assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Without the keystore environment variables, `assembleRelease` produces an unsigned APK; set
`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` to sign it.

---

## Tech

- Kotlin 2.0.21, Jetpack Compose (Material 3), AGP 8.7.2, Gradle 8.9
- Plain `SQLiteOpenHelper` for the offline store (no annotation processing, no extra dependencies)
- Hand-rolled vector icons to keep the APK small
- Unit tests under `app/src/test/` (JUnit 4) — run in CI before the build, with Android Lint

## Notes

- Extra Contacts data lives only in the app's private storage. Clearing the app's data or
  uninstalling it removes those contacts — export a backup first.

## License

PolyForm Noncommercial License 1.0.0 — see [LICENSE](LICENSE). Personal, noncommercial use is permitted; commercial use is not.
