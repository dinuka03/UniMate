# UniMate

Your Smart University Companion

UniMate is a native, offline-first Android app for university timetables, lecture reminders, and attendance. UniMate includes timetable import and review, semester scheduling, a local Calendar with Sri Lankan holiday catalogs, appearance preferences, and lecture confirmation previews.

## Set up the project

1. Use JDK 17 or 21 and set `JAVA_HOME` to its installation directory. Android Studio users can select the JDK in the IDE's Gradle settings.
2. Install Android SDK Platform 35, Build Tools 35.0.0, and Platform Tools with Android Studio's SDK Manager or `sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"`. Accept the applicable licenses.
3. Open the repository root in Android Studio, or point `ANDROID_HOME` at your SDK. Android Studio can set the SDK path in the ignored `local.properties`.
4. Sync Gradle or run the wrapper from the repository root. The first build needs network access to fetch the wrapper distribution and dependencies. The installed app runs offline.

The app ID and namespace are `com.unimate.app`. The minimum SDK is 26 (Android 8.0), and the compile and target SDKs are 35 (Android 15). The wrapper pins Gradle 8.10.2, and [the version catalog](gradle/libs.versions.toml) pins the build plugins and libraries.

## Build and verify on Windows

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
.\gradlew.bat assembleRelease
.\gradlew.bat assembleDebugAndroidTest
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Unit test results are in `app/build/reports/tests/testDebugUnitTest/index.html`, and the lint report is at `app/build/reports/lint-results-debug.html`.

With an API 26+ emulator running or a USB debugging device connected, open the app on a fresh installation. Complete onboarding to open the import form, then use Back to return Home. Try each tab, open the lecture confirmation preview in More, and switch appearance from Settings. Relaunch to verify that the onboarding and appearance choices persist.

```powershell
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.unimate.app/.MainActivity
.\gradlew.bat connectedDebugAndroidTest
```

The Compose UI tests cover onboarding, the tab stack, compact six-tab navigation, Calendar empty states, theme selection, and lecture preview branching. Database instrumentation tests cover migration, event persistence, and holiday import outcomes. Android Studio also provides debug-only Compose previews for compact and large layouts, dark mode, and labeled sample charts.

## Phase 02 scope

- The file picker accepts selectable-text PDFs and offers manual transcription for scanned PDFs, JPG, and PNG. Review lets you correct extracted sessions before the app activates them.
- Lecture workflow previews exercise availability, intention, actual attendance, reasons, pending, and remind-later choices. Preview choices are temporary. Notification scheduling and attendance persistence are planned for later phases.
- The app supports system, light, and dark appearance. Settings identifies the Sinhala language option and scheduled features as planned. Android system backup and device transfer are excluded while the app-managed local backup feature is planned.
- Original design references live in [references/](references/). The application uses native Compose layouts and dedicated vector branding assets. Sample lecture and attendance values appear in the debug preview source set.

## Calendar and holidays

The Calendar, Events, and Holidays views share one monthly calendar. Pick a month and year from the month header, jump to today, or select a day to see its agenda. The calendar also lists upcoming occurrences for the next 90 days. The Events and Holidays views support search and category filters. Layout and navigation follow the [approved V2 reference](references/UniMate_UI_Reference_V2.png).

Supported categories are Public Holiday, Poya Day, University Holiday, Special Day, Lecture, Online Lecture, Lab, Tutorial, Examination, Quiz, Assignment, Project Deadline, Semester Start, Semester End, Personal Event, and Other. Events can span multiple dates. All-day end dates are inclusive. Timed events store local dates and wall-clock times, and a timed event that ends at midnight does not occupy the next day.

Personal events can repeat daily, weekly, monthly, or yearly, with an inclusive last allowed occurrence start date. Monthly and yearly recurrence uses the original day when available and the final day of a shorter month otherwise. Edits and confirmed deletion apply to the **entire series**. Events, semester associations, statuses, lecture exceptions, and optional reminder offsets are saved in Room. Imported holiday rows are managed by updating their source catalog. Manual events remain independently editable.

### Bundled government dates

