# Sinhala localization inventory

## Task 09.2-A

The acceptance pass adds 349 paired English and Sinhala resources and reuses existing translated labels. Changes cover timetable and semester entry, attendance history and reasons, reminders and Android notification text, reports and targets, Planner, export controls, backup summaries, and privacy settings. Date labels and report percentages follow the effective app language. Imported module codes and titles, semester names, user notes and other saved content retain their original text.

Primary navigation measures translated label widths before choosing its row count. On the API 35 emulator at 320 × 708 dp, all six Sinhala labels fit in two rows at 100% and 130% font scale. At 708 × 320 dp they fit in one row at both scales. Checkbox and reminder switch labels share their control's accessibility focus. In the comparison chart, the dark-theme marker fill alone had 1.36:1 contrast against the green bar. The marker now has an outline with 10.80:1 contrast against that bar. Sampled header and primary button text pairs measured 5.28:1 or higher.

Using Android Settings, the emulator system language was switched from English to Sinhala while UniMate was set to System. UniMate followed the device locale. Selecting English then changed UniMate back to English while the device stayed in Sinhala. Selecting Sinhala restored the Sinhala screen. The Sinhala Timetable retained the original English module title, code and user note from a synthetic fixture. TalkBack activated Reports and displayed its focus indicator on the Sinhala heading.

The debug build passed 18 targeted JVM tests and 19 targeted Android tests with zero failures or skips. The Android selection includes added regression checks for Sinhala navigation at default font scale and date formatting under explicit English, explicit Sinhala and inherited system locales. Evidence is under `app/build/outputs/phase092a-qa/`.

Stable backup and CSV identifiers and the existing English PDF headings remain part of their output formats. Some parser diagnostics and Android-owned interface text can follow their own language. Native screen-reader speech, physical devices, other font scales and a whole-app contrast audit remain open.

The sections below preserve the historical source walkthrough that informed this pass. The [release-readiness checklist](RELEASE-READINESS.md) records current acceptance.

## Earlier inventory

English and Sinhala resource keys match. Static scanning identified the source lines below as remaining potential interface literals and templates. This inventory includes some intentionally English PDF headings, assistant input aliases, technical values and runtime formatting, so each item needs review before translation. Dynamic string composition and Android system UI also require device review.

The inventory is a checkpoint from before the resumed localization pass. The paired `qa_workflow_strings.xml` resources now cover 81 labels and messages across attendance, notifications, reports, calculator, timetable and productivity. Dynamic messages, descriptions and formatted values still need a workflow-by-workflow review. Academic names, course codes and student-entered content retain their saved text.

The completion pass moves the Home Planner count to English and Sinhala quantity resources and localizes Home task labels, the Assistant suggestions, link buttons and load errors, and the widget setup screen. Remaining English includes Planner form and detail text, notification settings and bodies, application and transfer errors, and some dynamic Settings and report labels. Native PDF output supports Sinhala data and uses English report headings.

## app/src/main/java/com/unimate/app/feature/attendance/RecordsScreen.kt

