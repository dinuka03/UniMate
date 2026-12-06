# Phase 09 QA verification

## Prioritized issue register

| Severity | Finding | Disposition |
| --- | --- | --- |
| Critical | The real private timetable remains reachable from an earlier remote feature branch and local checkpoint refs. | Release blocker. The develop and Phase 09 commit ranges exclude the real PDF blob. Separate owner authorization is required for remote and local history cleanup. |
| High | Deeply nested backup JSON could reach the recursive Android parser. Unverified recovery writes could let restore proceed with no readable fallback. | Added strict UTF-8 decoding and a nesting limit before parsing, limited password arguments before PBKDF2, and verified both persisted recovery copies before replacing data. |
| High | PIN throttling used the wall clock. Changing the time could shorten the waiting period. | Uses persisted monotonic deadlines and a boot identifier. A reboot starts the current penalty again. The PIN still uses a salted PBKDF2 verifier. |
| High | A stale notification action could be accepted for a record already marked obsolete if its stamp and question returned. Restoring could also let a queued observer snapshot reconcile the previous dataset. | Stamped actions require the currently pending delivery. Restore invalidates pre-restore observer generations and reconciles the replacement before releasing the scheduler lock. |
| Medium | PDF import did not validate the resolved stream endpoint and repeatedly built width maps through font aliases. | Rejects invalid stream bounds, missing lengths and unsupported filter configurations, bounds font mapping work, and checks cancellation during module extraction. Grid lookup avoids multiple filtered lists per mark. |
| Medium | Widget updates formatted equivalent data once per installed instance. Several titles and dynamic values were displayed in English on Sinhala settings. | Reuses content for equivalent widget capacities. Added localized widget values, notification questions and actions, Assistant responses, and common screen text. |
| Medium | Sinhala language support still includes fallback English in production UI and notification bodies. | Open. See the explicit source inventory and checklist. |
| Medium | Forecast inputs could interpret an overflowing number as zero or ignore a negative target. A custom report could specify unsupported years. | Bound the forecast inputs and constrain the custom report date range. |
| Low | Legacy notification and preview fallback routes still have planned-feature copy. | Production entry points use the functional Settings, Reports, Calendar, and Reminder destinations. The workflow preview remains labeled as a preview. |

## Feature review

| Area | Implementation and verification scope |
| --- | --- |
| Onboarding, Home and appearance | Reviewed DataStore persistence, active-semester selection, empty dashboard and theme setup, safe insets and six primary routes. Existing Compose navigation tests cover representative flows. Small and large screen accessibility still require manual assessment. |
| Timetable, manual entry and semesters | Reviewed bounded reads and decompression, classic PDF text and supported vector grids, manual fallback, group review, revisions, archive/restore and occurrence identifiers. The private acceptance timetable was read only locally. Data printed from it was restricted to counts and presence checks. |
| Calendar | Reviewed local catalogs and recurring event validation, occurrence filtering, closures and Planner integration. A holiday label alone does not establish lecture cancellation. |
| Notifications and attendance | Reviewed explicit alarm and action identities, serialized reconciliation, exact/fallback scheduling, retry/repeat limits, overnight quiet hours, permission gates, stale actions, and the separate availability, intention and actual answers. The authoritative attendance store uses explicit user responses. Ignore, dismissal and clock expiry do not create an absence. |
| Analytics, reports and forecasts | Reviewed confirmed denominators, module and archived-semester filters, target precedence and risk state transitions. Widgets, Assistant and exports use the same domain calculations. Missing rates remain unavailable. Targets are personal goals. |
| Planner and widgets | Reviewed stable event identifiers, due-date logic, reminder offsets, completed history, distinct launcher instances and resizing, private widget output and timetable/report links. Exact widget refresh intervals depend on the launcher and Android. |
| Assistant | Reviewed local-only question parsing, relative dates, subject matching, supported Sinhala aliases, missing data, forecast caveats, and unsupported-question behavior. Queries are read-only. |
| Backup, restore and security | Reviewed the logical Room snapshot, archive size and entry limits, authenticated metadata, GCM/PBKDF2 parameters, schema and data validation, pre-restore recovery and the startup rollback journal. PIN access control is distinct from encryption of portable backups. Reviewed the manifest, intent receivers, launcher routing, scoped sharing provider and lock-screen privacy. |
| PDF and CSV | Reviewed filters, pagination, chart legends, optional notes and reasons, spreadsheet formula protection, and UTF-8 output. Android-native fixture verification and device coverage are recorded below. |
| Localization and accessibility | English/Sinhala resource parity is tested. The app preserves academic labels and user text. Initial inspection covered dynamic errors, app navigation, widget and notification actions. Full localized interaction and compact/landscape/TalkBack behavior are separate acceptance checks. |

