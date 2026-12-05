# UniMate roadmap and requirements

UniMate is an offline-first Android companion for students who want to organize their university schedule and understand their attendance. The phases below propose an implementation order for the agreed features. Each phase builds on the previous one and can be reviewed independently.

| Phase | Scope | Review outcome |
| --- | --- | --- |
| 01. Project foundation | Native Android build, Compose and Material 3, UniMate branding, Home empty state, Navigation Compose, persistent theme preference, Room schema, unit tests, and documentation. | Verify the build, tests, lint, APK size, and startup when a device is available. |
| 02. Semesters and timetable storage | Add semester creation and archiving, subject and lecture models, rooms, lecturers, student groups, alternating-week rules, and versioned timetables. | A student can manage independent semesters and update a timetable while keeping past versions and records intact. |
| 03. Timetable import and review | Import user-selected PDFs and optionally images. Extract candidate timetable entries, surface uncertain fields, and let users review and correct the draft. | A confirmed import becomes the selected semester's active timetable. Unconfirmed drafts leave active schedules and reminders untouched. |
| 04. Home, timetable, and calendars | Build the daily Home schedule, weekly timetable, weekly and monthly calendar, and next lecture countdown. | Views derive from the active semester, dates, groups, and alternating-week rules. Students can review dates with no lectures. |
| 05. Reminders and lecture status | Schedule daily morning notifications and pre-lecture reminders. Add lecture availability confirmation, cancellation reasons, configurable snooze and repeat limits, and quiet hours. | A timetable update or cancellation reconciles scheduled reminders. Reminders respect device settings and permissions. |
| 06. Attendance workflow | Capture attendance intention and actual attendance separately. Support pending records, absence reasons, and automatic repeat prompts every 30 minutes or one hour, subject to preferences. | A student can resolve pending records. Cancelling, responding, or reaching the repeat limit ends the corresponding repeat schedule. |
| 07. Attendance reports and summaries | Add subject-wise records, attendance tables, pie, bar, and line charts, a percentage calculator, low-attendance warnings, and offline smart summaries. | Reports agree with stored attendance and apply documented counting rules for cancellations and pending records. |
| 08. Assignments, exams, and widget | Add assignment and exam reminders and a home screen widget with next lecture details and countdown. | The widget and reminder list reflect persisted data and handle empty schedules. |
| 09. Local backup, restore, and exports | Add local backup and restore plus PDF and CSV report export. | Students can restore a validated backup and export reports without a network connection. |
| 10. Localization and release hardening | Ship English and Sinhala, apply the approved visual direction throughout the app, and verify accessibility, migration safety, reliability, and release size. | Verify representative API levels, both themes and locales, upgrades with data, signed artifacts, and the release APK size target. |

## Product requirements

- Use the UniMate name and “Your Smart University Companion” tagline. The approved UI reference guides the green and white palette, rounded cards, clear typography, minimal icons, and consistent navigation. Use the supplied white graduation cap over a green gradient as the basis for the launcher icon. Support light and dark themes.
- Start with empty storage. User-imported timetable data supplies all semesters, modules, lectures, rooms, lecturers, and groups. Retain semester archives and timetable versions. Require review and confirmation before an import activates schedules or notifications.
- Keep core workflows offline and local. Use a lightweight native stack with no mandatory login, advertising, Firebase, cloud backend, bundled AI model, or unnecessary background services. Use native Android scheduling and notifications when implementing reminders.
- Aim for a release APK smaller than 15 MB (15,000,000 bytes). Measure the built release artifact and verify the signed distribution artifact when signing is available. Use code and resource shrinking and assess dependencies before adding them.
- Store academic and attendance data in Room on SQLite and preferences in DataStore. Preserve data across updates with versioned migrations. Validate backup compatibility and contents before restoring. Keep cloud backup disabled in Phase 01 while app-managed local backup is planned.
- Keep UI strings in Android resources. Verify English and Sinhala text, screen-reader semantics, font scaling, and both themes before release.

## Phase 01 architecture

- `MainActivity` hosts Compose and applies the selected theme. `ui.navigation` owns the Home and Settings routes. `ui.theme` contains the light and dark Material 3 palettes.
- `feature.home` and `feature.settings` each own a screen and its ViewModel. The ViewModels expose lifecycle-collected state from Kotlin Flows.
- `data.local` contains Room and DataStore. `data.repository` maps storage data to the domain and centralizes preference persistence. `domain` contains Android-independent application models.
- `UniMateApplication` lazily provides app-scoped repositories without a dependency-injection framework. The version 1 Room schema contains an empty semester table and its observable read query. The initial preferences store persists the appearance setting.
- Commit generated Room schema files under `app/schemas/`. Add explicit migrations and upgrade tests when the database changes. Keep timetable import, scheduling, and reporting logic in their feature packages as those capabilities are implemented.

The approved UI image is a design reference. Its sample timetable and attendance values are excluded from the application.