~~~text
109 reason?.let { SupportingText("${if(it.cancellation) "Cancellation" else "Actual absence"} reason · ${it.code?.label ?: "Unspecified"}") }
111 OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search attendance") }, singleLine = true)
176 if (future.isNotEmpty()) item { SectionHeader("Upcoming scheduled sessions") }
185 SupportingText("${friendlyDate(record.day)} · ${record.slot.start}–${record.slot.end}")
186 SupportingText("${record.term} · ${record.slot.kind} · ${record.slot.mode}")
195 decision.status?.let { AttendanceBadge(it) } ?: SupportingText("Scheduled")
270 PrimaryButton("Yes", { if (question == Question.Actual) confirm = Reply.Yes else save(Reply.Yes) }, enabled = !busy)
271 SecondaryButton("No", { save(Reply.No) }, enabled = !busy)
274 PrimaryButton("Save reason", {
281 SectionHeader("Edit record")
291 if (permitted.isEmpty()) SupportingText("Complete the current question to add a response.")
297 PrimaryButton("Review change", {confirm=Reply.Reason}, enabled=!busy && (!reasonRequired || rawReason!=null))
298 SecondaryButton("Close editor", {correction=null})
302 if (history.isNotEmpty()) SectionHeader("Response and correction history")
307 SupportingText("${revision.slot.day} · ${revision.slot.start}–${revision.slot.end}")
355 OutlinedTextField(note, { change(it.take(1000)) }, Modifier.fillMaxWidth(), label = {Text("Optional note")})
~~~

## app/src/main/java/com/unimate/app/feature/productivity/Assistant.kt

~~~text
38 return AssistantAnswer(text("UniMate Assistant can look up local records. Use the Planner, Calendar or Records to make changes.",
69 ?: if (holidays.none { it.details.startDate.year == today.year }) text("Public holiday coverage for ${today.year} is unavailable locally.", "${today.year} සඳහා දේශීය රජයේ නිවාඩු දත්ත නැත.")
70 else text("No matching public holiday is recorded in the local Calendar.", "දින දර්ශනයේ ගැළපෙන රජයේ නිවාඩුවක් සටහන් කර නැත."), AssistantLink.Calendar)
82 }.ifBlank { text("No upcoming examinations are recorded for the active semester or unassigned events.", "ඉදිරියේ පැවැත්වෙන විභාග කිසිවක් සටහන් කර නැත.") },
96 }.ifBlank { text("No matching open academic tasks in the current semester or unassigned tasks.", "ගැළපෙන විවෘත අධ්‍යයන කාර්ය නැත.") }, AssistantLink.Planner)
103 .ifBlank { text("No matching events in the local Calendar.", "දින දර්ශනයේ ගැළපෙන සිදුවීම් නැත.") }, AssistantLink.Calendar)
109 if (data.active == null) return AssistantAnswer(text("Select an active semester to view its attendance.", "පැමිණීම බැලීමට සක්‍රිය අධ්‍යයන වාරයක් තෝරන්න."), attendanceLink)
110 if (rows.isEmpty()) return AssistantAnswer(text("Attendance records are unavailable for the active semester.", "සක්‍රිය වාරයට පැමිණීමේ වාර්තා නැත."), attendanceLink)
118 fun choices() = AssistantAnswer(text("Which module? Include its code or full title.\n", "කුමන විෂයද? විෂය කේතය හෝ සම්පූර්ණ නම ඇතුළත් කරන්න.\n") +
123 ?: return AssistantAnswer(text("No upcoming applicable lecture is recorded.", "ගැළපෙන ඉදිරි දේශනයක් සටහන් කර නැත."), timetableLink)
129 if (askedTarget != null && askedTarget !in 0.01..100.0) return AssistantAnswer(text("Choose a target between 0.01% and 100%.", "0.01% සහ 100% අතර ඉලක්කයක් තෝරන්න."))
133 if (plan.confirmed == 0L && plan.remaining == 0) return AssistantAnswer(text("${subject.label} has no usable attendance data.", "${subject.label} සඳහා භාවිත කළ හැකි පැමිණීමේ දත්ත නැත."), attendanceLink)
138 if (missed > plan.remaining) text("Only ${plan.remaining} eligible lectures remain.", "සුදුසු දේශන ${plan.remaining}ක් පමණක් ඉතිරිව ඇත.")
139 else text("Missing $missed and attending the rest gives ${percent(plan.projection(plan.remaining - missed, missed))}.",
141 } else if (!plan.achievable) text("The target is beyond the current timetable forecast.", "වත්මන් කාලසටහන අනුව ඉලක්කය ළඟා කර ගත නොහැක.")
142 else text("Attend at least ${plan.required} of ${plan.remaining} remaining lectures. You can miss up to ${plan.canMiss}.",
145 if ((plan.canMiss ?: -1) >= 1) text("Yes, if you attend enough remaining lectures. ", "ඔව්, ඉතිරි දේශන ප්‍රමාණවත් ගණනකට සහභාගි වුවහොත්. ")
146 else text("Missing the next lecture would leave the target out of reach on this timetable. ", "ඊළඟ දේශනය මඟහැරියහොත් මෙම කාලසටහන අනුව ඉලක්කය ළඟා කර ගත නොහැක. ")
148 val reachNow = if ("reach" in input) plan.consecutive?.let { text(" Consecutive attendances needed to reach the target: $it.", " ඉලක්කයට අඛණ්ඩව සහභාගි විය යුතු දේශන ගණන $it.") }
149 ?: text(" The current confirmed absences prevent reaching this percentage.", " තහවුරු කළ නොපැමිණීම් නිසා මෙම ප්‍රතිශතයට ළඟා විය නොහැක.") else ""
150 val assumption = text("Based on ${counts.attended} attended, ${counts.absent} absent and ${plan.remaining} eligible future lectures. " +
154 return AssistantAnswer("${subject.label} · ${text("target", "ඉලක්කය")} ${percent(target / 100.0)}\n$decision$scenario$reachNow\n$assumption", attendanceLink)
161 .ifBlank { if (known.isEmpty()) text("Confirmed module attendance is unavailable.", "විෂය අනුව තහවුරු කළ පැමිණීම ලබා ගත නොහැක.") else text("No confirmed module attendance is below its target.", "තහවුරු කළ කිසිදු විෂයක පැමිණීම ඉලක්කයට පහළින් නැත.") },
167 val rate = totals.percentage?.let { percent(it) } ?: text("Unavailable", "ලබා ගත නොහැක")
168 val heading = text("Confirmed attendance", "තහවුරු කළ පැමිණීම")
169 val counts = text("${totals.attended} attended · ${totals.absent} absent · ${totals.pending} pending confirmations",
171 return AssistantAnswer("${selected?.label ?: data.active.name}\n$heading · $rate\n$counts", attendanceLink)
174 if (data.active == null) return AssistantAnswer(text("No active semester. Select or import a timetable first.", "සක්‍රිය අධ්‍යයන වාරයක් නැත. පළමුව කාලසටහනක් තෝරන්න හෝ ආනයනය කරන්න."), timetableLink)
175 if (data.lectures.none { it.row.semesterId == data.active.id }) return AssistantAnswer(text("The active semester has no imported lectures.", "සක්‍රිය වාරයට ආනයනය කළ දේශන නැත."), timetableLink)
182 }.ifBlank { text("No matching applicable lectures in the saved timetable.", "සුරැකි කාලසටහනේ ගැළපෙන දේශන නැත.") }, timetableLink)
184 return AssistantAnswer(text("I can answer questions from your saved timetable, attendance, academic tasks and Calendar. Try “What is my next lecture?” or “Which tasks are overdue?”",
~~~

## app/src/main/java/com/unimate/app/feature/productivity/Planner.kt

~~~text
88 Text("${scoped.count { it.task?.status == TaskStatus.Completed }} of ${scoped.size} tasks completed",
113 Text("${event.due.toLocalDate()} · ${event.due.toLocalTime()} · ${event.taskStatus(taskNow(terms, event.details.semesterId, now))?.label()}")
159 Text("Starts ${event.details.startDate}${event.details.startTime?.let { " at $it" }.orEmpty()}")
160 Text("Due ${event.due.toLocalDate()} at ${event.due.toLocalTime()}")
161 Text("${event.taskStatus(taskNow(terms, event.details.semesterId, Instant.now()))?.label()} · ${task.priority.name} priority")
165 if (task.notes.isNotBlank()) Text("Notes · ${task.notes}")
166 if (task.reminderOffsets.isNotEmpty()) Text("Reminders · ${task.reminderOffsets.joinToString()} minutes before due")
167 task.completedAt?.let { Text("Completed ${taskNow(terms, event.details.semesterId, Instant.ofEpochMilli(it)).toLocalDate()}") }
177 text = { Text("Its Calendar entry and scheduled reminders will be removed.") },
242 label = { Text("Reminder offsets in minutes") }, supportingText = { Text("Separate custom offsets with commas. Leave blank for none.") })
249 error = "Enter a title and a due time after the start."
251 error = "Use up to 10 offsets between 0 and 525600 minutes."
261 error = "Could not save the task."
282 OutlinedButton(onClick = { expanded = true }) { Text("$label · ${text(current)}") }
~~~

## app/src/main/java/com/unimate/app/feature/productivity/ProductivityScreens.kt

~~~text
55 ?: AssistantAnswer("Local records are temporarily unavailable.")
59 messages = (messages + (query to AssistantAnswer("Could not read local records."))).takeLast(40)
96 TextButton(onClick = { navigate(link) }) { Text("Open ${link.name}") }
123 SettingsRow("Upcoming exam · ${it.details.title}", it.details.startDate.toString(), R.drawable.ic_exam) { openTask(it.id) }
126 SettingsRow("Next assignment · ${it.details.title}", it.due.toLocalDate().toString(), R.drawable.ic_assignment) { openTask(it.id) }
128 SettingsRow("Academic Planner", tasks?.let { "${open.size} open academic tasks" }, R.drawable.ic_calendar) { showPlanner(TaskView.Open) }
129 SettingsRow("UniMate Assistant", icon = R.drawable.ic_unimate_brand, onClick = assistant)
139 Text("Add a UniMate widget from your launcher’s widget picker or use Add when your launcher supports it.")
157 Text("Tap the refresh icon to request updated information. Automatic updates depend on Android and your launcher.")
~~~

## app/src/main/java/com/unimate/app/feature/productivity/StudentWidgets.kt

~~~text
98 WidgetText("${term.name} · $percentage",
~~~

## app/src/main/java/com/unimate/app/feature/reminder/AndroidReminders.kt

~~~text
181 fun test(): Boolean = post(Candidate("test", ReminderKind.Event,
~~~

## app/src/main/java/com/unimate/app/feature/reminder/ReminderScreens.kt

~~~text
63 message = "Could not save notification settings."
71 message = "This Android settings screen is unavailable."
76 SectionHeader("Delivery")
80 SecondaryButton("Allow notifications", { request.launch(Manifest.permission.POST_NOTIFICATIONS) })
82 SecondaryButton("Android notification settings", {
86 if (Build.VERSION.SDK_INT >= 31 && !exact) SecondaryButton("Allow exact alarm timing", {
89 SecondaryButton("Send test notification", {
95 SectionHeader("Morning timetable")
109 SectionHeader("Lecture confirmations")
132 SectionHeader("Quiet hours")
138 SectionHeader("Academic events and summaries")
160 OutlinedTextField(value, { value=it.take(5) }, Modifier.fillMaxWidth(), label={Text("$label (HH:mm)")}, singleLine=true)
161 SecondaryButton("Save time", { parsed?.let { save(it.hour * 60 + it.minute) } },
171 label={Text("Custom minutes (1–1440)")}, singleLine=true)
173 SecondaryButton("Save interval", { custom?.let(save) }, enabled=custom != null && custom != interval)
185 SectionHeader("Reminders")
202 SecondaryButton("Update attendance intention", {
206 else message = "Confirm lecture availability first, while the session is still in progress or upcoming."
209 message = "Could not open the attendance intention."
234 SectionHeader("Notification Center")
235 SecondaryButton("Notification settings", onSettings)
250 item.lecture?.let { SecondaryButton("Open confirmation", {selected=it.id}) }
255 if (history.isEmpty()) SupportingText("Delivery attempts and completed confirmations will appear here.")
298 PrimaryButton("Yes", {send(Reply.Yes)}, enabled=!busy)
299 SecondaryButton("No", {send(Reply.No)}, enabled=!busy)
303 OutlinedTextField(note, {note=it.take(1000)}, Modifier.fillMaxWidth(), label={Text("Optional note")})
304 PrimaryButton("Confirm reason", {send(Reply.Reason)}, enabled=!busy && reason!=null)
305 if (reason == Reason.Postponed) SecondaryButton("Confirm and open timetable details",
308 SecondaryButton("Remind later", {showSnooze=!showSnooze}, enabled=!busy)
310 PrimaryButton("Use default snooze", {send(Reply.Snooze)}, enabled=!busy)
315 SecondaryButton("Back to Notification Center", back)
~~~

## app/src/main/java/com/unimate/app/feature/reports/AnalyticsCharts.kt

~~~text
40 if (total == 0) SupportingText("No sessions in this selection.")
80 SupportingText("Attendance unavailable · Target ${targetLabel(target)}")
86 Canvas(Modifier.fillMaxWidth().height(12.dp).semantics { contentDescription = "${percent(value)}, target $targetText" }) {
101 SupportingText("No confirmed attendance in these periods.")
~~~

## app/src/main/java/com/unimate/app/feature/reports/AnalyticsScreen.kt

~~~text
129 SecondaryButton("Reset filters", {
135 SecondaryButton("Open matching records", {onRecords(ReportLink(filter))}, enabled=filter.valid)
136 SecondaryButton("Smart attendance calculator", {onCalculator(term,subject)})
137 SecondaryButton("Attendance targets and warnings", {onTargets(term,subject)})
147 SectionHeader("Confirmed attendance")
175 SectionHeader("Upcoming attendance risk")
176 SupportingText("Forecasts use the selected semester and subject, with future timetable sessions and no historical date, status, type, or delivery filter.")
178 SupportingText("No confirmed subject currently needs attention in this scope.")
184 SectionHeader("Subject comparison")
196 if (sorted.isEmpty()) item { SupportingText("No module-level records match these filters.") }
208 if (subject != item.key) SecondaryButton("View subject report", { modulePick=item.key.module; semesterPick=item.key.semester; allTerms=false })
209 SecondaryButton("Subject records", {onRecords(ReportLink(filter.copy(semester=item.key.semester, subject=item.key)))})
219 SupportingText("Weeks start Monday. Gaps are periods without confirmed attendance. The chart displays the latest 52 periods.")
228 SecondaryButton("Period records", {onRecords(ReportLink(filter.copy(from=scopedFrom,through=scopedThrough)))})
~~~

## app/src/main/java/com/unimate/app/feature/reports/CalculatorScreens.kt

~~~text
48 SectionHeader("Attendance calculator")
61 SectionHeader("What-if assumptions")
74 SecondaryButton("Use timetable and saved goal", {
77 SupportingText("Forecasts assume the selected future sessions take place. Timetables can change.")
81 SectionHeader("Forecast")
89 if (scenario==null && calculation.best!=null) SupportingText("Planned attended and missed counts must add up to the assumed remaining sessions.")
94 SupportingText("The two bounds assume all unresolved past sessions took place.")
111 label={Text("Target percentage")},singleLine=true,
161 SectionHeader("Attendance targets")
162 SupportingText("Module targets take precedence over semester targets, then the global default. These are personal goals.")
172 PrimaryButton("Save attendance target",{update(valid)},enabled=canSet && valid!=null)
174 SecondaryButton("Use inherited target",{update(null)})
177 SectionHeader("Low-attendance warnings")
179 Text("Notify when subject risk changes",Modifier.weight(1f))
183 label={Text("Near-target margin in percentage points")},singleLine=true)
185 SecondaryButton("Save warning margin",{margin?.let { m -> save {it.copy(warningMargin=m)} }},enabled=margin!=null)
186 SupportingText("Warnings respect Android permissions, notification settings, quiet hours, and a 24-hour cooldown per module.")
~~~

## app/src/main/java/com/unimate/app/feature/reports/HomeAnalytics.kt

~~~text
25 SectionHeader("Attendance insights")
30 SecondaryButton("Open reports", open)
~~~

## app/src/main/java/com/unimate/app/feature/timetable/ImportScreens.kt

~~~text
47 if(draft.semesterId!=null) SecondaryButton("Create a new semester",{model.fresh()})
49 SecondaryButton("Update ${it.name}",{model.edit(it.id,null) {}})
53 SupportingText("Choose a timetable PDF with selectable text. JPG, PNG and scanned documents use manual entry.")
57 if(draft.source.isNotBlank()) SupportingText("${draft.source} · ${draft.rules.size} sessions")
58 if(model.error.isNotEmpty()) SupportingText("You can still create or correct the timetable manually.")
99 SupportingText("${draft.start} – ${draft.end} · ${draft.zone}")
100 SecondaryButton("Edit semester details",onMetadata)
105 SectionHeader("Version comparison")
108 rows.forEach { SupportingText("${it.code} · ${DayOfWeek.of(it.weekday)} ${it.start} · ${it.groupName}") }
113 SectionHeader("Subjects and groups")
114 SupportingText("Choose subjects, then the groups you attend. Each session can also be selected individually.")
135 SupportingText("${DayOfWeek.of(r.weekday)} ${r.start}–${r.end} · ${r.kind} · ${r.mode} · ${r.cycle} ${r.groupName}")
137 SecondaryButton("Edit session",{editing=r.ruleId})
148 PrimaryButton("Review and activate",{confirm=true},enabled=problem==null && model.progress.isEmpty())
164 SectionHeader("Edit session")
182 PrimaryButton("Save draft session",{save(r)})
183 SecondaryButton("Remove session",{removing=true})
184 SecondaryButton("Back to review",close)
~~~

## app/src/main/java/com/unimate/app/feature/timetable/ScheduleViewModel.kt

~~~text
33 fun cancel() { job?.cancel(); job=null; progress="" }
34 fun fresh() { cancel(); draft=ScheduleDraft(); original=emptyList(); error="" }
37 error=""
43 finally { if (isActive) progress="" }
58 require(resolver.getType(uri)?.startsWith("image/") != true) { "Image transcription is manual. Enter the sessions shown in your image." }
62 viewModelScope.launch(Dispatchers.Main.immediate) { if(context.isActive) progress="Reading page $page of $total…" }
~~~

## app/src/main/java/com/unimate/app/feature/timetable/SemesterScreens.kt

~~~text
41 SupportingText("${sem.start.orEmpty()} – ${sem.end.orEmpty()} · ${sem.zone.orEmpty()}")
44 if(day.isEmpty()) SupportingText("No lectures on this date.")
46 SectionHeader("Version history")
49 SupportingText("Effective ${v.effective} · ${v.source.ifBlank { "Manual entry" }}")
50 if(!sem.archived) SecondaryButton("Review this version for future scheduling",{model.edit(sem.id,v.id,openEdit)})
53 SecondaryButton("Back to semesters",{viewing=null})
56 PrimaryButton("Create or import a semester",onImport)
57 if(semesters.isEmpty()) SupportingText("Your semesters will appear here.")
62 SecondaryButton("View schedule and versions",{viewing=s.id})
64 if(!s.active) SecondaryButton("Select active semester",{model.run("Switching…"){model.repository.select(s.id)}})
65 SecondaryButton("Edit semester or import revision",{model.edit(s.id,null,openEdit)})
106 if(!editing) SecondaryButton("Change, reschedule or cancel",{editing=true})
113 PrimaryButton("Save scheduled exception",{confirm=false})
114 SecondaryButton("Cancel this occurrence",{confirm=true})
~~~

## app/src/main/java/com/unimate/app/feature/transfer/BackupArchive.kt

~~~text
28 require(output.size() + count <= limit) { "Backup exceeds the size limit." }
64 require(bytes.size >= prefix.size + 44 && password != null && password.size in 1..MaxPasswordLength) { "A backup password is required." }
82 require(manifest.getInt("format") == 1 && manifest.getInt("schema") == 6) { "Unsupported backup format or schema." }
85 require(manifest.getString("sha256") == checksum(records)) { "Backup checksum does not match." }
109 require(brackets.size < maxDepth) { "Backup JSON nesting is too deep." }
117 require(quote == null && brackets.isEmpty()) { "Incomplete backup JSON." }
~~~

## app/src/main/java/com/unimate/app/feature/transfer/BackupRepository.kt

~~~text
227 db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) { "Broken backup references." } }
~~~

## app/src/main/java/com/unimate/app/feature/transfer/ExportScreen.kt

~~~text
67 message = ""
113 Text("${state.rows.count(filter::matches)} matching attendance records")
131 OutlinedButton(onClick = { expanded = true }) { Text("$label · ${itemName(selected)}") }
~~~

## app/src/main/java/com/unimate/app/feature/transfer/TransferUi.kt

~~~text
76 message = ""
113 Text("Includes timetables, Calendar, Planner, attendance history and supported preferences.")
114 Text("Last successful backup · " + (prefs?.get(repo.lastSuccess)?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "None"))
115 Text("An unencrypted backup contains personal academic information. Forgotten backup passwords cannot be recovered.")
125 if (scheduleFailed) Text("Android could not schedule automatic backups. Turn the interval off and try again.")
126 Text("These unencrypted backups stay in app-private storage and can be lost on uninstall.")
134 Text("Interval · ${if (automatic.days == 0) "Off" else "${automatic.days} days"}")
138 } }) { Text("−") }
139 Text("Keep ${automatic.retain}", Modifier.padding(vertical = 12.dp))
142 } }) { Text("+") }
177 Text("Created ${DateFormat.getDateTimeInstance().format(Date(result.created))}")
178 result.counts.forEach { (name, count) -> Text("${name.replace('_', ' ')} · ${current[name] ?: 0} current / $count backup") }
186 text = { Text("UniMate saves a recovery backup first. The selected backup replaces the current dataset.") },
~~~

## app/src/main/java/com/unimate/app/ui/navigation/UniMateNavHost.kt

~~~text
405 if (attendance != null) SecondaryButton("Attendance details", { openRecord(id) })
~~~

## app/src/main/java/com/unimate/app/domain/timetable/PdfLayout.kt

~~~text
23 require(output.size() + size <= limit) { "Document exceeds the import limit." }
41 require(file.startsWith("%PDF-") && file.contains("%%EOF")) { "Invalid or incomplete PDF." }
42 require(!Regex("""/Encrypt\b""").containsMatchIn(file)) { "Encrypted PDFs need manual entry." }
52 require(end >= 0 && ++declarations <= 10_000) { "Unsupported PDF object structure." }
65 require(length != null && obj.data >= 0 && length in 0..(obj.end - obj.data)) { "Invalid PDF stream length." }
82 require(pages.size in 1..24) { "Use a classic PDF with 1 to 24 pages, or enter sessions manually." }
104 require(mappedGlyphs <= 262_144) { "Document font data is too complex." }
113 require(mappedGlyphs <= 262_144) { "Document font data is too complex." }
132 require(map.size < 65_536) { "Font map too large." }
141 require(last-first in 0..4096 && map.size + last-first < 65536) { "Font map too large." }
~~~


## Resumed-pass source scan

The direct UI scan found 406 candidate call sites after the resource changes. It includes text templates, fallback routes and incidental matches. The examples above also cover dynamic sources outside this scan.

| Source | Candidate call sites |
| --- | ---: |
| [feature/reminder/ReminderScreens.kt](../app/src/main/java/com/unimate/app/feature/reminder/ReminderScreens.kt) | 39 |
| [feature/productivity/Planner.kt](../app/src/main/java/com/unimate/app/feature/productivity/Planner.kt) | 33 |
| [feature/settings/SettingsScreen.kt](../app/src/main/java/com/unimate/app/feature/settings/SettingsScreen.kt) | 30 |
| [feature/transfer/TransferUi.kt](../app/src/main/java/com/unimate/app/feature/transfer/TransferUi.kt) | 25 |
| [feature/timetable/ImportScreens.kt](../app/src/main/java/com/unimate/app/feature/timetable/ImportScreens.kt) | 25 |
| [feature/calendar/EventScreens.kt](../app/src/main/java/com/unimate/app/feature/calendar/EventScreens.kt) | 23 |
| [feature/attendance/RecordsScreen.kt](../app/src/main/java/com/unimate/app/feature/attendance/RecordsScreen.kt) | 23 |
| [feature/calendar/CalendarScreen.kt](../app/src/main/java/com/unimate/app/feature/calendar/CalendarScreen.kt) | 21 |
| [feature/lecture/LectureScreens.kt](../app/src/main/java/com/unimate/app/feature/lecture/LectureScreens.kt) | 20 |
| [feature/productivity/ProductivityScreens.kt](../app/src/main/java/com/unimate/app/feature/productivity/ProductivityScreens.kt) | 19 |
| [feature/timetable/SemesterScreens.kt](../app/src/main/java/com/unimate/app/feature/timetable/SemesterScreens.kt) | 19 |
| [ui/components/DesignComponents.kt](../app/src/main/java/com/unimate/app/ui/components/DesignComponents.kt) | 19 |
| [feature/reports/AnalyticsScreen.kt](../app/src/main/java/com/unimate/app/feature/reports/AnalyticsScreen.kt) | 19 |
| [feature/reports/CalculatorScreens.kt](../app/src/main/java/com/unimate/app/feature/reports/CalculatorScreens.kt) | 18 |
| [feature/security/PrivacyScreens.kt](../app/src/main/java/com/unimate/app/feature/security/PrivacyScreens.kt) | 12 |
| [feature/transfer/ExportScreen.kt](../app/src/main/java/com/unimate/app/feature/transfer/ExportScreen.kt) | 10 |
| [feature/calendar/EventPresentation.kt](../app/src/main/java/com/unimate/app/feature/calendar/EventPresentation.kt) | 8 |
| [feature/home/HomeScreen.kt](../app/src/main/java/com/unimate/app/feature/home/HomeScreen.kt) | 7 |
| [feature/timetable/TimetableScreen.kt](../app/src/main/java/com/unimate/app/feature/timetable/TimetableScreen.kt) | 7 |
| [feature/reports/AnalyticsCharts.kt](../app/src/main/java/com/unimate/app/feature/reports/AnalyticsCharts.kt) | 6 |
| [feature/calendar/MonthGrid.kt](../app/src/main/java/com/unimate/app/feature/calendar/MonthGrid.kt) | 4 |
| [feature/reports/ReportsScreen.kt](../app/src/main/java/com/unimate/app/feature/reports/ReportsScreen.kt) | 3 |
| [feature/timetable/TimetableDateControls.kt](../app/src/main/java/com/unimate/app/feature/timetable/TimetableDateControls.kt) | 3 |
| [ui/components/LectureCard.kt](../app/src/main/java/com/unimate/app/ui/components/LectureCard.kt) | 3 |
| [feature/reports/HomeAnalytics.kt](../app/src/main/java/com/unimate/app/feature/reports/HomeAnalytics.kt) | 2 |
| [feature/reports/AttendanceCharts.kt](../app/src/main/java/com/unimate/app/feature/reports/AttendanceCharts.kt) | 2 |
| [feature/onboarding/OnboardingScreen.kt](../app/src/main/java/com/unimate/app/feature/onboarding/OnboardingScreen.kt) | 2 |
| [ui/components/Dates.kt](../app/src/main/java/com/unimate/app/ui/components/Dates.kt) | 2 |
| [ui/components/SelectionPills.kt](../app/src/main/java/com/unimate/app/ui/components/SelectionPills.kt) | 1 |
| [ui/navigation/UniMateNavHost.kt](../app/src/main/java/com/unimate/app/ui/navigation/UniMateNavHost.kt) | 1 |
