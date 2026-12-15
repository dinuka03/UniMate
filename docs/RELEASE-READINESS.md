# UniMate release readiness

## v1.0.0 personal update

Version 1.0.0 uses version code 11, package `com.unimate.app` and Room schema 7. [Phase 11-D.1 regression](QA-VERIFICATION.md#phase-11-d1-final-regression-and-v100-update)

- [x] Verify 94 JVM tests, zero lint errors, and all 60 offline API 35 cases across full runs and targeted retries. The final targeted run passed all three selected cases. A single clean full connected run remains unverified.
- [x] Verify the optimized unsigned APK at 2,674,884 bytes against the 15,000,000-byte limit. Alignment, version metadata, offline permissions and the private-file scan passed. The signed v0.9.0 APK retained its verified checksum.
- [x] Verify the replacement-signed `release/1.0.0/UniMate.apk` at 2,697,059 bytes and smoke-test it offline on the designated API 35 emulator. [Signed APK QA](QA-VERIFICATION.md#phase-11-d2-signed-apk-and-phone-backup-acceptance)
- [x] Restore the plain phone backup independently on a clean signed install and compare an app re-export against the source.
- [ ] Resolve the encrypted backup validation failure and verify an independent restore. The copy matches the original checksum. The plain backup is the verified recovery route. Keep the phone migration on hold while encrypted acceptance is required.
- [ ] Authorize and complete the physical-phone clean installation and restore separately. The signing certificate differs from v0.9.0 and Android will reject an in-place update. [Signing runbook](RELEASE-SIGNING.md)
- [ ] Complete representative-device acceptance, including supported Android versions, TalkBack speech and contrast, alarm timing, launchers and widgets, biometric hardware, low storage, and third-party storage providers.
- [ ] Verify historical GitHub PDF exposure remediation and the independent physical-media key recovery copy.

## Prior acceptance and signing

- [x] Phase 08, Phase 09 and approved Phase 09.1 commit `b7b6092` integrated into `develop`. Task 09.2 acceptance runs on `feature/final-acceptance`.
- [x] The original timetable is local, untracked and ignored. Its blob is absent from the outgoing `feature/final-acceptance` ancestry.
- [ ] Verify remediation of the historical GitHub exposure, including relevant commit and cached access, forks, clones and local history. The live productivity branch now points to the audited clean tip. [Earlier privacy audit and remediation plan](PRIVACY-AUDIT.md)
- [x] Run all six Gradle tasks on the Phase 09.1 completion build and record exact APK sizes. [Phase 09.1-E QA verification](QA-VERIFICATION.md#phase-091-e-final-regression)
- [x] Pass all six Task 09.2-D regression checks with 93 JVM tests, 48 offline API 35 tests, zero lint errors and 20 lint warnings. [Task 09.2-D QA](QA-VERIFICATION.md#task-092-d-final-regression-and-release-readiness)
- [x] Fast-forward `develop` to approved commit `4cf1f4d` for development integration.
- [x] Scan the debug, unsigned release and instrumentation APKs for private or sensitive files.
- [x] Record cold and warm startup on the API 35 debug build while Gradle is idle.
- [ ] Investigate variable debug startup and benchmark the optimized release on a representative device.
- [x] Inspect compact portrait and landscape navigation in Sinhala at 100% and 130% font scale and verify the app language controls. [Localization inventory](SINHALA-LOCALIZATION-INVENTORY.md)
- [x] Run Task 09.2-A targeted checks on the existing API 35 emulator. The JVM selection passed 18 tests and the Android selection passed 19 tests.
- [ ] Complete broader form-factor, TalkBack speech and whole-app contrast acceptance.
- [x] Verify permission denial, immediate post after grant, exact and fallback alarm registration, and scheduled exact delivery during API 35 Doze.
- [x] Verify AVD time-zone reconciliation, exact alarm access revocation, alarm re-registration after reboot, and recovery after force-stop and relaunch.
- [x] Verify timed inexact delivery, ignored and signature-only repeats, and in-app confirmation with Android notifications denied on API 35. [Task 09.2-B QA](QA-VERIFICATION.md#task-092-b-notification-security-and-storage-acceptance)
- [ ] Measure inexact delivery and repeat timing on representative physical devices.
- [x] Verify four bound widgets, including duplicate Next Lecture instances, privacy rendering, and binding recovery after an API 35 reboot.
- [ ] Complete widget sizing and lifecycle coverage on representative launchers.
- [x] Save and reopen a disposable backup through the API 35 document picker and verify the share chooser opens.
- [x] Verify PDF sharing and CSV save and sharing through Android on API 35.
- [x] Verify fingerprint enrollment and unlock, prompt cancellation, and App PIN fallback on API 35.
- [x] Verify simulated no-space writes, actual export grant revocation, failed backup/report sharing and restore rollback on API 35.
- [x] Verify timetable import, group review, semester activation, manual fallback, timetable edits and history preservation on API 35. [Task 09.2-C QA](QA-VERIFICATION.md#task-092-c-timetable-and-compatibility-acceptance)
- [ ] Exercise the full workflow on other supported Android versions and representative physical devices.
- [ ] Verify biometric behavior, whole-device low storage and third-party document-provider grants on representative devices and Android versions.
- [x] Review the 20 Task 09.2-D lint warnings. Six are repeated Lifecycle dependency update notices, 13 concern quantity wording and one concerns an API 26 icon qualifier at minimum API 26. None reports a signing vulnerability or a platform compatibility failure. [AndroidX Lifecycle release notes](https://developer.android.com/jetpack/androidx/releases/lifecycle)
- [ ] Complete the remaining transitive dependency advisory review before distribution.
- [x] Prepare credential-free release signing and a data-preserving upgrade test plan. [Signing runbook](RELEASE-SIGNING.md)
- [x] Owner generated and verified the permanent release key and local recovery copy.
- [ ] Store and verify a separate physical-media recovery copy.
- [x] Task 10-A.3 `assembleRelease` passed. The optimized unsigned APK is 2,649,880 bytes and passed alignment, package, offline permission and private PDF checks.
- [x] Verify the signed APK and offline smoke test on API 35. [Signed APK QA](QA-VERIFICATION.md#task-10-a3-signed-apk-smoke-test)
- [ ] Verify a same-signer upgrade and representative-device release startup.
- [x] Measure and verify the permanently signed personal-use APK at 2,672,371 bytes against the 15,000,000-byte target.

Phase 08 and Phase 09 release acceptance remains open. The matrix includes results from Tasks 09.2-A through 09.2-D and tracks the outstanding device and workflow coverage.

## Acceptance matrix

PASS means the named requirement was demonstrated within the stated scope. FAIL records an observed unmet requirement. PARTIAL records a mix of verified and unverified coverage. NOT VERIFIED and OPEN identify missing evidence or an unresolved release gate. The final regression has zero failed checks. The QA report records the initial lint failures and connected test timeouts.

| Check | Status | Evidence or remaining coverage |
| --- | --- | --- |
| Application startup | PASS | The Phase 09 API 35 debug build had median cold and warm launch times of 5,578 ms and 1,967 ms with Gradle idle. Optimized release performance acceptance remains open. |
| Timetable import | PASS | API 35 verified Android picker import, group review, semester activation and manual fallback with synthetic documents. [Task 09.2-C QA](QA-VERIFICATION.md#task-092-c-timetable-and-compatibility-acceptance) |
| Semester management | PASS | API 35 fixtures covered alternating weeks, revisions, archives and retained schedules. After an edit, move and cancellation, the previous attendance record, signature history and signed report row matched their original values. |
| Android version compatibility | PARTIAL | Only the API 35 emulator and image were available for Task 09.2-C. Other supported API levels still require device verification. |
| Calendar | PASS | API 35 fixtures exercised event and catalog storage and navigation. |
| Notifications | PARTIAL | API 35 delivered a scheduled lecture-end prompt 87 seconds late with exact alarms denied. With posting permission revoked, the next lecture could be answered in the Notification Center. Earlier QA covered exact Doze delivery and secret notifications. Physical-device coverage remains open. |
| Repeat reminders | PARTIAL | API 35 delivered two inexact repeats about 3 minutes 30 seconds apart on a two-minute schedule. Ignoring the first prompt left both decisions unset. The signature-only answer preserved attendance. Representative-device timing remains open. |
| Reboot recovery | PASS | Four widget bindings survived an API 35 reboot. After launcher initialization Android reported the next inexact alarm before manual app launch. Representative-device delivery remains open. |
| Attendance workflow | PASS | API 35 fixtures verified explicit responses, stale actions and authoritative outcomes. |
| Attendance corrections | PASS | API 35 fixtures preserved correction history and refreshed analytics. |
| Reports | PASS | Android Compose and export fixtures verified chart drilldown and confirmed totals. |
| Attendance calculator | PASS | Android Compose test verified changing the goal updates the forecast. |
| Signature reporting and targets | PASS | API 35 Compose and domain tests verified separate attendance and signature statistics and target forecasts. |
| Low-attendance warnings | PASS | API 35 fixtures covered permission and quiet-hour gates, cooldown and persistent deduplication. Physical delivery remains open. |
| Widgets | PARTIAL | API 35 verified four bindings, privacy, refresh control, reboot recovery, and Attendance Overview resizing and navigation. Broader launcher and size coverage remain open. |
| Academic Planner | PASS | API 35 fixture verified edits keep a single Calendar entry and completion can be reopened. Complete UI walkthrough remains open. |
| Offline Assistant | PASS | Local query fixtures and an API 35 Compose test covered supported answers, empty data and chat clearing. |
| Backup and restore | PASS | API 35 covered picker round trip, interrupted journal recovery, simulated `ENOSPC`, blocked recovery writes and injected replacement rollback. Rollback preserved the existing attendance and signature history. |
| Transfer failures and file grants | PASS | API 35 displayed errors for backup and PDF shares with an unavailable destination. Android denied reads after revocation of a synthetic export grant. Whole-device low storage and broader provider coverage remain open. |
| Backup encryption and compatibility | PASS | API 35 encrypted round-trip and authentication fixtures preserved signatures and corrections. Legacy backups and recovery journals restored without inferred signatures. |
| App PIN protection | PASS | API 35 verified immediate relock, wrong and correct PIN entry, secure window, and notification deep-link gating. JVM fixtures cover cooldown boundaries. Longer timeouts and other device versions remain open. |
| Biometric authentication | PARTIAL | API 35 verified fingerprint enrollment and unlock. Cancellation kept the app locked and the App PIN then unlocked it. Earlier QA exercised device credentials. Face and older Android coverage remain open. |
| PDF export | PASS | Android generated and rendered native fixtures, including signature reports. Phase 09 opened the Android share chooser from the Sinhala export screen. |
| CSV export | PASS | Native fixtures preserved Unicode, signature filters, counts and optional notes. JVM coverage includes formula protection. Phase 09 saved a disposable CSV to Downloads and opened its share chooser. |
| Sinhala localization | PARTIAL | Task 09.2-A localized remaining inventoried screen labels, dates, reason choices and reminder text. API 35 covered the compact portrait and landscape navigation. Parser diagnostics, platform UI and broader device coverage remain open. |
| English and system language | PASS | On API 35, System followed the device's English-to-Sinhala change, then explicit English and Sinhala overrides applied while the device language stayed Sinhala. Targeted tests also covered formatted dates. |
| Dark mode | PASS | API 35 Compose navigation test kept Settings usable after changing appearance. |
| Accessibility | PARTIAL | Task 09.2-A verified six labeled navigation controls in compact portrait and landscape at 100% and 130%, grouped checkbox and switch labels, measured sampled contrast, and observed TalkBack navigation and focus on the Sinhala Reports heading. Broader form factors, spoken announcements and full contrast coverage remain open. |
| Database migrations | PASS | API 35 migrated populated historical Room schemas 1–6 to schema 7. Existing records survived without inferred signatures. |
| Offline operation | PASS | All 48 connected tests passed with airplane mode enabled, Wi-Fi disabled and no default network on API 35. Broader manual offline walkthroughs remain unverified. |
| APK size | PASS | The signed v0.9.0 APK is 2,672,371 bytes against a 15,000,000-byte target. The signed v1.0.0 size check follows owner signing. |
| Manifest permissions | PASS | Source components and packaged app permissions reviewed. |
| Private data exclusion | PASS | Original PDF remains ignored and local. Final APK inspection found no matching file or suspect entries. |
| Remote Git history privacy | OPEN | The earlier exposed branch now advertises a clean tip. Historical GitHub access, cached copies, forks and clones still require verification. |