## Test environment and limits

The host is Windows x64 with JDK 21, Gradle 8.10.2 and Android platform/build tools 35. The audit uses the owner-approved disposable API 35 Android emulator and synthetic records. Production data was excluded from destructive tests. The native PDF fixture uses Android's PDF generation and renderer where the emulator is available.

Fixed reminder timing remains subject to notification permission, exact alarm access, manufacturer restrictions, force-stop and Doze. On Android 14 and later, exact alarms can be denied on a fresh installation. UniMate uses the inexact scheduling fallback when appropriate. Physical reboot, OEM restrictions and off-network launcher behavior still need representative device tests. [Android exact-alarm behavior](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms) · [Android command-line testing](https://developer.android.com/studio/test/command-line)

The committed schema stays at Room 6. The legacy instrumentation fixture opens versions 1 through 5 with records representative of their schema, upgrades them with the registered migrations and checks foreign keys, history and stable identifiers. Existing Room and backup tests also exercise schema 6. Android DataStore and Room are verified together by the isolated restore fixture, subject to the actual test result.

A targeted OSV Maven check reported no matches for AGP 8.7.3, Kotlin stdlib 2.1.21, coroutines core 1.10.2, Room 2.7.2, DataStore 1.1.7, Navigation 2.8.9 and the Compose BOM 2025.05.01. The BOM check covers the BOM coordinate. The queries are a published-advisory screen and do not establish all transitive component coverage. Upstream Kotlin, Coroutines and AndroidX license links remain in the README. [OSV query API](https://google.github.io/osv.dev/api/)

## API 35 runtime evidence

- Reused `UniMatePhase09Api35` with the Google APIs x86_64 Android 15 image (`sdk_gphone64_x86_64`). The first previous run executed 29 tests and failed on an ambiguous calculator selector. The corrected selector identifies the clickable goal chip. A later Gradle attempt ran zero tests because the old installation was signed with a different debug key. The emulator was confirmed as the disposable AVD before cleaning up the test packages and installing a matching APK pair.
- The direct AndroidJUnitRunner rerun finished in 97.34 seconds with 29 passed, zero failed and zero skipped. It includes the 27 existing tests and the two Phase 09 fixtures. The raw log is `app/build/outputs/phase09-qa/direct-instrumentation-resume.log`.
- The native report fixture produced seven PDF pages and a one-page empty report. Inspection of the rendered second page confirmed readable Sinhala module glyphs, wrapped notes, a repeated heading and the page footer. PDF headings are English. The fixture CSV verified 100 attended, 25 absent, zero pending and 80.0% attendance. Synthetic outputs are in `app/build/outputs/phase09-qa/native-report/`.
- An API 35 debug cold start reported 6,690 ms while host builds were running and Wi-Fi and mobile data were disabled. Pixel Launcher and System UI also showed ANR dialogs on the emulator. This single observation does not establish production startup performance. The second launch reused the active activity, so it yielded no warm-start sample. Widget battery usage, production memory and release build startup remain unmeasured.
- The final debug APK reported 7,852 ms for one cold start and 300 ms when bringing the existing task to the foreground. These are emulator observations. A warm-start sample and a controlled benchmark remain open.
- Sinhala onboarding glyphs and labels rendered without visible clipping at the default font scale in the [final APK capture](../app/build/outputs/phase09-qa/sinhala-final-api35.png). The earlier offline capture includes the emulator's Pixel Launcher ANR overlay. The 81 additional localized workflow labels and the sampled UI coverage leave broader Sinhala acceptance open.
- The [Sinhala Home screen at 130% font scale](../app/build/outputs/phase09-qa/sinhala-font-scale-130-api35.png) showed the import prompt wrapping across lines. Some bottom-tab words wrapped awkwardly and the Planner task count remained in English. These are confirmed UI gaps. TalkBack, landscape and other form factors remain open.
- With Android notification permission denied, tapping **Send test notification** displayed **Allow notifications first**. After granting permission on the disposable AVD, Android recorded UniMate's private test notification on the events channel. Settings displayed the inexact-delivery status with exact alarm access absent. This verifies the permission flow and immediate posting. Scheduled fallback delivery remains open.
- All three widgets were pinned through the actual launcher confirmation on the API 35 AVD. The Android app-widget service reported one bound instance of each provider before a real emulator reboot and again after launcher initialization. The [launcher capture](../app/build/outputs/phase09-qa/three-widgets-api35.png) shows Attendance Overview's empty state. Long-term updates, resize, multi-instance behavior within each provider, privacy mode and representative launcher coverage remain open.
- The private timetable check remains local. It matched 19 sessions, 11 module records, seven online sessions and four alternating rules. No extracted timetable rows are included in the evidence.

## Final build and automated checks

All six Gradle tasks passed in the same verification run. The full log is `app/build/outputs/phase09-qa/verification-api35.log`.

| Task | Result |
| --- | --- |
| `assembleDebug` | PASS |
| `testDebugUnitTest` | PASS. 88 passed, zero failures, errors or skips. Includes all 84 existing tests. |
| `lintDebug` | PASS. 0 errors and 8 warnings. |
| `assembleRelease` | PASS. R8 and resource shrinking ran. |
| `assembleDebugAndroidTest` | PASS |
| `connectedDebugAndroidTest` | PASS. 29 passed, zero failures, errors or skips. Reported test duration 163.404 seconds. |

JUnit XML is in `app/build/test-results/testDebugUnitTest/`. Connected XML is in `app/build/outputs/androidTest-results/connected/debug/`. HTML is in `app/build/reports/androidTests/connected/debug/` and `app/build/reports/lint-results-debug.html`.

The lint warnings comprise six dependency version advisories, the redundant Sinhala application-name override and the adaptive icon resource version qualifier. App Bundle language splitting is disabled for in-app locale selection. Widget count strings use plurals. The release candidate still needs a runtime check of optimized code after authorized signing.

| APK under `app/build/outputs/apk/` | Phase 09 bytes | Phase 08 bytes | Change |
| --- | ---: | ---: | ---: |
| `debug/app-debug.apk` | 13,755,358 | 13,599,146 | +156,212 |
| `release/app-release-unsigned.apk` | 2,396,296 | 2,331,596 | +64,700 |
| `androidTest/debug/app-debug-androidTest.apk` | 1,184,683 | 1,216,080 | −31,397 |

The unsigned release APK is 12,603,704 bytes below the 15,000,000-byte limit. All three APKs were inspected for private documents, backups, reports, signing files and reference assets. No APK entry matched the private timetable by size and SHA-256. The app APKs report `com.unimate.app`, min SDK 26, target SDK 35, and the UniMate launcher activity. Their packaged permissions include notifications, biometrics, exact alarms, boot reception and AndroidX's internal receiver permission. Internet and broad storage permissions are absent.

## Manual verification still required before release

1. Use disposable fixtures on API 26, API 33 and API 34 as well as the API 35 test target. Verify launcher widget installation, resizing, multi-instance behavior, privacy mode and restart recovery on representative devices.
2. Test reminder permission denial, exact access revocation, force-stop, clock and timezone changes, Doze and reboot. Confirm reminders resume under the applicable Android rules and that ignored actions never create an absence.
3. Check secure device authentication, enrollment/cancellation, app lock timeouts, notification deep links, recent thumbnails and export pickers. Exercise backup save/share and restore with less storage and revoked file-provider access.
4. Run Sinhala and English with larger fonts, TalkBack, landscape and compact screens. Inspect the report renderer and document unsupported layouts or remaining English text.
5. Clear the release blockers in the checklist. Keep signing, final distribution and release tagging for Phase 10.

## Git handoff

The approved Phase 08 hash `2414e8afbc0e451b20e413be2562b8a8edb95908` is the live `origin/develop` tip and the local base of `feature/testing-optimization`. Phase 09 has verified build and test results with open acceptance work. The changes remain in the local working tree with an empty index. No Phase 09 commit or push was made. Historical PDF cleanup requires separate approval.

[Repository privacy audit and proposed remediation](PRIVACY-AUDIT.md) · [Release readiness checklist](RELEASE-READINESS.md)
