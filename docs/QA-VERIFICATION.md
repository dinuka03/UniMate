# Phase 09 QA verification

## Phase 11-D.2 signed APK and phone backup acceptance

The replacement-signed v1.0.0 APK is 2,697,059 bytes. Its SHA-256 is `93F742F2B5F58ECB4EF272929D001FEC201520ED2F1583A98FCBA19B09C96EA2`. Signature schemes v2 and v3 passed with certificate SHA-256 `86856f9b28d5d582820ade0c47f26ce4108a83df7c603e755ae43ab7bb397151`. Alignment passed. The manifest reports `com.unimate.app`, version 1.0.0, code 11, minimum API 26 and target API 35. It omits Internet and network-state permissions. The private PDF and signing material are absent from the APK.

The exact signed APK installed on the disposable API 35 AVD `UniMatePhase11Api35`. With no default network, it cold-launched in 3,761 ms of Android activity time. Onboarding, Home, Timetable, Calendar, Records, Reports, More and Backup and restore opened. These are emulator smoke results. The physical phone was outside the test scope.

Both phone backup copies matched their source checksums. The plain backup passed Validate backup and Replace current data on the clean install. A fresh app export matched the source semester, timetable, attendance, signature, Calendar and Planner data and supported preferences. The test app was cleared before opening the encrypted backup. Acceptance evidence records only aggregate results.

The encrypted copy still matched its source SHA-256. On the clean API 35 test app, owner-local password entry reached a generic validation failure on retry. The UI gave no specific cause. Encrypted authentication, restore and record preservation remain unverified. Temporary backup copies were removed, and the disposable app storage was cleared while retaining the signed installation.

## Phase 11-D.1 final regression and v1.0.0 update

The candidate continues from `30af961` and uses version `1.0.0` with version code 11, package `com.unimate.app`, and Room schema 7. The connected run targets the disposable Phase 11 API 35 emulator with airplane mode on, Wi-Fi disabled, and no default network.

The `Schedule.kt` review found that Phase 11-C extracted the existing duplicate-session check for use by the review UI. It still compares included rules using the same normalized module code and ignores rule IDs. Validation order, date generation, and recurrence behavior are the same. The timetable fixtures exercise parsing, duplicate rejection, selected alternating-week anchors, group selection and activation.

The Phase 11-A through 11-C light and dark captures and the compact Sinhala checks are in the local `app/build/outputs/phase11a/`, `phase11b/`, and `phase11c/` evidence directories. The integrated regression checks the same production routes and data workflows. Physical-device acceptance, TalkBack speech, and same-signer update testing remain open.

Lint reports zero errors and 29 warnings. The warnings include six dependency-update notices, 13 plural-resource candidates, one redundant SDK qualifier, eight unused resources and one typography suggestion. There are four additional state-boxing informational findings. The Kotlin compiler retains the earlier always-true-condition warning in `SignatureRecordPanel.kt`.

The initial connected run passed 59 of 60 tests. The light-mode Calendar, Records and Reports test reached the signature status, then lost the clickable Records row after taking a screenshot. The second run passed 58 of 60 tests. The light-mode test passed, but the dark-mode case missed the attendance badge and the attendance-correction report timed out loading its initial summary. The Records test now locates the clickable row by both attendance and signature status, then reacquires it after the screenshot and verifies it is displayed before tapping. The production UI was unchanged.

| Gradle task | Result |
| --- | --- |
| `assembleDebug` | PASS |
| `testDebugUnitTest` | PASS, 94 tests and zero failures or skips |
| `lintDebug` | PASS, zero errors and 29 warnings |
| `assembleRelease` | PASS, R8 and resource shrinking completed |
| `assembleDebugAndroidTest` | PASS |
| `connectedDebugAndroidTest` | All 60 tests passed across the full runs and the successful three-test targeted retry. A single 60/60 run was unverified. |