- **2026** has 26 entries, including two observances on May 1. The bundled annual schedule applies the amendment that moved the post-Vesak holiday from May 2 to May 31. [Gazette 2438/22](https://documents.gov.lk/api/content-file-proxy?file=%2Fextra-gazette-content%2F2438-22_E_1784567037.pdf) · [Gazette 2485/14 archived government PDF](https://web.archive.org/web/20260504131614if_/https://documents.gov.lk/view/egz/2026/4/2485-14_E.pdf)
- **2027** has 25 entries from the published annual schedule. [Gazette 2493/05](https://documents.gov.lk/api/content-file-proxy?file=%2Fextra-gazette-content%2F2493-05_E_1784568247.pdf)

The annual schedules were checked on **5 December 2026**. Short-notice closures, campus-specific dates, and later amendments can be added locally. Calendar shows when the displayed year has no holiday catalog. Adding or importing a holiday records calendar information. Users may explicitly specify a no-lecture day or describe an online or replacement lecture exception.

### Import a new year or update a catalog

1. Check the applicable government Gazette or university publication, including subsequent amendments.
2. Create a UTF-8 tab-separated file. Put the format marker, stable catalog ID, year, source name, HTTPS source URL, and source verification date in the first row.
3. Add each entry as a stable entry ID, ISO start date, ISO end date, category key, title, and optional description. An empty end-date field means a one-day event. Each file applies to one year. Supported keys are `PUBLIC_HOLIDAY`, `POYA_DAY`, `UNIVERSITY_HOLIDAY`, and `SPECIAL_DAY`.
4. Choose **Calendar → Holidays → Import holidays**, select the local file, check its source and entry count, and confirm. The app parses the file locally and stores its provenance.

The example uses tabs as field separators.

```text
unimate-holidays-v1	campus-example	2028	University notice	https://example.org/notice	2027-12-05
closure-1	2028-02-14	2028-02-15	UNIVERSITY_HOLIDAY	Example campus closure
```

Use the same catalog ID and year for a revision, and keep entry IDs stable. A confirmed revision replaces that catalog’s entries atomically, including removing entries omitted from the new file. Identical imports are idempotent and older verification dates are rejected. Use `lk-public` to update a bundled annual Sri Lankan catalog. Files with invalid metadata, dates, categories, or duplicate rows are rejected before persistence.

Phase 03 uses Room schema **3**. The additive v2 to v3 migration preserves semester IDs, Calendar events, and holiday catalogs. It adds semester metadata, module IDs, versioned session rules and selections, dated occurrences, and occurrence overrides. The existing v1 to v2 migration remains in the upgrade path. DataStore preferences retain their existing format.

## Import and manage a timetable

Open Timetable or Semester management. Choose a new semester or an existing semester to revise, then open a file or enter sessions manually. Review the academic dates and time zone. Edit the sessions by day or subject, select the modules and module-specific groups you attend, and resolve the overlap warnings that apply to your selections. For every-other-week sessions, select an actual meeting date on the session weekday. Where two labs alternate in one slot, choose the meeting date for each lab. Choose Once and a specific date for an extra class.

Activate after confirming the draft. For a revision, compare additions, removals, and modifications, then choose an effective date. Revisions regenerate occurrences from that date and keep earlier occurrences and version records. Open version history to review and restore a prior version for future dates. Settings also provides semester switching, archiving, and restoration. The active semester supplies Home, Timetable, and Calendar from the same occurrence records. A confirmed no-lecture holiday can suppress a scheduled meeting. An explicit occurrence override can keep a lecture or replacement on that date.

### Supported PDF files

UniMate uses an in-project Kotlin reader and the platform ZIP inflater. It imports classic selectable-text PDFs with positioned text, horizontal or vertical ruled tables, and solid color legends when the legend matches a cell. It uses PDF paths to infer merged cells and weekday subcolumns, and maps a separate ruled module table when available. PDF inputs are processed locally and are limited to 8 MiB, 24 pages, and bounded decompressed content. Complex layouts, encrypted documents, object streams, and image-only documents may require manual entry. The reader does not render PDF pages or perform OCR.

PDFBox-Android is Apache-2.0 licensed and supports the project's Android versions. Its Android port is based on PDFBox 2.0.27. The Android platform PDF text APIs require a newer Android version than UniMate's minimum. The narrower in-project reader was selected for the observed vector timetable layout and avoids bundling a PDF renderer or a new runtime dependency. See [PDFBox-Android](https://github.com/TomRoush/PdfBox-Android) and the [Android PDF renderer reference](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer).

The private acceptance PDF stays outside the repository and APK. A local JVM acceptance run matched all 19 source sessions by day, module code, time range, and group. It matched 11 module records, 7 online sessions, and 4 alternating rules. The Wednesday subcolumns and Thursday shared lab cell remain distinct in the draft. Recurrence anchors and unlabeled scheduling fields require review.

## Notifications and confirmations

Open the Home bell to view the Notification Center. Pending shows actionable and snoozed questions, Upcoming shows scheduled reminders, and History records reminder attempts and their workflow status. Use Settings under Notification Center to configure the morning schedule, individual lecture and post-lecture reminders, Calendar events, daily and Sunday activity summaries, quiet hours, and repeats. The app asks for Android notification permission from this screen on Android 13 and later.

One-time AlarmManager wakeups drive the next due reminder, the next lecture-end transition, or the next day’s reconciliation. A separate inexact backup can recover if Android revokes exact alarm access. With special access the app uses exact allow-while-idle scheduling where Android permits. Without it the app uses inexact allow-while-idle delivery. Android may delay reminders in Doze, and manufacturer battery policies and force-stop can prevent background execution. Reopening UniMate reconciles the queue. The app uses no foreground service, periodic WorkManager job, wake lock, network service, or battery exemption. See [scheduling alarms](https://developer.android.com/develop/background-work/services/alarms), [exact alarm access](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms), and [notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission).

Boot after unlock, app updates, time and time-zone changes, exact access grants, foreground resume, timetable and Calendar edits, and DataStore changes trigger reconciliation. The active academic time zone determines lecture and summary times. Calendar reminders use stored offsets, with 09:00 as the local reference for an all-day event. Ordinary holidays appear in summaries. A confirmed no-lecture holiday or an explicit lecture override affects lecture reminders through the existing scheduler.

Each lecture starts with an availability question. Confirming that it is on opens the intention question. After its end, the app asks about actual attendance or first asks whether the lecture took place. A cancellation and a student absence have different reason lists and optional notes. For a postponement, open timetable details to enter a confirmed replacement date or time. Ignoring or dismissing a notification leaves the question pending. The default automatic repeat is every 30 minutes until confirmed, with limits at three attempts, five attempts, or the end of the lecture day. Limits apply per question. A manual snooze uses the selected duration and defers again if it lands during quiet hours. The default quiet period is 22:00 to 06:00.

Room schema **4** adds response and reminder-delivery tables with a non-destructive v3 to v4 migration. A response is validated against the active occurrence ID, scheduled times, and current question. Delivery attempts record submission to Android. Phase 05 uses the distinct actual-response and cancellation fields as the authoritative attendance answers. Phase 06 will use those answers for advanced analytics.

## Attendance and Records

Open Records to browse by subject, day, week, month, or semester. Filters cover a date range, semester, module, status, session type, delivery mode, and search text. Archived semesters remain available. Upcoming sessions appear separately from historical attendance. Home shows today’s intentions, actual results, and unresolved confirmations. The Calendar agenda shows labeled attendance and rescheduling badges and opens the corresponding record.

Availability, intention, actual attendance, and schedule disposition are independent. Confirm that a lecture happened before recording actual attendance. The actual question opens at the end of the meeting. An ignored notification or an intention alone leaves actual attendance pending. The cancellation reason and note are separate from intended and actual absence reasons and notes.

Confirmed attendance is attended sessions divided by attended plus absent sessions. Each confirmed session counts equally. Pending, future, cancelled, closed, and superseded meetings are excluded. A rescheduled meeting retains one occurrence identity and counts once. A zero denominator displays Unavailable. These figures reflect personal confirmations and have no official university standing.

Use a record’s editor to change an intention, correct a final result, update a reason or note, confirm a cancellation, or reopen confirmation. Changes that affect past totals require confirmation in Records. Reopening lets the active semester’s reminder queue resume. Schedule revisions keep started sessions and finalized occurrence IDs. Records retain actual answers if a holiday is added later.

Room schema 5 adds an indexed attendance history. The existing lecture-response row remains authoritative. Each new answer or correction writes its schedule snapshot, source, and timestamp in the same transaction. On startup, existing Phase 04 responses are entered in the history as legacy responses. Some detached legacy responses have no remaining module or room metadata. The original answers and available timing are retained. The upgrade preserves prior Room tables and DataStore preferences.

## Reports, targets, and forecasts

Reports uses the authoritative attendance responses, timetable occurrences, and Calendar closure rules. Filter by active or archived semester, subject, day, week, month, custom dates, status, session type, or delivery mode. Confirmed composition and excluded outcomes have separate doughnut charts. Tap a segment or its legend to open matching Records. Subject comparison includes target-marked bars and sortable counts. Weekly and monthly trends show period or cumulative rates and leave gaps in periods without confirmed outcomes. Weeks begin Monday in the selected semester’s academic calendar. Reason charts use actual student absence reasons and distinct lecture cancellation reasons, including Unspecified when no validated reason was recorded.

Overall attendance uses aggregated attended and absent counts. Each session counts once, including a rescheduled meeting. Pending, future, cancelled, and closed sessions are excluded from the denominator. A rate with no confirmed denominator is unavailable. Report results are local personal records. Attendance targets are personal goals, with precedence **module within its semester, then semester override, then global default**. The default is 80%, and the app accepts preset or custom values up to 100%.

The calculator starts with confirmed attended A, confirmed absent B, and remaining eligible timetable sessions R. Historical report filters do not constrain its assumptions. For target fraction T, the minimum future attended count is `max(0, ceil(T × (A+B+R) − A))`. The goal is achievable when the denominator exists and that count is at most R. The maximum misses is R minus that count, when achievable. Best and worst outcomes are `(A+R)/(A+B+R)` and `A/(A+B+R)`. For T below 100%, consecutive recovery uses `max(0, ceil((T × (A+B) − A)/(1−T)))`. With no prior confirmations, at least one attendance is needed to produce a defined rate. Existing absences make consecutive recovery to 100% impossible. Target arithmetic uses integer basis points and rates round only for display.

What-if edits do not write to attendance. The selected scenario assumes that every chosen future session takes place. If there are unresolved past sessions, optional bounds show what happens if those sessions were all attended or all missed. Those bounds assume the unresolved meetings were held.

Attendance Risk alerts use the active semester’s confirmed subject outcomes and remaining eligible sessions. The near-target margin defaults to five percentage points and can be changed or disabled through attendance warning settings. The app warns on meaningful changes and recovery, with a 24-hour cooldown per module. It suppresses warnings without confirmed attendance. The existing reminder queue handles permission, master switch, quiet hours, alarm recovery, and delivery-attempt history. Alerts open the matching subject report.

Phase 06 used Room schema 5. Reports derive from Room flows and run aggregation off the UI thread. DataStore holds targets, warning settings, and the trend preference. The existing reminder delivery table stores warning attempts for deduplication. Charts use native Compose Canvas and include text legends.

On an Android device, verify small-screen and dark-theme Reports, chart drill-down, filters, calculator edits, and a correction that updates both Home and Reports. Then confirm a below-target alert, quiet-hour deferral, cooldown, and recovery. See the Phase 07 verification steps below for the Planner, widgets and offline Assistant.

### Manual Android verification

1. Install the debug APK, open Notification Center settings, allow or deny Android notifications, and try the test notification. Grant or revoke exact access and check the status when returning to UniMate.
2. Add a near-future test lecture and a Calendar event with an offset. Background the app, then verify the lecture and event notices. Use adjacent and overlapping lectures to check grouping.
3. Ignore a lecture notice to verify a repeat. Try both availability answers, reasons, manual snooze, and the post-lecture transition. Set a short quiet period around the next due reminder to check deferral.
4. Change the timetable time, switch semesters, or cancel the lecture. Verify that the old action no longer applies. Reboot, unlock, and verify that pending state and alarm scheduling recover.
5. After a lecture, submit an actual result from a notification and verify it in Records. Correct it, inspect the before and after answers in history, and check the Home and Calendar badges. Archive the semester and confirm the record remains available.

## Phase 07 student productivity

Open **More** for Academic Planner, UniMate Assistant, and Home Screen Widgets. Home also links to open academic tasks and the next saved examination and assignment when available.

### Academic Planner

Create assignments, examinations, quizzes, practical submissions, project deadlines, presentations, or other tasks. Save a title, description, start and due dates and times, semester, module, priority, and optional notes. Search and filter by module, semester, priority or status. Views include today, this week, upcoming, overdue, completed and exams. Priorities run from Low through Normal and High to Urgent. Mark a task Pending, In progress, Completed, or Cancelled. The Planner derives Overdue for an open task past its deadline in the academic timezone. Completion records a timestamp, and reopening clears it. Switching and archiving semesters retain tasks.

The Calendar agenda places tasks on the due date and opens the same editable record. Category filters include task categories, and completed tasks stay in Calendar history. Task completion is independent of lecture attendance.

Configure reminders at the deadline, 15 or 30 minutes before, 1 hour before, 1, 3 or 7 days before, or as custom minute offsets. Additional offsets require explicit selection. The existing scheduler deduplicates offsets, reconciles changes, and suppresses future reminders for completed or cancelled tasks. Notification permission, quiet hours and existing event and master switches apply. Reminders already delivered retain their delivery history. Eligible tasks can remind across semester switches.

### Home screen widgets

UniMate uses native Android AppWidgetProvider and RemoteViews with zero new library dependencies. Next Lecture defaults to 4×2 cells (220×135 dp metadata) and opens the displayed lecture, with Timetable as the empty-state destination. Today’s Timetable defaults to 4×3 (250×185 dp) and opens today in Timetable. Attendance Overview defaults to 4×2 (220×135 dp) and opens Reports. All three support independent instances and launcher-controlled horizontal and vertical resizing, with a 180 dp minimum resize width. The Today widget shows more lecture rows when it has room. Attendance uses confirmed records from the active semester and shows Unavailable when the confirmed denominator is empty.

The widgets refresh on launcher update callbacks, resizing and the refresh button. While the app process is alive with widgets installed, it observes timetable revisions, Calendar changes, semester selection, attendance, targets and appearance. Boot, time changes and app replacement request recovery refreshes. Android’s periodic widget callback uses a 30-minute request, and the launcher, battery state and Android can defer refreshes. The countdown reflects the last successful refresh. Widgets use the existing appearance preference and no continuous service.

### UniMate Assistant

Ask in English using saved records. Examples include “What lectures do I have tomorrow?”, “What is my attendance for CS101?”, “Can I miss my next lecture?”, “How many lectures must I attend to reach 80%?”, “What assignments are due this week?”, “Which tasks are overdue?”, and “Is today a public holiday?”. Module matching accepts case-insensitive codes and full titles. Ambiguous forecast requests list relevant choices. Relative dates follow the active semester’s timezone. Conditional forecasts use the Reports calculator and identify their target and assumptions. Holiday listings are independent of recorded lecture closures.

Recognized aliases include “ada lectures monawada”, “heta lectures monawada”, “eelanga lecture eka”, “අද දේශන” and “හෙට දේශන”. Replies are in English. The assistant uses deterministic intent matching and local templates, explains unsupported requests, and provides relevant screen shortcuts. It reads local records without modifying them. Chat is held in the current screen session and can be cleared.

### Persistence and offline operation

Room schema 6 migrates schema 5 by retaining existing Calendar rows and adding nullable task fields, indexes, and an optional module foreign key. Tasks use the existing Calendar event ID for persistence and reminder identity. Earlier migration paths and DataStore preferences are retained. Semester and module associations use the existing IDs. The app requires neither a network connection nor a login, and Phase 07 adds no network permission, telemetry, external model or dependency.

### Phase 07 device verification

1. Install the debug APK and add all three widgets. Add a second copy of one widget, resize each widget, use Refresh and check the tap destination.
2. Import or revise a synthetic timetable. Switch semesters, cancel or move a lecture, confirm and correct attendance, and check widget data against Timetable and Reports. Verify theme changes, app replacement and restart.
3. Save an assignment and exam with distinct reminder offsets. Open them from Calendar, edit a deadline, mark it completed, confirm the history remains visible and check that pending reminders are removed. Reopen and verify future reminders resume. Try notification permission and quiet hours.
4. Ask timetable, deadline, holiday and attendance questions in airplane mode. Check an unknown module or ambiguous forecast, clear chat, and repeat in light and dark appearance.
5. Repeat the existing lecture availability, outcome and correction workflows. Run connected instrumentation, including the populated Room 5-to-6 test, when a device is attached.

Phase 08 adds local data transfer, export and application privacy controls. See the settings guide below.

## Phase 08 settings and data transfer

**Backup and restore** is available from Settings and More. Use Save backup to choose a destination in Android’s system document picker. Share backup hands the generated file to the Android share sheet with a temporary read grant. Files you save or share may be accessible to the destination app or provider you choose. UniMate stores the time of the last verified save or completed automatic backup. Create a backup outside app-private storage before uninstalling.

### Backup format and recovery

The `.unimatebackup` format version 1 contains a ZIP with exactly `manifest.json` and `records.json`. The manifest contains the format, app version, Room schema version, UTC creation time in Unix milliseconds, counts per table, SHA-256 of the records payload, and encryption mode. Checksums detect corruption. An unencrypted file can be modified by someone who can also recompute its checksums.

The payload snapshots schema 6 tables inside a Room transaction, including archived semesters, group selections embedded in timetable definitions, versions, occurrences, overrides, attendance and correction history, Calendar including imported holiday records, and Planner tasks. It includes reminder delivery and snooze records for deduplication. Supported appearance, language, targets, onboarding, notification, widget privacy and automatic backup preferences are included. Assistant chat is transient. Source PDFs, secrets, PIN verifiers, system permissions, Android Keystore keys and caches are excluded. Imported holiday tables are included as structured data. The bundled catalog files are excluded.

An optional password wraps the complete ZIP in AES-256-GCM. The envelope starts with ASCII `UNIMATE-ENC1`, then a 16-byte random salt, a 12-byte random nonce, and ciphertext with a 128-bit authentication tag. The complete header is authenticated as associated data. The key uses PBKDF2-HMAC-SHA256 with 600,000 iterations. Passwords are never stored. Forgotten passwords cannot be recovered. Unencrypted backups and reports contain personal data.

To restore, choose a backup, enter its password if applicable, and validate it. Review the creation date and current versus backup counts before confirming replacement. Validation limits input and payload size to 16 MiB each, limits the manifest to 16 KiB, allows only the two named entries, verifies counts and checksum, and performs a staging import into an in-memory Room database to check identifiers, types, dates, duplicates and foreign keys. Format 1 supports schema 6. Earlier local Room versions keep their existing upgrade paths and can make a backup after upgrading. A restore replaces the dataset.

The app writes an app-private recovery backup and a rollback journal before changing the live database. Rows are replaced in one transaction. DataStore preferences are applied afterwards. A failed preference write triggers rollback. If the process dies with a rollback journal present, UniMate restores the pre-operation snapshot before showing academic screens or reconciling reminders. Use Export latest recovery backup to copy that snapshot out of app-private storage. After restore, Room updates active screens and widgets, and UniMate clears old notification and alarm state before reconciling current records. Notification permissions must be granted on the current Android device.

Automatic backups use a persisted periodic Android job with battery and storage constraints. Choose off, daily, weekly, or every 30 days, and retain 1–20 automatic files. Execution depends on Android’s scheduling and device conditions. Automatic and recovery files are unencrypted and live under `noBackupFilesDir/unimate-backups`. Retention applies only to files named by the automatic job. Export the latest automatic or recovery backup to retain it after uninstalling.

### Reports and security

Open Export Reports from Reports or Settings. Choose an active or archived semester, a subject, and full, daily, weekly, monthly, or custom dates. PDF uses Android’s `PdfDocument` with paginated attendance details, chart legends, comparison bars, trends, and optional targets, forecasts and reason sections. Reports are personal records. Forecasts depend on recorded eligible sessions and exclude unconfirmed outcomes. UTF-8 CSV provides attendance records, subject and semester summaries, and Planner tasks. CSV quotes delimiters, quotes and newlines and neutralizes spreadsheet formula-like text. Personal notes and reason categories require explicit selection. PDF headings use English. Sinhala PDF rendering needs device verification.

Application lock is off by default. Enabling it requires a secure Android device credential and a 6–12 digit app PIN. A salted PBKDF2 verifier and failed-attempt throttling stay on the device. Set the app to relock immediately or after 1, 5 or 15 minutes away. Biometric and device credential capabilities depend on Android and enrollment. If you forget the app PIN, authenticate with your device credential and set a replacement PIN in Privacy and Security. The app lock gates screens and obscures recent-app previews. It is access protection for the app, while backup encryption protects a portable file. Notification links and widget links open through the same authentication gate. Lock-enabled notifications use generic text, and stale notification actions are checked again in the receiver. Privacy settings can hide notification and widget details independently.

### Open-source notices

UniMate uses Kotlin, Kotlin coroutines and AndroidX libraries including Compose, Room and DataStore. Upstream license texts and notices are available from their respective projects. [Kotlin license and notices](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) · [Kotlin coroutines license](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt) · [AndroidX license](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt)

### Language and device verification

English, Sinhala and system language are selectable and persist in DataStore. Sinhala covers navigation, core Calendar and attendance labels, reasons, widget titles, error and privacy controls, and selected Planner, Assistant, backup and export actions. Some dynamic timetable, analytics, Planner, notification and export text remains English. See the [Sinhala localization inventory](docs/SINHALA-LOCALIZATION-INVENTORY.md). The Assistant accepts additional Sinhala aliases including “ඊළඟ දේශනය”, “මගේ පැමිණීම”, “ඊළඟ විභාගය”, “අද නිවාඩුද” and “හෙට සිදුවීම්”, along with common transliterations. Supported questions use the same local calculations in either language.

1. On a device with synthetic data, export an unencrypted and encrypted backup. Confirm validation rejects a changed archive or incorrect password. Restore over a populated dataset and compare semester history, Calendar, Planner, corrections, preferences and reminder state.
2. Interrupt and relaunch during a restore. Verify that a pending rollback journal returns the prior data. Schedule automatic backups, inspect retention, and export a private backup to a user-controlled folder.
3. Save and share a filtered PDF and CSV. Inspect all PDF pages, header repeats, labels, personal-field settings, and text wrapping. Try spreadsheet formula-like data in a synthetic module title. Run connected Android tests for the encrypted round trip and the native PDF renderer fixture.
4. Enable app lock and verify PIN, throttling, system credential recovery and supported biometrics. Exercise notification and widget links after each timeout, lock-screen privacy, recent previews, and returning from the file picker. Repeat with Sinhala, English, and large text.

Phase 08 fixtures include a UTF-8 CSV produced by the JVM export test. A sanitized four-page PDF preview exercised the compiled report layout through a desktop graphics adapter. Android-native rendering, Room restore round trips and biometric behavior require connected instrumentation or device verification.

Phase 09 hardened import, backup, PIN and notification behavior and expanded Sinhala support. Phase 09.1 added independent lecture attendance and signature decisions, reports, targets and signature-aware transfers. Task 09.2-D records the integrated API 35 regression and unsigned APK measurements. [Final regression](docs/QA-VERIFICATION.md#task-092-d-final-regression-and-release-readiness)

Historical GitHub PDF exposure and representative-device acceptance remain open. Phase 10 covers permanent signing and distribution after release approval. [Release-readiness checklist](docs/RELEASE-READINESS.md) · [Privacy remediation approval request](docs/PRIVACY-REMEDIATION-APPROVAL.md)

Phase 11 redesigns the academic dashboard and workflows for compact screens, light and dark themes, and English and Sinhala. The unsigned v1.0.0 candidate uses version code 11, application ID `com.unimate.app`, and Room schema 7. The existing signed v0.9.0 remains at `release/UniMate.apk`. The owner can sign the update to `release/1.0.0/UniMate.apk` with the same key. [Regression](docs/QA-VERIFICATION.md#phase-11-d1-final-regression-and-v100-update) · [Signing runbook](docs/RELEASE-SIGNING.md)

## Measure the release APK

`.\gradlew.bat assembleRelease` applies R8 code optimization and resource shrinking. It produces an unsigned APK for local size checks. Measure the final signed artifact before distribution against the target of 15,000,000 bytes.

```powershell
(Get-Item app/build/outputs/apk/release/app-release-unsigned.apk).Length
```

## Development

The [roadmap and requirements](docs/ROADMAP.md) describe the planned ten phases, architecture, and verification expectations. Keep signing material, credentials, SDK paths, and local build artifacts out of Git. Work in feature branches, verify before committing, and merge through review into `develop`. `main` is the stable branch.
