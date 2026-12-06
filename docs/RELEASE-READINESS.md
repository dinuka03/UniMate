# UniMate release readiness

Phase 09 covers verification of the unsigned release candidate. Permanent signing and distribution belong to Phase 10.

- [x] Phase 08 integrated into `develop`. Phase 09 work is on `feature/testing-optimization`.
- [x] Private timetable remains local, untracked and ignored. Confirm its blob is absent from the release branch ancestry and scan the APKs after the final build.
- [ ] Resolve the historical exposure under separate authorization and verify the affected remote branch, local checkpoints and relevant cached copies. [Privacy audit and remediation plan](PRIVACY-AUDIT.md)
- [x] Run all five Gradle verification tasks and the API 35 connected suite. Record exact artifact sizes. [QA verification](QA-VERIFICATION.md)
- [ ] Complete Sinhala localization and inspect compact, landscape, large-font and TalkBack layouts.
- [ ] Verify notification permission, exact and fallback alarms, Doze, timezone changes and reboot. Confirm that ignored questions preserve attendance.
- [ ] Verify widget installation, resizing, multiple instances, privacy mode and reboot on representative launchers.
- [ ] Exercise PIN, device authentication, backup and restore recovery, and PDF and CSV sharing using disposable records on supported device versions.
- [ ] Review remaining published advisories and lint findings before distribution.
- [ ] Measure and verify the permanently signed artifact in Phase 10 against the 15,000,000-byte release target.

Attendance Signature Tracking is scheduled separately for Phase 09.1.

## Acceptance matrix

PASS applies to the evidence described in each row. Open device coverage is recorded separately so fixture tests do not stand in for launcher, system or physical-device behavior.

| Check | Status | Evidence or remaining coverage |
| --- | --- | --- |
| Application startup | PASS | Debug app launched on API 35. |
| Timetable import | NOT VERIFIED | Private PDF parser output matched the acceptance counts. Full import, review and activation still need a device walkthrough. |
| Semester management | PASS | API 35 Room fixtures covered revisions, archives and retained schedules. |
| Calendar | PASS | API 35 fixtures exercised event and catalog storage and navigation. |
| Notifications | NOT VERIFIED | Scheduler and action fixtures passed. API 35 verified permission denial and immediate posting after grant. Real scheduled alarm delivery remains open. |
| Repeat reminders | NOT VERIFIED | Domain and database coverage passed. Device delivery, timing and cancellation remain open. |
| Reboot recovery | NOT VERIFIED | Database reopen fixture passed and all three widget bindings survived an API 35 reboot. Active Android alarm recovery remains open. |
| Attendance workflow | PASS | API 35 fixtures verified explicit responses, stale actions and authoritative outcomes. |
| Attendance corrections | PASS | API 35 fixtures preserved correction history and refreshed analytics. |
| Reports | PASS | Android Compose and export fixtures verified chart drilldown and confirmed totals. |
| Attendance calculator | PASS | Android Compose test verified changing the goal updates the forecast. |
| Low-attendance warnings | PASS | API 35 fixtures covered permission and quiet-hour gates, cooldown and persistent deduplication. Physical delivery remains open. |
| Widgets | NOT VERIFIED | All three providers pinned in the API 35 launcher. Refresh, resize, duplicate instances and privacy acceptance remain open. |
| Academic Planner | PASS | API 35 fixture verified edits keep a single Calendar entry and completion can be reopened. Complete UI walkthrough remains open. |
| Offline Assistant | PASS | Local query fixtures and an API 35 Compose test covered supported answers, empty data and chat clearing. |
| Backup and restore | PASS | API 35 isolated round trip and interrupted restore journal recovery passed. Storage picker and low-space scenarios remain open. |
| Backup encryption | PASS | Encrypted round-trip and authentication fixtures passed. |
| App PIN protection | NOT VERIFIED | JVM cooldown tests passed. Device unlock, timeout and deep link flows remain open. |
| Biometric authentication | NOT VERIFIED | Device enrollment, cancellation and fallback remain open. |
| PDF export | PASS | Native Android generated a one-page empty report and rendered a seven-page fixture with Sinhala data and English headings. |
| CSV export | PASS | Native fixture preserved Unicode and totals. JVM coverage includes formula protection. |
| Sinhala localization | FAIL | Android rendered representative Sinhala glyphs. English fallback remains in production workflows. |
| English localization | NOT VERIFIED | Representative English flows passed. Full English and system-language switching coverage remains open. |
| Dark mode | PASS | API 35 Compose navigation test kept Settings usable after changing appearance. |
| Accessibility | NOT VERIFIED | Compact six-tab navigation test passed. Sinhala Home at 130% font scale showed awkward tab wrapping. TalkBack, contrast and landscape acceptance remain open. |
| Database migrations | PASS | API 35 migrated populated historical Room schemas 1 through 5 to schema 6. |
| Offline operation | NOT VERIFIED | Debug startup was observed with mobile data and Wi-Fi disabled. Full offline workflows remain open. |
| APK size | PASS | Optimized unsigned release is 2,396,296 bytes against a 15,000,000-byte target. |
| Manifest permissions | PASS | Source components and packaged app permissions reviewed. |
| Private data exclusion | PASS | Original PDF remains ignored and local. Final APK inspection found no matching file or suspect entries. |
| Remote Git history privacy | FAIL | The original PDF remains reachable from the affected feature branch and local checkpoint history. |