The API 35 coverage includes six-destination compact navigation, 130% Sinhala layouts and Settings search, light and dark redesigned routes, import and validation navigation, independent lecture decisions, report calculations, reminder state and widget paths, migrations from schemas 1–6, encrypted and legacy backups, restore rollback and exports. Earlier QA supplies system biometric and PIN evidence. The run logs, first and second connected XML reports, and privacy scan are local under `app/build/outputs/phase11d1/`.

| APK | Exact size |
| --- | ---: |
| Debug | 13,510,531 bytes |
| Debug instrumentation | 1,469,149 bytes |
| Optimized unsigned v1.0.0 | 2,674,884 bytes |

The optimized APK is below 15,000,000 bytes. Its SHA-256 is `E9920E85E7B904CD9EF21C9FB716B204CE0BDD7DF4EC574ACE9B3C3B7E45E40F`. The release passed 16 KiB page alignment and manifest checks for code 11, version 1.0.0, package `com.unimate.app`, minimum API 26, target API 35 and absence of Internet and network-state permissions. All three APKs passed entry-name, PDF header and known private-PDF digest checks. Git index and ancestry scans passed. The signed v0.9.0 APK still matches its recorded SHA-256. The owner will sign separately to `release/1.0.0/UniMate.apk`. [Signing runbook](RELEASE-SIGNING.md#sign-and-verify-after-approval)

## Task 10-A.3 signed APK smoke test

On 14 December 2026 the owner-signed `release/UniMate.apk` installed on the existing API 35 emulator. The APK measured 2,672,371 bytes. Its file SHA-256 was `F58861F8B5E2A98F1B43A3780701945CB54C80B45A284578EC7EFC2ADBD8A5AE`.

APK signature schemes v2 and v3 verified with the expected permanent certificate. Alignment passed. The manifest reported `com.unimate.app`, version `0.9.0`, version code 10, minimum API 26 and target API 35, with no Internet permission. The 190 ZIP entries passed the private PDF and signing-material checks.

With Wi-Fi disabled and no default network, onboarding opened timetable import. Timetable, Calendar, attendance Records, signature Reports and report export screens opened. **Save backup** opened Android’s document picker. The smoke test cancelled the backup save and inspected the export screen. Relaunch returned to Home with onboarding complete. A clean offline cold launch reported 1,614 ms Android activity time. An earlier cold launch reported 1,840 ms with a transient System UI dialog. These are emulator observations. Physical-device startup and same-signer upgrade remain unverified.

## Task 09.2-D final regression and release readiness

Verification started from `7aff7f8` on `feature/final-acceptance` using the installed SDK, cached Gradle dependencies and the existing UniMate API 35 emulator. Tasks 09.2-A through 09.2-C supply the earlier manual acceptance evidence.

The first run failed `lintDebug` on two `LocalContextConfigurationRead` errors in the backup screen. Both the last successful backup timestamp and the restored backup preview now use the app’s locale from Compose’s `LocalConfiguration`. The rerun keeps the existing test suite intact.

The 20 lint warnings comprise six dependency version notices, 13 plural-resource candidates and one redundant API-level resource qualifier. The release build also reports a Kotlin warning about an always-true condition in the signature record panel. These findings remain for review before distribution.

The first connected run passed 46 of 48 tests. A Pixel Launcher “isn’t responding” dialog covered the document picker, and both timetable import tests timed out waiting for it. Both passed after the launcher restarted and release optimization finished. That run passed 47 of 48 tests. The attendance-correction test timed out while the report showed its initial loading indicator.

| Gradle task | Final result |
| --- | --- |
| `assembleDebug` | PASS |
| `testDebugUnitTest` | PASS. 93 tests, zero failures or skips. |
| `lintDebug` | PASS. Zero errors and 20 warnings. |
| `assembleRelease` | PASS |
| `assembleDebugAndroidTest` | PASS |
| `connectedDebugAndroidTest` | PASS. All 48 tests passed on the final rerun with zero failures or skips, including the attendance-correction and timetable import tests. |

The connected suite ran in airplane mode with Wi-Fi off and no Android default network. It covered timetable picker import and activation, rescheduling and cancellation, attendance corrections, signature reporting, reminder logic, language selection, storage grants and failures, encrypted backup and rollback, and native PDF and CSV exports. The earlier acceptance runs cover timed Android notifications, biometric prompts and manual workflows. The offline result applies to the exercised API 35 workflows.

Logs and network checks are under `app/build/outputs/phase092d-qa/`. JUnit XML is under `app/build/test-results/testDebugUnitTest/` and `app/build/outputs/androidTest-results/connected/debug/`.

### APK and privacy checks

| APK under `app/build/outputs/apk/` | Exact bytes |
| --- | ---: |
| `debug/app-debug.apk` | 13,976,162 |
| `release/app-release-unsigned.apk` | 2,649,880 |
| `androidTest/debug/app-debug-androidTest.apk` | 1,337,168 |

R8 optimization and resource shrinking produced an unsigned release APK 12,350,120 bytes below the 15,000,000-byte limit. The release manifest omits the Internet permission. All three APKs passed the PDF entry-name, header and size/SHA-256 scans. The original PDF remains ignored and untracked, and the full outgoing branch ancestry excludes its blob.

Historical GitHub PDF exposure remains open, including cached and commit access, pull-request references, forks, clones and local history. Outstanding device coverage includes other supported API levels, physical alarm timing, launcher and widget behavior, biometrics, constrained storage and document providers, accessibility and optimized release performance. [Release-readiness checklist](RELEASE-READINESS.md)

## Task 09.2-C timetable and compatibility acceptance

On 13 December 2026, 21 targeted JVM tests passed. The existing API 35 emulator passed six targeted Android tests in 48.148 seconds. The local log is `app/build/outputs/phase092c-qa/android.txt`. The Android tests used temporary synthetic documents and isolated Room databases.

- Android’s document picker opened a two-group PDF. Excluding G2 during review and activating the semester produced five Wednesday G1 meetings from 08:00 to 10:00. After an invalid PDF, manual entry and activation produced four Monday meetings. The JVM tests also covered image-only, encrypted, malformed and oversized PDFs.
- An anchored fortnightly rule produced three meetings two weeks apart. Changing the end time moved the reminder from 10:00 to 11:00. Moving the meeting to the next day updated Home, Calendar, Records and signature report data. The production reminder engine scheduled midnight rollover and then the new 14:00 end using a recording test platform.
- Cancellation removed the meeting from Home, signature report data and the reminder queue. Calendar retained the cancellation note. The prior attendance record, signature history and signed report row matched their original values after the changes.

Only API 35 was available. The debug, instrumentation and existing unsigned release APKs and feature ancestry passed the private PDF checks. Historical GitHub exposure remains open.

## Task 09.2-B notification, security and storage acceptance

On 13 December 2026, testing continued from `f8eb6f7` on `feature/final-acceptance` with the existing disposable UniMate API 35 emulator. The notification walkthrough used two synthetic occurrences and a two-minute repeat interval.

Android registered a nonzero-window wakeup with exact-alarm access denied. The lecture ended at 09:17:00 and its confirmation posted at 09:18:27. The first repeat posted at 09:21:57, about 3 minutes 30 seconds after the initial post. At that point the synthetic occurrence still had zero attendance responses and zero signature decisions. After attendance was confirmed, the second repeat posted at 09:25:27 with only the signature question. **Sign NO** completed the reminder after three deliveries and preserved the attended result.

With Android notification permission revoked before the 09:26 occurrence ended, it appeared in UniMate's Notification Center. The in-app availability answer saved successfully. The visit found zero system posts or delivery attempts for that occurrence.

Android Settings enrolled one synthetic fingerprint. The original build displayed an authentication-failure warning when the fingerprint prompt was cancelled. The fix leaves the app locked and keeps cancellation distinct from an authentication failure. The rebuilt debug APK returned to the locked screen cleanly, accepted the App PIN, and then unlocked using the enrolled fingerprint on a fresh prompt. Android's fingerprint service recorded one successful authentication.

With a temporary file occupying the app's private export directory path, sharing a backup and sharing a PDF report each displayed its storage error and stayed in UniMate. This exercised both share flows without consuming the emulator's storage.

Three targeted Android tests passed on the rebuilt APK. Android's proxy file descriptor returned `ENOSPC` through the document-save path. A separate shell recipient read a granted synthetic FileProvider export, then Android denied further reads after the grant was revoked. The restore fixture blocked the recovery destination and injected a SQLite replacement failure against an otherwise validated backup. Both failures preserved the previous snapshot, including attendance and signature history. The replacement failure retained a verified recovery copy and cleared the rollback journal.

The debug and instrumentation APKs and the feature ancestry passed the private PDF checks. Physical-device alarm timing, face and older Android authentication, whole-device storage exhaustion and broader document-provider coverage remain open. Raw evidence is under `app/build/outputs/phase092b-qa/`.

## Phase 09.1-E final regression

On 12 December 2026, regression continued from `136829d` on `feature/signature-tracking` using the existing `UniMatePhase09Api35` Android 15 emulator, JDK 21, Gradle 8.10.2 and Android build tools 35. The manual notification walkthrough used two synthetic lecture occurrences and a two-minute repeat interval.

| Task | Result |
| --- | --- |
| `assembleDebug` | PASS |
| `testDebugUnitTest` | PASS. 93 tests passed with zero failures, errors or skips. |
| `lintDebug` | PASS. 0 errors and 8 warnings. |
| `assembleRelease` | PASS. R8 and resource shrinking enabled. |
| `assembleDebugAndroidTest` | PASS |
| `connectedDebugAndroidTest` | PASS. 39 tests passed with zero failures, errors or skips. The connected XML reports 58.669 seconds of test time. |

JUnit XML is in `app/build/test-results/testDebugUnitTest/`. Connected XML is in `app/build/outputs/androidTest-results/connected/debug/`. Local logs and emulator captures are under `app/build/outputs/phase091e-qa/`.

| Workflow | Evidence |
| --- | --- |
| Lecture-end notification and independent answers | Android registered the exact alarm for 22:01 and posted the combined workflow's availability notification. The system notification opened the occurrence. Recording that the lecture took place and that the student attended left the signature unanswered. The 22:03 reminder asked only about the signature. Choosing **Sign NO** left attendance as attended, stored `NOT_SIGNED` and completed the reminder after two deliveries. |
| Repeat, cancellation and stale actions | The second notification opened the Sinhala confirmation. Recording lecturer cancellation completed the reminder after one delivery, with actual attendance unset and signature history empty for that occurrence. The Room and reminder-engine fixture covers repeat and snooze timing, stale delivery attempts, stale revisions and timetable replacement. |
| Signature reports and target calculator | API 35 Compose and JVM tests exercise separate reports, totals, target forecasts and eligibility. The compact Sinhala screen displayed one unsigned lecture and a 0% signature rate for the synthetic data. |
| Room upgrade | The Android fixture seeds each schema from 1 through 6, migrates it to 7, checks retained data and verifies that signature history starts empty. |
| Backup and restore | Android tests cover encrypted round trip, signature decisions and correction history, legacy backups and journals, invalid references, and interrupted restore recovery. |
| PDF and CSV export | Android fixtures verify report filters, counts, Unicode and optional notes, and open the generated PDFs in Android's native renderer. JVM coverage includes CSV formula protection. |
| English and Sinhala UI | The device walkthrough covered the English confirmation and Sinhala six-tab navigation, signature report and calculator at 320 dp and 130% font scale. Existing Compose tests cover compact navigation, language resources and the Sinhala export route. |
| Notification privacy | With notification details hidden, Android posted the second lecture notification with `SECRET` visibility, a generic Sinhala title and a single open-confirmation action. The notification omitted the synthetic lecture's title and time. |

The calculator's long future-lecture field label overlapped the save button at 320 dp and 130% font scale in Sinhala. Both languages use a shorter field label and retain the forecast explanation below it. A screenshot of the rebuilt debug APK confirmed separation between the label and the save button at the same size and font scale. The invalid-target resource explicitly marks its percent signs as literal in both languages, which removed the AAPT formatting warning.

### APKs

| APK under `app/build/outputs/apk/` | Exact bytes |
| --- | ---: |
| `debug/app-debug.apk` | 14,097,234 |
| `release/app-release-unsigned.apk` | 2,471,800 |
| `androidTest/debug/app-debug-androidTest.apk` | 1,282,614 |

The optimized unsigned release is 12,528,200 bytes below the 15,000,000-byte limit. All three APKs passed the ZIP entry-name, PDF header and private-PDF size/SHA-256 scan.

### Privacy and outstanding acceptance

The original PDF is local, ignored and untracked. The full outgoing commit ancestry excludes the private blob. On 12 December the live `feature/student-productivity` ref advertised `a08d3ca`, whose ancestry also excludes that blob. Prior exposure remains a release blocker pending verification of GitHub commit or cached access, pull-request references, forks, clones and local history. [Earlier privacy audit](PRIVACY-AUDIT.md)

Phase 08/09 acceptance remains open for full timetable import and review, representative-device alarm and widget behavior, biometric enrollment, constrained-storage and revoked-document-grant cases, broader English/Sinhala accessibility and localization, offline walkthroughs and optimized release performance. [Release-readiness checklist](RELEASE-READINESS.md)

## Phase 09 prioritized issue register

| Severity | Finding | Disposition |
| --- | --- | --- |
| Critical | The real private timetable previously appeared in a remote feature branch and local checkpoint refs. | Historical exposure remains a release blocker. See the Phase 09.1-E privacy recheck above. |
| High | Deeply nested backup JSON could reach the recursive Android parser. Unverified recovery writes could let restore proceed with no readable fallback. | Added strict UTF-8 decoding and a nesting limit before parsing, limited password arguments before PBKDF2, and verified both persisted recovery copies before replacing data. |
| High | PIN throttling used the wall clock. Changing the time could shorten the waiting period. | Uses persisted monotonic deadlines and a boot identifier. A reboot starts the current penalty again. The PIN still uses a salted PBKDF2 verifier. |
| High | A stale notification action could be accepted for a record already marked obsolete if its stamp and question returned. Restoring could also let a queued observer snapshot reconcile the previous dataset. | Stamped actions require the currently pending delivery. Restore invalidates pre-restore observer generations and reconciles the replacement before releasing the scheduler lock. |
| High | The Sinhala Export Reports route crashed while registering its Android document picker. The language override supplied a configuration context without the activity-result registry owner. | MainActivity supplies its registry owner explicitly to the localized composition. The regression opens the real export route after selecting Sinhala in app preferences. |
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
- The checkpoint's [Sinhala Home screen at 130% font scale](../app/build/outputs/phase09-qa/sinhala-font-scale-130-api35.png) showed awkward navigation wrapping and an English Planner count. The following build changed the compact navigation to two rows at 130% and the Planner count to a locale-aware plural. Its [Sinhala UI hierarchy](../app/build/outputs/phase09-qa/ui-check.xml) records six Sinhala navigation labels in two rows. The Planner row was below the visible content in that capture.
- With Android notification permission denied, tapping **Send test notification** displayed **Allow notifications first**. After granting permission on the disposable AVD, Android recorded UniMate's private test notification on the events channel. Settings displayed the inexact-delivery status with exact alarm access absent. This verifies the permission flow and immediate posting. Scheduled fallback delivery remains open.
- All three widgets were pinned through the actual launcher confirmation on the API 35 AVD. The Android app-widget service reported one bound instance of each provider before a real emulator reboot and again after launcher initialization. The [launcher capture](../app/build/outputs/phase09-qa/three-widgets-api35.png) shows Attendance Overview's empty state. Long-term updates, resize, multi-instance behavior within each provider, privacy mode and representative launcher coverage remain open.
- The private timetable check remains local. It matched 19 sessions, 11 module records, seven online sessions and four alternating rules. No extracted timetable rows are included in the evidence.
- On 11 December 2026, Android's create-document picker saved a 2,402-byte disposable backup into Downloads. The open-document picker reopened the file, and UniMate displayed the validated creation time and current and backup counts. The backup share sheet offered one file and was dismissed. These observations cover the Android picker and chooser integration. The isolated instrumentation fixture covers data replacement and interrupted recovery.
- After the localized registry fix, Sinhala Export Reports opened through Settings. The app generated a disposable PDF and Android's chooser displayed the PDF filename. The chooser was dismissed. [Original failure](../app/build/outputs/phase09-qa/resumed-localized-export-crash.txt) · [PDF share after the fix](../app/build/outputs/phase09-qa/resumed-fixed-pdf-sharesheet.xml)
- The final APK saved a 60-byte empty attendance CSV to Downloads through Android's create-document picker and displayed **Report saved**. Android's share chooser also displayed the generated CSV filename. The chooser was dismissed. [CSV save confirmation](../app/build/outputs/phase09-qa/resumed-final-csv-saved.xml) · [CSV share chooser](../app/build/outputs/phase09-qa/resumed-final-csv-sharesheet.xml)
- With a temporary device credential on the disposable AVD, the app saved a separate fixture PIN and relocked immediately on backgrounding. The notification deep link displayed the lock screen, an incorrect PIN produced the authentication error, and the correct PIN opened Notification Center. Android's window dump confirmed `FLAG_SECURE` on the activity. The app also opened Android's device-credential prompt. [Lock screen evidence](../app/build/outputs/phase09-qa/resumed-pin-deep-link.xml) · [Authenticated destination](../app/build/outputs/phase09-qa/resumed-pin-unlocked.xml)
- Cancelling Android's device-credential prompt left UniMate locked. A second request with the correct disposable device PIN unlocked the app and returned to Privacy and security. The test removed both temporary PINs. [Cancelled prompt](../app/build/outputs/phase09-qa/resumed-credential-cancelled.xml) · [Successful device credential](../app/build/outputs/phase09-qa/resumed-credential-result.xml)
- The completion APK repeated notification permission denial and immediate delivery after grant. With a synthetic empty-day morning summary due at 09:34, Android registered an inexact alarm with a nonzero delivery window. Granting exact alarm access registered a zero-window wakeup for 09:34 and a separate inexact backup for 09:35. [Inexact alarm](../app/build/outputs/phase09-qa/resumed-scheduled-inexact.txt) · [Exact and backup alarms](../app/build/outputs/phase09-qa/resumed-scheduled-exact.txt)
- Android reported deep Doze `IDLE` before the scheduled alarm and again when the `morning/2026-12-11` notification was observed at 09:34:04. The notification used the summaries channel. The inexact backup was scheduled for 09:35. [Doze delivery log](../app/build/outputs/phase09-qa/resumed-doze-delivery.txt)
- The Pixel Launcher accepted two Next Lecture widgets and one each of Today’s Timetable and Attendance Overview on the completion APK. The app-widget service reported four bound instances. The refresh control on Attendance Overview remained usable, and enabling widget privacy replaced the empty-state content in both visible providers with **Academic details hidden**. [Launcher bindings](../app/build/outputs/phase09-qa/resumed-widget-bindings.txt) · [Private widget capture](../app/build/outputs/phase09-qa/resumed-widget-hidden.png)
- At 130% font scale on the completion APK, all six Sinhala navigation labels were readable in two portrait rows and one landscape row. Scrolling Home exposed the localized Planner count `විවෘත අධ්‍යයන කාර්ය 0ක්` in both orientations. The same walkthrough exposed English fallback in the Home date and reminder panel. [Portrait Planner](../app/build/outputs/phase09-qa/resumed-sinhala-planner-count.png) · [Landscape Planner](../app/build/outputs/phase09-qa/resumed-sinhala-landscape-130.png)
- TalkBack enabled touch exploration and visibly focused the Notification Center back button in Sinhala on API 35. The headless AVD had audio disabled. The 100% portrait capture still shows a split Sinhala Timetable label in the single-row navigation. [TalkBack focus](../app/build/outputs/phase09-qa/resumed-talkback-app-focus.png) · [100% text-scale capture](../app/build/outputs/phase09-qa/resumed-talkback-unimate-focus.png)
- Changing the AVD time zone from Colombo to Kathmandu advanced the two alarm epochs by 15 minutes while preserving their intended local midnight and 00:01 times. The test restored the original time zone. [Time-zone reconciliation](../app/build/outputs/phase09-qa/resumed-alarm-timezone.txt)
- Revoking exact alarm access left the inexact backup registered. After a real AVD reboot, all four widget bindings survived and the app re-registered the next inexact wakeup before UniMate was opened manually. The first post-boot sample showed no app wakeup. The next sample, after launcher initialization, showed the registered alarm. [Revocation evidence](../app/build/outputs/phase09-qa/resumed-exact-revoked.txt) · [Post-boot alarm](../app/build/outputs/phase09-qa/resumed-reboot-delayed-alarm.txt) · [Post-boot widget bindings](../app/build/outputs/phase09-qa/resumed-widget-post-reboot.txt)
- Android removed the inexact wakeup after `am force-stop`. Launching the app again registered a wakeup for the same time. [Force-stop and relaunch evidence](../app/build/outputs/phase09-qa/resumed-force-stop-alarms.txt)
- After reboot, Today’s Timetable and Attendance Overview kept their privacy setting and rendered the hidden state in Sinhala. Pixel Launcher resized Attendance Overview from four columns to three, and tapping it opened Analytics. [Resized widget](../app/build/outputs/phase09-qa/resumed-widget-resized.png) · [Widget destination hierarchy](../app/build/outputs/phase09-qa/resumed-widget-attendance-opened.xml)

## Completion build and automated checks

On 11 December 2026, the six-task offline run finished successfully in 2 minutes 32 seconds using the installed Android SDK, the disposable API 35 AVD and its existing debug key. The run reused the JVM results from the preceding run on the same app source. The build used the AVD’s Android user directory and in-process Kotlin compilation after earlier Android SDK and Kotlin daemon configuration errors. [Final six-task Gradle log](../app/build/outputs/phase09-qa/resumed-six-task-verified.log)

| Task | Result |
| --- | --- |
| `assembleDebug` | PASS |
| `testDebugUnitTest` | PASS. 88 tests, zero failures, errors or skips. |
| `lintDebug` | PASS. 0 errors, 7 warnings and 4 informational findings. |
| `assembleRelease` | PASS. R8 and resource shrinking ran. |
| `assembleDebugAndroidTest` | PASS |
| `connectedDebugAndroidTest` | PASS. 33 tests, zero failures, errors or skips. |

The four added Android checks verify English and Sinhala Planner quantity resources, the two-row navigation layout with 48 dp minimum touch width at 320 dp and 130% text scale, routing for all five Sinhala Assistant suggestions, and the real Sinhala export route. The prior 29 instrumentation tests passed. During retries, the compact analytics legend test reached a loading state before its chart was available. The final version uses a stable fixture and waits for the attendance summary before asserting the chart and its drilldown. The existing live correction test retains its original assertions. The warnings comprise six dependency advisories and one adaptive-icon version qualifier. Four Compose state-boxing findings are informational. [Earlier successful 32-test run](../app/build/outputs/phase09-qa/resumed-six-task-final.log) · [Intermediate retry](../app/build/outputs/phase09-qa/resumed-six-task-acceptance.log)

| APK | Bytes |
| --- | ---: |
| Debug | 13,763,498 |
| Unsigned optimized release | 2,404,440 |
| Debug instrumentation | 1,255,928 |

The unsigned release is 12,595,560 bytes below the 15,000,000-byte limit. All three rebuilt APKs passed the entry-name and private-PDF size/SHA-256 scan. The app APKs declare min SDK 26 and target SDK 35, with Android notifications, biometrics, exact alarms, boot reception and an internal receiver permission. Internet and broad storage permissions are absent. [Packaged manifest and artifact scan](../app/build/outputs/phase09-qa/resumed-apk-audit-localized-picker.txt)

## Checkpoint build and automated checks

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
2. Repeat the API 35 alarm checks on representative devices. Measure timed fallback and repeats, and confirm ignored system notifications preserve attendance.
3. Complete biometric enrollment and authentication, longer app lock timeouts, and recent-task thumbnail inspection on representative devices. Exercise backup save/share and restore with less storage and revoked file-provider access.
4. Run Sinhala and English with larger fonts, TalkBack, landscape and compact screens. Inspect the report renderer and document unsupported layouts or remaining English text.
5. Clear the release blockers in the checklist. Keep signing, final distribution and release tagging for Phase 10.

## Git handoff

The approved Phase 08 hash `2414e8afbc0e451b20e413be2562b8a8edb95908` is the live `origin/develop` tip and the local base of `feature/testing-optimization`. The accepted verification milestone is preserved in local checkpoint `4d042e4524ee89073acd643dc2af56f929ac621b`. Historical PDF cleanup requires separate approval.

## Startup investigation

Activity startup waits for settings before dismissing the splash screen and gates access to data on completion of restore recovery. Restore journal recovery, widget observation, legacy attendance reconciliation and reminder observation run in the application's IO scope. PIN preference state is read before unlocking the activity. The previous single cold observations overlapped host compilation and emulator system ANRs, so they do not isolate an application bottleneck. Keep the recovery and authentication gates until controlled measurements identify where time is spent.

On 11 December 2026, the previously verified debug APK was sampled on the disposable API 35 AVD before starting Gradle. `am start -S -W` reported three `COLD` launches. Back followed by `am start -W` reported three `WARM` launches. The only other Java process increased by about 0.06 CPU seconds over the sampling interval. These are activity launch times from Android's `TotalTime` field. [Raw startup log](../app/build/outputs/phase09-qa/resumed-startup-baseline.txt)

| Launch state | Samples (ms) | Median (ms) |
| --- | --- | --- |
| Cold | 4,811, 16,159, 14,530 | 14,530 |
| Warm | 1,662, 6,420, 2,364 | 2,364 |

The debug APK from the successful 32-test run was measured after onboarding, with the empty Home screen as its launch destination. The idle Gradle daemon used about 0.11 CPU seconds during this set. [Pre-picker-fix startup log](../app/build/outputs/phase09-qa/resumed-startup-final.txt)

| Launch state | Samples (ms) | Median (ms) |
| --- | --- | --- |
| Cold | 3,492, 3,243, 3,861 | 3,492 |
| Warm | 1,663, 1,771, 2,306 | 1,771 |

The final debug APK was sampled after the 33-test run completed and after onboarding. The idle Gradle daemon used 0.25 CPU seconds during the measurement. [Final startup log](../app/build/outputs/phase09-qa/resumed-startup-localized-picker.txt)

| Launch state | Samples (ms) | Median (ms) |
| --- | --- | --- |
| Cold | 6,719, 4,752, 5,578 | 5,578 |
| Warm | 1,696, 1,967, 2,153 | 1,967 |

The wider variation across these API 35 emulator runs remains unexplained. Production and optimized-release startup remain unmeasured.

[Repository privacy audit and proposed remediation](PRIVACY-AUDIT.md) · [Release readiness checklist](RELEASE-READINESS.md)
