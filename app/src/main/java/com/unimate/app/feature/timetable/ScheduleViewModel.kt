package com.unimate.app.feature.timetable

import android.content.ContentResolver
import android.content.res.Resources
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.R
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.timetable.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleViewModel(val repository: ScheduleRepository) : ViewModel() {
    val semesters = repository.semesters.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    val active = semesters.map { list -> list.firstOrNull { it.active } }.distinctUntilChanged()
        .stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    val lectures = active.flatMapLatest { sem -> sem?.let { repository.schedule(it.id) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    var draft by mutableStateOf(ScheduleDraft())
    var original by mutableStateOf(emptyList<SessionRule>())
        private set
    var error by mutableStateOf("")
        private set
    var progress by mutableStateOf("")
        private set
    private var job: Job? = null

    fun cancel() { job?.cancel(); job=null; progress="" }
    fun fresh() { cancel(); draft=ScheduleDraft(); original=emptyList(); error="" }
    fun run(label: String, action: suspend () -> Unit) {
        cancel()
        error=""
        progress=label
        job=viewModelScope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error=e.localizedMessage ?: "The operation could not finish." }
            finally { if (isActive) progress="" }
        }
    }
    fun edit(resources: Resources, id: Long, version: Long?, opened: () -> Unit) = run(resources.getString(R.string.timetable_opening)) {
        val current=repository.draft(id)
        original=current.rules
        draft=if(version==null) current else repository.draft(id,version)
        opened()
    }
    fun import(resources: Resources, resolver: ContentResolver, uri: Uri) = run(resources.getString(R.string.timetable_reading_document)) {
        val old=draft
        val parsed=withContext(Dispatchers.IO) {
            val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
                if(it.moveToFirst()) it.getString(0) else null
            } ?: resources.getString(R.string.timetable_selected_document)
            require(resolver.getType(uri)?.startsWith("image/") != true) { resources.getString(R.string.timetable_image_manual) }
            resolver.openInputStream(uri)?.use { input ->
                val context=currentCoroutineContext()
                GridTimetableParser().parse(input,name,{ context.ensureActive() }) { page,total ->
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        if (context.isActive) progress = resources.getString(R.string.timetable_reading_page, page, total)
                    }
                }
            } ?: error(resources.getString(R.string.timetable_cannot_open_document))
        }
        draft=parsed.copy(semesterId=old.semesterId,baseVersion=old.baseVersion,zone=old.zone,
            name=parsed.name.ifBlank { old.name },start=parsed.start.ifBlank { old.start },end=parsed.end.ifBlank { old.end },
            effective=old.effective,rules=reconcile(original,parsed.rules),year=parsed.year.ifBlank { old.year })
    }
    fun save(resources: Resources, done: () -> Unit) =
        run(resources.getString(R.string.timetable_saving)) { repository.activate(draft); done() }
    fun zone() = runCatching { ZoneId.of(active.value?.zone) }.getOrDefault(ZoneId.systemDefault())
}
