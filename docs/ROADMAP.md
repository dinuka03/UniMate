# UniMate roadmap and requirements

UniMate is an offline-first Android companion for students who want to organize their university schedule and understand their attendance. The phases below propose an implementation order for the agreed features. Each phase builds on the previous one and can be reviewed independently.

| Phase | Scope | Review outcome |
| --- | --- | --- |
| 01. Project foundation | Native Android build, Compose and Material 3, UniMate branding, Home empty state, Navigation Compose, persistent theme preference, Room schema, unit tests, and documentation. | Verify the build, tests, lint, APK size, and startup when a device is available. |
| 02. Complete UI design and branding | Add onboarding, five tabs, a Compose design system, launcher variants and splash, academic and reporting layouts, and lecture confirmation previews. | Students can navigate the empty app, choose a file and review import metadata, and persist onboarding and appearance choices. |
| 02.1. Advanced Calendar and holidays | Use the approved V2 Calendar and six-tab layout. Add monthly views, agendas, search and filters, local events and recurrence, Sri Lankan holiday catalogs, and local catalog import. | Users can save and reopen calendar events, manage series, import annual holiday files, and annotate the effect of holidays on lectures. |
| 03. Timetable import, review, and semesters | Add semester creation and archiving, subjects, lectures, rooms, lecturers, groups, alternating-week rules, and timetable versions. Extract from PDFs and optionally images, and let students review and correct candidate entries. | A confirmed import activates the selected semester's timetable. Previous semesters and versions remain available. |
| 04. Smart notifications and repeat reminders | Next-lecture countdown, morning and activity summaries, pre- and post-lecture confirmation, Calendar reminders, Notification Center, snooze, and quiet hours. | Reconcile local reminder state after changes and Android recovery broadcasts. Keep delivery attempts and workflow answers available for Phase 05. |
| 05. Attendance workflow | Persist lecture availability and cancellation, attendance intention, actual attendance, absence reasons, and pending records. Add 30-minute and one-hour repeat options. | Cancellation and holiday remain separate from absence. A pending record stays pending until resolved. |
| 06. Reports and analytics | Add subject, date, and semester history, attendance tables, pie, bar, and line charts, a percentage calculator, targets, and low-attendance warnings. | Reports agree with stored attendance and documented counting rules. |
| 07. Student productivity | Add three Android home screen widgets, Academic Planner with Calendar and reminder integration, and the offline UniMate Assistant. | Verify active-semester widget data and navigation, task lifecycle and reminders, and local assistant answers. |
| 08. Settings, backup, exports, privacy, and language | Versioned backups and replacement restore, periodic backup, native PDF and CSV exports, optional app lock, and selectable English and Sinhala resources. | Verify backup recovery, document sharing, lock entry points, and Sinhala coverage. Remaining English production text and Android rendering checks are documented. |
| 09. Release-readiness audit and hardening | Audit repository privacy and runtime behavior. Harden timetable import, backup, notification and PIN handling. Expand Sinhala coverage. | [QA verification](QA-VERIFICATION.md) and [release-readiness checklist](RELEASE-READINESS.md). Production approval is gated on the remaining privacy and acceptance checks. |
| 09.1. Attendance signature tracking | Combine lecture-end confirmation while recording attendance and signature decisions independently. Add signature history, statistics, a personal target calculator, localized UI and signature-aware data transfer. | Implementation complete on `feature/signature-tracking`. See the [final regression](QA-VERIFICATION.md#phase-091-e-final-regression) and [open release gates](RELEASE-READINESS.md). |
| 09.2. Final acceptance and regression | Verify localization, notifications, security, storage, timetable compatibility and the integrated unsigned candidate. | API 35 evidence is recorded on `feature/final-acceptance`. Historical PDF exposure and representative-device acceptance remain open. [QA verification](QA-VERIFICATION.md#task-092-d-final-regression-and-release-readiness) · [Release-readiness checklist](RELEASE-READINESS.md) |
| 10. Final distribution | Permanent signing and distribution verification. | Verify signed artifacts and the release APK size target before publishing. |
| 11. Compact UI redesign | Update the shared design system and redesign Home, Timetable, Calendar, Records, Reports, and the remaining workflows. | Phase 11-D.1 prepares the unsigned personal-use v1.0.0 update. Owner signing and the same-signer upgrade check remain open. [Regression](QA-VERIFICATION.md#phase-11-d1-final-regression-and-v100-update) · [Signing runbook](RELEASE-SIGNING.md) |

## Phase 07 integration

- The Planner uses Calendar event IDs and adds module association, priority, notes, completion state and reminder offsets to the existing Room records. Completed tasks remain visible, and overdue status is derived from the due time. The existing reminder queue handles explicitly configured offsets and cancels obsolete work.
- Native RemoteViews widgets give access to the next lecture, today’s timetable and semester attendance. They refresh on data and launcher events, with inexact periodic updates and manual refresh.
- The read-only Assistant uses stored timetable, attendance, Calendar and task data plus the Phase 06 forecast engine. English intent templates and a few Sinhala and transliterated aliases work offline.
- The [Phase 07 README section](../README.md#phase-07-student-productivity) describes use, supported questions, refresh limitations, migration and device checks. Phase 08 retains backup, restore, PDF and CSV export, security work and full localization.

## Phase 08 integration

- Room remains at schema 6. A transactional logical snapshot avoids copying a live database or WAL. Restore stages the validated rows in Room, saves a recovery archive and rollback journal, and restores the data and supported preferences.
- Android’s document picker and temporary URI grants handle backup, restore and report sharing. A periodic Android job manages app-private backups and automatic-file retention.
- The optional application lock uses a salted PIN verifier and Android authentication. Notification actions and recent-app visibility follow the security settings.
- The [Phase 08 README section](../README.md#phase-08-settings-and-data-transfer) documents the portable format, optional encryption, device verification, export filters and partial Sinhala coverage.

## Phase 09 release gates

- Track device evidence, build results and pending release acceptance in the [QA report](QA-VERIFICATION.md) and [release checklist](RELEASE-READINESS.md).

- Resolve the outstanding historical timetable exposure under a separately approved remediation. Review all advertised refs and coordinate cleanup of caches, forks, clones and affected local refs where applicable.
- Complete representative device coverage, particularly reboot and alarms, multi-widget lifecycle, PIN and supported biometrics, accessibility, and remaining Sinhala production strings. See the [privacy audit](PRIVACY-AUDIT.md) and [Sinhala inventory](SINHALA-LOCALIZATION-INVENTORY.md).
- Phase 10 retains permanent signing and distribution after release readiness is approved.

## Phase 09.1 integration

- One combined notification is scheduled at lecture end. Sign Yes, Sign No, Pending and Not Applicable are recorded independently from attendance. The existing reminder cadence applies to unanswered questions, with cancellations and stale actions handled by the existing workflow.
- Room schema 7 retains populated versions 1–6 without inferring signatures. Reports, signature targets, versioned backups, restore, PDF and CSV exports include signature data. Legacy backups restore without signatures.
- Phase 08/09 device acceptance and historical GitHub privacy verification remain release gates. See the [release-readiness checklist](RELEASE-READINESS.md).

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

## Phase 02 architecture

- `ui.components` contains the shared headers, panels, buttons, statistics, status indicators, settings rows, and states. Feature packages own screen-specific layouts and state. Navigation Compose owns back and tab state.
- The existing DataStore holds the onboarding flag alongside the appearance preference. Room still exposes the Phase 01 semester query and version 1 schema. The document picker and review form keep a temporary metadata draft.
- Lecture previews branch between availability, intention, actual attendance, cancellation, absence, pending, and remind-later UI. Production lists and reports remain empty until later phases supply data. Labeled sample data is limited to the debug preview source set and tests.
- Launcher resources use the supplied graduation cap as vector artwork. AndroidX SplashScreen applies the startup theme, and Android 12 data extraction rules exclude cloud and device-transfer copies while local backup is planned.

The [approved UI image](../references/UniMate_UI_Reference.png) guides the layout, palette, and iconography.

## Phase 02.1 Calendar architecture

- The [approved V2 reference](../references/UniMate_UI_Reference_V2.png) guides the Calendar screens and six-tab navigation. Existing screens follow the first reference. The original images live outside Android resources.
- Room schema 2 adds indexed event and holiday catalog tables through migration 1 → 2. Stable event IDs cover user events and catalog rows. Catalog revisions apply in one transaction. A semester association is nullable and cleared by a future semester deletion.
- Calendar queries event windows through the repository. Recurrence projects occurrences from stored series. The repository retains source URLs and verification dates for local holiday imports and the bundled 2026 and 2027 government catalogs. The [README](../README.md#calendar-and-holidays) describes all event categories, source documents, and the offline update format.
- Phase 03 uses explicit holiday effects and lecture exceptions when projecting timetable occurrences to Home, Timetable, and Calendar. Phase 04 uses saved event offsets and a versioned reminder queue. Room schema 4 stores lecture answers and delivery attempts. Phase 05 consumes explicit actual outcomes through the shared lecture-response store and appends transactional history in schema 5. Records, Home, and Calendar use these outcomes. Phase 06 derives confirmed reports, target-based forecasts, and deduplicated attendance risk warnings from the existing responses. Phase 06 uses schema 5. Phase 07 uses a non-destructive migration to schema 6 for task metadata on Calendar records.
