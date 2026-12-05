# UniMate

Your Smart University Companion

UniMate is a native, offline-first Android app for university timetables, lecture reminders, and attendance. Phase 02.1 adds a dedicated Calendar tab, a local event editor, and Sri Lankan holiday catalogs. The app also includes onboarding, local appearance preferences, timetable draft review, and lecture confirmation previews.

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

- The file picker accepts PDF and image documents. Review shows the selected file name and semester details as a draft. Schedule extraction, activation, editing, and storage are planned with Phase 03.
- Lecture workflow previews exercise availability, intention, actual attendance, reasons, pending, and remind-later choices. Preview choices are temporary. Scheduling and attendance persistence are planned for later phases.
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

Phase 02.1 uses Room schema **2**. The migration from schema 1 adds event and holiday catalog tables plus indexes and preserves semesters. Timetable scheduling, Android notification delivery, and attendance integration are planned for Phases 03, 04, and 05 respectively. Reminder choices are stored preferences now.

## Measure the release APK

`.\gradlew.bat assembleRelease` applies R8 code optimization and resource shrinking. It produces an unsigned APK for local size checks. Measure the final signed artifact before distribution against the target of 15,000,000 bytes.

```powershell
(Get-Item app/build/outputs/apk/release/app-release-unsigned.apk).Length
```

## Development

The [roadmap and requirements](docs/ROADMAP.md) describe the planned ten phases, architecture, and verification expectations. Keep signing material, credentials, SDK paths, and local build artifacts out of Git. Work in feature branches, verify before committing, and merge through review into `develop`. `main` is the stable branch.
