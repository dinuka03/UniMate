# UniMate release readiness

Phase 09 covers verification of the unsigned release candidate. Permanent signing and distribution belong to Phase 10.

- [x] Phase 08 integrated into `develop`. Phase 09 work is on `feature/testing-optimization`.
- [x] The original timetable is local, untracked and ignored. Its blob is absent from the Phase 09 branch ancestry.
- [ ] Resolve the historical exposure under separate authorization and verify the affected remote branch, local checkpoints and relevant cached copies. [Privacy audit and remediation plan](PRIVACY-AUDIT.md)
- [x] Run all six Gradle tasks on the completion build and record exact APK sizes. The API 35 suite passed 33 tests and the JVM suite passed 88. [QA verification](QA-VERIFICATION.md)
- [x] Scan the debug, unsigned release and instrumentation APKs for private or sensitive files.
- [x] Record cold and warm startup on the API 35 debug build while Gradle is idle.
- [ ] Investigate variable debug startup and benchmark the optimized release on a representative device.
- [ ] Complete Sinhala localization and inspect compact, landscape, large-font and TalkBack layouts.
- [x] Verify permission denial, immediate post after grant, exact and fallback alarm registration, and scheduled exact delivery during API 35 Doze.
- [x] Verify AVD time-zone reconciliation, exact alarm access revocation, alarm re-registration after reboot, and recovery after force-stop and relaunch.
- [ ] Verify timed inexact delivery and repeat timing on representative devices. Confirm ignored questions preserve attendance through the system notification flow.
- [x] Verify four bound widgets, including duplicate Next Lecture instances, privacy rendering, and binding recovery after an API 35 reboot.
- [ ] Complete widget sizing and lifecycle coverage on representative launchers.
- [x] Save and reopen a disposable backup through the API 35 document picker and verify the share chooser opens.
- [x] Verify PDF sharing and CSV save and sharing through Android on API 35.
- [ ] Complete biometric enrollment and authentication, constrained-storage and revoked-grant scenarios, and verify sharing on supported device versions.
- [ ] Review remaining published advisories and lint findings before distribution.
- [ ] Measure and verify the permanently signed artifact in Phase 10 against the 15,000,000-byte release target.

Attendance Signature Tracking is scheduled separately for Phase 09.1.

## Acceptance matrix

PASS applies to the evidence described in each row. Open device coverage is recorded separately so fixture tests do not stand in for launcher, system or physical-device behavior.

| Check | Status | Evidence or remaining coverage |
| --- | --- | --- |
| Application startup | PASS | Final API 35 debug build had median cold and warm launch times of 5,578 ms and 1,967 ms with Gradle idle. Optimized release performance acceptance remains open. |
| Timetable import | NOT VERIFIED | Private PDF parser output matched the acceptance counts. Full import, review and activation still need a device walkthrough. |
| Semester management | PASS | API 35 Room fixtures covered revisions, archives and retained schedules. |
| Calendar | PASS | API 35 fixtures exercised event and catalog storage and navigation. |
| Notifications | PARTIAL | API 35 verified permission denial, immediate posting after grant, inexact registration and scheduled exact delivery during deep Doze. Timed fallback delivery remains open. |
| Repeat reminders | NOT VERIFIED | Domain and database coverage passed. Device delivery, timing and cancellation remain open. |
| Reboot recovery | PASS | Four widget bindings survived an API 35 reboot. After launcher initialization Android reported the next inexact alarm before manual app launch. Representative-device delivery remains open. |
| Attendance workflow | PASS | API 35 fixtures verified explicit responses, stale actions and authoritative outcomes. |
| Attendance corrections | PASS | API 35 fixtures preserved correction history and refreshed analytics. |
| Reports | PASS | Android Compose and export fixtures verified chart drilldown and confirmed totals. |
| Attendance calculator | PASS | Android Compose test verified changing the goal updates the forecast. |
| Low-attendance warnings | PASS | API 35 fixtures covered permission and quiet-hour gates, cooldown and persistent deduplication. Physical delivery remains open. |
| Widgets | PARTIAL | API 35 verified four bindings, privacy, refresh control, reboot recovery, and Attendance Overview resizing and navigation. Broader launcher and size coverage remain open. |
| Academic Planner | PASS | API 35 fixture verified edits keep a single Calendar entry and completion can be reopened. Complete UI walkthrough remains open. |
| Offline Assistant | PASS | Local query fixtures and an API 35 Compose test covered supported answers, empty data and chat clearing. |
| Backup and restore | PASS | API 35 isolated round trip and interrupted restore journal recovery passed. Android's picker saved and reopened a disposable backup and UniMate validated it. Low-space and revoked-access cases remain open. |
| Backup encryption | PASS | Encrypted round-trip and authentication fixtures passed. |
| App PIN protection | PASS | API 35 verified immediate relock, wrong and correct PIN entry, secure window, and notification deep-link gating. JVM fixtures cover cooldown boundaries. Longer timeouts and other device versions remain open. |
| Biometric authentication | PARTIAL | API 35 verified device-credential unlock and cancellation. Biometric enrollment and fingerprint authentication remain open. |
| PDF export | PASS | Android generated and rendered the native fixtures. The Sinhala export screen opened the Android share chooser for a generated PDF after the picker registry fix. |
| CSV export | PASS | Native fixture preserved Unicode and totals. JVM coverage includes formula protection. Android saved a disposable CSV to Downloads and opened its share chooser. |
| Sinhala localization | PARTIAL | API 35 displayed the Sinhala Planner count and all six navigation labels. Home dates, reminder text and other workflows still contain English fallback. |
| English localization | NOT VERIFIED | Representative English flows passed. Full English and system-language switching coverage remains open. |
| Dark mode | PASS | API 35 Compose navigation test kept Settings usable after changing appearance. |
| Accessibility | PARTIAL | API 35 verified the portrait and landscape 130% layouts and sampled visible TalkBack focus. Default-scale Sinhala label wrapping, spoken announcements, contrast and broader form-factor coverage remain open. |
| Database migrations | PASS | API 35 migrated populated historical Room schemas 1 through 5 to schema 6. |
| Offline operation | NOT VERIFIED | Debug startup was observed with mobile data and Wi-Fi disabled. Full offline workflows remain open. |
| APK size | PASS | Optimized unsigned release is 2,404,440 bytes against a 15,000,000-byte target. |
| Manifest permissions | PASS | Source components and packaged app permissions reviewed. |
| Private data exclusion | PASS | Original PDF remains ignored and local. Final APK inspection found no matching file or suspect entries. |
| Remote Git history privacy | FAIL | The original PDF remains reachable from the affected feature branch and local checkpoint history. |
